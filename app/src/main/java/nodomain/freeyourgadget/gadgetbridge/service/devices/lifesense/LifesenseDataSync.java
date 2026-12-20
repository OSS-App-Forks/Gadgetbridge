/*  Copyright (C) 2026 Gadgetbridge contributors

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.service.devices.lifesense;

import static nodomain.freeyourgadget.gadgetbridge.devices.lifesense.LifesenseConstants.*;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.BatteryLevelProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.LifesenseHeartRateRestingSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.LifesenseHeartRateSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.LifesenseSleepSessionSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.LifesenseSleepStageSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.LifesenseSpo2SampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.lifesense.LifesenseActivitySampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.BatteryLevel;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseActivitySampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseHeartRateRestingSample;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseHeartRateSample;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseSleepSessionSample;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseSleepStageSample;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseSpo2Sample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * Fetches the recorded data. Each data type is requested with {@code F0 [type] 00000000}, the watch
 * then sends the records, each acked by the caller, and finishes with {@code 8B [type]}.
 */
class LifesenseDataSync {
    private static final Logger LOG = LoggerFactory.getLogger(LifesenseDataSync.class);

    /** The watch does not answer types it has nothing for in some cases, do not hang. */
    private static final long TYPE_TIMEOUT_MILLIS = 10000;

    private static final byte[] QUERIES = new byte[]{
            QUERY_STEP_RECORD_HISTORY,
            QUERY_STEP_RECORD,
            QUERY_HEART_RATE_RECORD,
            QUERY_HEART_RATE,
            QUERY_SPO2,
            QUERY_RESTING_HEART_RATE,
            QUERY_CHARGE_RECORD,
            QUERY_SLEEP_REPORT,
            // Last, so the step records are stored when topping up with the day totals
            QUERY_DAY_STEP,
    };

    interface Callback {
        void sendPacket(String taskName, A5Packet packet);
    }

    private final GBDevice device;
    private final Context context;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Queue<Byte> pendingQueries = new LinkedList<>();
    private Byte currentQuery;

    /** Cumulative step count of the previous step record sample, per packet sequence. */
    private long lastStepTotal = 0;

    private final Runnable timeoutRunnable = () -> {
        LOG.warn("Timeout waiting for data type {}", currentQuery);
        requestNext();
    };

    LifesenseDataSync(final GBDevice device, final Context context, final Callback callback) {
        this.device = device;
        this.context = context;
        this.callback = callback;
    }

    boolean isRunning() {
        return currentQuery != null;
    }

    void start() {
        if (isRunning()) {
            LOG.warn("Data sync already running");
            return;
        }
        pendingQueries.clear();
        for (final byte query : QUERIES) {
            pendingQueries.add(query);
        }
        device.setBusyTask(R.string.busy_task_fetch_activity_data, context);
        requestNext();
    }

    void dispose() {
        handler.removeCallbacksAndMessages(null);
    }

    private void requestNext() {
        handler.removeCallbacks(timeoutRunnable);
        currentQuery = pendingQueries.poll();
        if (currentQuery == null) {
            LOG.info("Data sync finished");
            device.unsetBusyTask();
            device.sendDeviceUpdateIntent(context);
            GB.signalActivityDataFinish(device);
            return;
        }
        LOG.debug("Requesting data type {}", String.format("%02x", currentQuery));
        lastStepTotal = 0;
        callback.sendPacket("data query", new A5Packet(SERIAL_PHONE, CMD_DATA_QUERY, new byte[]{currentQuery, 0, 0, 0, 0}));
        handler.postDelayed(timeoutRunnable, TYPE_TIMEOUT_MILLIS);
    }

    /**
     * @return true if the packet was a data packet, which still has to be acked by the caller
     */
    boolean handlePacket(final A5Packet packet) {
        try {
            switch (packet.getCommand()) {
                case CMD_UPLOAD_DONE:
                    handleUploadDone(packet.getData());
                    return true;
                case CMD_STEP_RECORD:
                case CMD_STEP_RECORD_HISTORY:
                    handleStepRecord(packet.getData());
                    break;
                case CMD_HEART_RATE:
                case CMD_HEART_RATE_RECORD:
                    handleHeartRate(packet.getData());
                    break;
                case CMD_SPO2:
                    handleSpo2(packet.getData());
                    break;
                case CMD_SLEEP_REPORT:
                    handleSleepReport(packet.getData());
                    break;
                case CMD_DAY_STEP:
                    handleDayStep(packet.getData());
                    break;
                case CMD_RESTING_HEART_RATE:
                    handleRestingHeartRate(packet.getData());
                    break;
                case CMD_CHARGE_RECORD:
                    handleChargeRecord(packet.getData());
                    break;
                default:
                    return false;
            }
        } catch (final BufferUnderflowException e) {
            LOG.error("Failed to parse {}", packet, e);
        }
        if (isRunning()) {
            // Still receiving, extend the timeout
            handler.removeCallbacks(timeoutRunnable);
            handler.postDelayed(timeoutRunnable, TYPE_TIMEOUT_MILLIS);
        }
        return true;
    }

    private void handleUploadDone(final byte[] data) {
        final byte type = data.length > 0 ? data[0] : 0;
        LOG.debug("Upload done for data type {}", String.format("%02x", type));
        if (currentQuery != null && currentQuery == type) {
            requestNext();
        }
    }

    /** {@code [utc:4][interval min][remaining:2][offset:2][count:2]{[cumulative steps:4]}} */
    private void handleStepRecord(final byte[] data) {
        final ByteBuffer buf = ByteBuffer.wrap(data);
        final long utc = buf.getInt() & 0xffffffffL;
        final int interval = buf.get() & 0xff;
        final int remaining = buf.getShort() & 0xffff;
        final int offset = buf.getShort() & 0xffff;
        final int count = buf.getShort() & 0xffff;
        LOG.debug("Step record: utc={}, interval={}min, remaining={}, offset={}, count={}", utc, interval, remaining, offset, count);
        // Step totals are cumulative since midnight. The watch deletes records once they were acked,
        // so continue from what was stored for that day already.
        if (offset == 0) {
            lastStepTotal = getStoredStepsOfDay(utc);
        }

        final List<LifesenseActivitySample> samples = new ArrayList<>();
        for (int i = 0; i < count && buf.remaining() >= 4; i++) {
            final long total = buf.getInt() & 0xffffffffL;
            // A lower total means the day changed
            final int steps = (int) (total >= lastStepTotal ? total - lastStepTotal : total);
            lastStepTotal = total;
            final LifesenseActivitySample sample = new LifesenseActivitySample();
            sample.setTimestamp((int) (utc + (long) i * interval * 60));
            sample.setSteps(steps);
            sample.setRawIntensity(steps);
            sample.setRawKind(ActivityKind.ACTIVITY.getCode());
            sample.setHeartRate(ActivitySample.NOT_MEASURED);
            samples.add(sample);
        }
        try (DBHandler db = GBApplication.acquireDB()) {
            new LifesenseActivitySampleProvider(device, db.getDaoSession()).persistSamples(samples, context);
        } catch (final Exception e) {
            LOG.error("Failed to save step samples", e);
        }
    }

    /**
     * Day totals: {@code {[steps:3][utc:4][exercise amount:2][calories:4][active min:2][distance m:2][status]
     * [battery][optional...]}}. The step records only come every 15 minutes, so store the steps since the
     * last record at the time of the summary.
     */
    private void handleDayStep(final byte[] data) {
        final ByteBuffer buf = ByteBuffer.wrap(data);
        final List<LifesenseActivitySample> samples = new ArrayList<>();
        while (buf.remaining() >= 19) {
            final int total = ((buf.get() & 0xff) << 16) | ((buf.get() & 0xff) << 8) | (buf.get() & 0xff);
            final long utc = buf.getInt() & 0xffffffffL;
            buf.position(buf.position() + 10); // exercise amount, calories, active minutes, distance
            final int status = buf.get() & 0xff;
            buf.get(); // battery
            if ((status & 0x08) != 0 && buf.hasRemaining()) {
                final int flag = buf.get() & 0xff;
                if (flag == 1 && buf.hasRemaining()) {
                    buf.get(); // stand time
                }
            }
            final long stored = getStoredStepsOfDay(utc + 1);
            LOG.debug("Day total: {} steps at {}, stored {}", total, utc, stored);
            if (total > stored) {
                final LifesenseActivitySample sample = new LifesenseActivitySample();
                sample.setTimestamp((int) utc);
                sample.setSteps((int) (total - stored));
                sample.setRawIntensity((int) (total - stored));
                sample.setRawKind(ActivityKind.ACTIVITY.getCode());
                sample.setHeartRate(ActivitySample.NOT_MEASURED);
                samples.add(sample);
            }
        }
        try (DBHandler db = GBApplication.acquireDB()) {
            new LifesenseActivitySampleProvider(device, db.getDaoSession()).persistSamples(samples, context);
        } catch (final Exception e) {
            LOG.error("Failed to save day step samples", e);
        }
    }

    /** Sum of the steps stored between local midnight and the given time. */
    private long getStoredStepsOfDay(final long utc) {
        final Calendar midnight = Calendar.getInstance();
        midnight.setTimeInMillis(utc * 1000L);
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 0);
        midnight.set(Calendar.MILLISECOND, 0);
        long sum = 0;
        try (DBHandler db = GBApplication.acquireDB()) {
            final Device dbDevice = DBHelper.findDevice(device, db.getDaoSession());
            if (dbDevice == null) {
                return 0;
            }
            final List<LifesenseActivitySample> stored = db.getDaoSession().getLifesenseActivitySampleDao().queryBuilder()
                    .where(LifesenseActivitySampleDao.Properties.DeviceId.eq(dbDevice.getId()),
                            LifesenseActivitySampleDao.Properties.Timestamp.ge((int) (midnight.getTimeInMillis() / 1000L)),
                            LifesenseActivitySampleDao.Properties.Timestamp.lt((int) utc))
                    .list();
            for (final LifesenseActivitySample sample : stored) {
                sum += sample.getSteps();
            }
        } catch (final Exception e) {
            LOG.error("Failed to get the stored steps", e);
        }
        LOG.debug("Steps stored for the day before {}: {}", utc, sum);
        return sum;
    }

    /** {@code [utc:4][interval min][remaining:2][count:2]{[bpm]}} */
    private void handleHeartRate(final byte[] data) {
        final ByteBuffer buf = ByteBuffer.wrap(data);
        final long utc = buf.getInt() & 0xffffffffL;
        final int interval = buf.get() & 0xff;
        final int remaining = buf.getShort() & 0xffff;
        final int count = buf.getShort() & 0xffff;
        LOG.debug("Heart rate: utc={}, interval={}min, remaining={}, count={}", utc, interval, remaining, count);

        final List<LifesenseHeartRateSample> samples = new ArrayList<>();
        for (int i = 0; i < count && buf.hasRemaining(); i++) {
            final int bpm = buf.get() & 0xff;
            if (bpm < 30 || bpm == 0xff) {
                continue;
            }
            final LifesenseHeartRateSample sample = new LifesenseHeartRateSample();
            sample.setTimestamp((utc + (long) i * interval * 60) * 1000L);
            sample.setHeartRate(bpm);
            samples.add(sample);
        }
        try (DBHandler db = GBApplication.acquireDB()) {
            new LifesenseHeartRateSampleProvider(device, db.getDaoSession()).persistSamples(samples, context);
        } catch (final Exception e) {
            LOG.error("Failed to save heart rate samples", e);
        }
    }

    /** {@code [remaining:2][offset:2][count:2]{[utc:4][spo2][bpm]}} */
    private void handleSpo2(final byte[] data) {
        final ByteBuffer buf = ByteBuffer.wrap(data);
        final int remaining = buf.getShort() & 0xffff;
        final int offset = buf.getShort() & 0xffff;
        final int count = buf.getShort() & 0xffff;
        LOG.debug("SpO2: remaining={}, offset={}, count={}", remaining, offset, count);

        final List<LifesenseSpo2Sample> samples = new ArrayList<>();
        while (buf.remaining() >= 6) {
            final long utc = buf.getInt() & 0xffffffffL;
            final int spo2 = buf.get() & 0xff;
            buf.get(); // heart rate
            if (spo2 == 0 || spo2 > 100) {
                continue;
            }
            final LifesenseSpo2Sample sample = new LifesenseSpo2Sample();
            sample.setTimestamp(utc * 1000L);
            sample.setSpo2(spo2);
            samples.add(sample);
        }
        try (DBHandler db = GBApplication.acquireDB()) {
            new LifesenseSpo2SampleProvider(device, db.getDaoSession()).persistSamples(samples, context);
        } catch (final Exception e) {
            LOG.error("Failed to save SpO2 samples", e);
        }
    }

    /** {@code [remaining:2][offset:2][count:2]{[utc:4][00][bpm]}} */
    private void handleRestingHeartRate(final byte[] data) {
        final ByteBuffer buf = ByteBuffer.wrap(data);
        final int remaining = buf.getShort() & 0xffff;
        final int offset = buf.getShort() & 0xffff;
        final int count = buf.getShort() & 0xffff;
        LOG.debug("Resting heart rate: remaining={}, offset={}, count={}", remaining, offset, count);

        final List<LifesenseHeartRateRestingSample> samples = new ArrayList<>();
        while (buf.remaining() >= 6) {
            final long utc = buf.getInt() & 0xffffffffL;
            buf.get(); // unused, the SpO2 field of the same structure
            final int bpm = buf.get() & 0xff;
            if (bpm < 30 || bpm == 0xff) {
                continue;
            }
            final LifesenseHeartRateRestingSample sample = new LifesenseHeartRateRestingSample();
            sample.setTimestamp(utc * 1000L);
            sample.setHeartRate(bpm);
            samples.add(sample);
        }
        try (DBHandler db = GBApplication.acquireDB()) {
            new LifesenseHeartRateRestingSampleProvider(device, db.getDaoSession()).persistSamples(samples, context);
        } catch (final Exception e) {
            LOG.error("Failed to save resting heart rate samples", e);
        }
    }

    /** The last charge: {@code [startUtc:4][start %][endUtc:4][end %]}, all zero if there is none */
    private void handleChargeRecord(final byte[] data) {
        final ByteBuffer buf = ByteBuffer.wrap(data);
        final long startUtc = buf.getInt() & 0xffffffffL;
        final int startLevel = buf.get() & 0xff;
        final long endUtc = buf.getInt() & 0xffffffffL;
        final int endLevel = buf.get() & 0xff;
        LOG.debug("Charge record: {}% at {} to {}% at {}", startLevel, startUtc, endLevel, endUtc);
        if (startUtc == 0) {
            return;
        }

        final List<BatteryLevel> samples = new ArrayList<>();
        samples.add(batteryLevel(startUtc, startLevel));
        if (endUtc > startUtc) {
            samples.add(batteryLevel(endUtc, endLevel));
        }
        try (DBHandler db = GBApplication.acquireDB()) {
            new BatteryLevelProvider(device, db.getDaoSession()).persistSamples(samples, context);
        } catch (final Exception e) {
            LOG.error("Failed to save the charge record", e);
        }
    }

    private static BatteryLevel batteryLevel(final long utc, final int level) {
        final BatteryLevel sample = new BatteryLevel();
        sample.setTimestamp((int) utc);
        sample.setBatteryIndex(0);
        sample.setLevel(level);
        return sample;
    }

    /**
     * {@code [bedtime:4][getup:4][awake min:4][awake count:4][rem min:4][light min:4][deep min:4][type]
     * [remaining][offset][flags][item total][item offset][item count]{[start:4][end:4][stage][duration min:4]}}
     */
    private void handleSleepReport(final byte[] data) {
        final ByteBuffer buf = ByteBuffer.wrap(data);
        final long bedtime = buf.getInt() & 0xffffffffL;
        final long getup = buf.getInt() & 0xffffffffL;
        final int awakeMinutes = buf.getInt();
        buf.getInt(); // awake count
        final int remMinutes = buf.getInt();
        final int lightMinutes = buf.getInt();
        final int deepMinutes = buf.getInt();
        buf.get(); // type
        buf.get(); // remaining
        buf.get(); // offset
        buf.get(); // flags of optional trailing values
        final int itemTotal = buf.get() & 0xff;
        final int itemOffset = buf.get() & 0xff;
        final int itemCount = buf.get() & 0xff;
        LOG.debug("Sleep report: {} - {}, awake={}, rem={}, light={}, deep={}, items {}+{}/{}",
                bedtime, getup, awakeMinutes, remMinutes, lightMinutes, deepMinutes, itemOffset, itemCount, itemTotal);
        if (bedtime == 0 || getup <= bedtime) {
            return;
        }

        final List<LifesenseSleepStageSample> stages = new ArrayList<>();
        for (int i = 0; i < itemCount && buf.remaining() >= 13; i++) {
            final long start = buf.getInt() & 0xffffffffL;
            buf.getInt(); // end
            final int stage = buf.get() & 0xff;
            final int duration = buf.getInt();
            final LifesenseSleepStageSample sample = new LifesenseSleepStageSample();
            sample.setTimestamp(start * 1000L);
            sample.setStage(stage);
            sample.setDuration(duration);
            stages.add(sample);
        }

        final LifesenseSleepSessionSample session = new LifesenseSleepSessionSample();
        session.setTimestamp(bedtime * 1000L);
        session.setWakeupTime(getup * 1000L);
        try (DBHandler db = GBApplication.acquireDB()) {
            new LifesenseSleepSessionSampleProvider(device, db.getDaoSession()).persistSamples(List.of(session), context);
            new LifesenseSleepStageSampleProvider(device, db.getDaoSession()).persistSamples(stages, context);
        } catch (final Exception e) {
            LOG.error("Failed to save sleep samples", e);
        }
    }
}
