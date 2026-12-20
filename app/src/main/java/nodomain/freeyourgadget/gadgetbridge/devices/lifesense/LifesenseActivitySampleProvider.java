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
package nodomain.freeyourgadget.gadgetbridge.devices.lifesense;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.greenrobot.dao.AbstractDao;
import de.greenrobot.dao.Property;
import nodomain.freeyourgadget.gadgetbridge.devices.AbstractSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.LifesenseHeartRateSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseActivitySampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.LifesenseHeartRateSample;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;

public class LifesenseActivitySampleProvider extends AbstractSampleProvider<LifesenseActivitySample> {
    private static final Logger LOG = LoggerFactory.getLogger(LifesenseActivitySampleProvider.class);

    public LifesenseActivitySampleProvider(final GBDevice device, final DaoSession session) {
        super(device, session);
    }

    @Override
    public AbstractDao<LifesenseActivitySample, ?> getSampleDao() {
        return getSession().getLifesenseActivitySampleDao();
    }

    @Nullable
    @Override
    protected Property getRawKindSampleProperty() {
        return null;
    }

    @NonNull
    @Override
    protected Property getTimestampSampleProperty() {
        return LifesenseActivitySampleDao.Properties.Timestamp;
    }

    @NonNull
    @Override
    protected Property getDeviceIdentifierSampleProperty() {
        return LifesenseActivitySampleDao.Properties.DeviceId;
    }

    @Override
    public ActivityKind normalizeType(int rawType) {
        return ActivityKind.fromCode(rawType);
    }

    @Override
    public int toRawActivityKind(ActivityKind activityKind) {
        return activityKind.getCode();
    }

    @Override
    public float normalizeIntensity(int rawIntensity) {
        // The raw intensity is the step count of a 15 minute slot
        return Math.min(rawIntensity / 1500f, 1f);
    }

    @Override
    public LifesenseActivitySample createActivitySample() {
        return new LifesenseActivitySample();
    }

    @Override
    protected List<LifesenseActivitySample> getGBActivitySamples(final int timestamp_from, final int timestamp_to) {
        LOG.trace(
                "Getting Lifesense activity samples between {} and {}",
                timestamp_from,
                timestamp_to
        );
        final long nanoStart = System.nanoTime();

        final List<LifesenseActivitySample> samples = fillGaps(
                super.getGBActivitySamples(timestamp_from, timestamp_to),
                timestamp_from,
                timestamp_to
        );

        final Map<Integer, LifesenseActivitySample> sampleByTs = new HashMap<>();
        for (final LifesenseActivitySample sample : samples) {
            sampleByTs.put(sample.getTimestamp(), sample);
        }

        overlayHeartRate(sampleByTs, timestamp_from, timestamp_to);
        final LifesenseSleepSessionProvider sleepSessionProvider = new LifesenseSleepSessionProvider(getDevice(), getSession());
        overlaySleep(sleepSessionProvider, sampleByTs, timestamp_from, timestamp_to);

        final List<LifesenseActivitySample> finalSamples = new ArrayList<>(sampleByTs.values());
        Collections.sort(finalSamples, Comparator.comparingInt(LifesenseActivitySample::getTimestamp));

        final long nanoEnd = System.nanoTime();
        final long executionTime = (nanoEnd - nanoStart) / 1000000;
        LOG.trace("Getting Lifesense samples took {}ms", executionTime);

        return finalSamples;
    }

    private void overlayHeartRate(final Map<Integer, LifesenseActivitySample> sampleByTs, final int timestamp_from, final int timestamp_to) {
        final LifesenseHeartRateSampleProvider heartRateSampleProvider = new LifesenseHeartRateSampleProvider(getDevice(), getSession());
        final List<LifesenseHeartRateSample> hrSamples = heartRateSampleProvider.getAllSamples(timestamp_from * 1000L, timestamp_to * 1000L);

        for (final LifesenseHeartRateSample hrSample : hrSamples) {
            // round to the nearest minute, we don't need per-second granularity
            final int tsSeconds = (int) ((hrSample.getTimestamp() / 1000) / 60) * 60;
            LifesenseActivitySample sample = sampleByTs.get(tsSeconds);
            if (sample == null) {
                sample = new LifesenseActivitySample();
                sample.setTimestamp(tsSeconds);
                sample.setProvider(this);
                sampleByTs.put(tsSeconds, sample);
            }

            sample.setHeartRate(hrSample.getHeartRate());
        }
    }
}
