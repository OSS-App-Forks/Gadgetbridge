/*  Copyright (C) 2024 José Rebelo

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.cmfwatchpro;

import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.Nullable;

import org.apache.commons.lang3.ArrayUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Date;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.btle.TransactionBuilder;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class CmfDataUploader implements CmfCharacteristic.Handler {
    private static final Logger LOG = LoggerFactory.getLogger(CmfDataUploader.class);

    private final CmfWatchProSupport mSupport;

    // The official app refuses to add more than 6 watchfaces
    private static final int MAX_WATCHFACES = 6;

    private CmfFwHelper fwHelper;
    private boolean transferStarted;

    public CmfDataUploader(final CmfWatchProSupport support) {
        this.mSupport = support;
    }

    @Override
    public void onCommand(final CmfCommand cmd, final byte[] payload) {
        switch (cmd) {
            case DATA_TRANSFER_WATCHFACE_INIT_1_REPLY: {
                if (payload[0] != 0x01) {
                    LOG.warn("Got unexpected transfer init 1 reply {}", payload[0]);
                    fwHelper = null;
                    return;
                }

                if (mSupport.getCoordinator().supportsWatchfaceSlots()) {
                    sendWatchfaceSlotRequest();
                    return;
                }

                final ByteBuffer buf = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN);
                buf.put((byte) (0xa5));
                buf.putInt(fwHelper.getBytes().length);
                buf.putInt(new Random().nextInt()); // FIXME watchface ID?

                mSupport.sendData(
                        "transfer watchface init 2 request",
                        CmfCommand.DATA_TRANSFER_WATCHFACE_INIT_2_REQUEST,
                        buf.array()
                );
                return;
            }
            case DATA_TRANSFER_FIRMWARE_INIT_1_REPLY: {
                if (payload[0] != 0x01) {
                    LOG.warn("Got unexpected firmware init 2 reply {}", payload[0]);
                    fwHelper = null;
                    return;
                }

                final ByteBuffer buf = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN);
                // FIXME version a.b.c.d... how to know? this was from 11.0.0.57
                buf.put((byte) (0x0b));
                buf.put((byte) (0x00));
                buf.put((byte) (0x00));
                buf.put((byte) (0x39));

                mSupport.sendFirmware(
                        "transfer firmware init request",
                        CmfCommand.DATA_TRANSFER_FIRMWARE_INIT_2_REQUEST,
                        buf.array()
                );
                return;
            }
            case DATA_TRANSFER_AGPS_INIT_REPLY:
            case DATA_TRANSFER_WATCHFACE_INIT_SLOT_REPLY:
            case DATA_TRANSFER_FIRMWARE_INIT_2_REPLY:
            case DATA_TRANSFER_WATCHFACE_INIT_2_REPLY:
                if (payload[0] != 0x01) {
                    LOG.warn("Got unexpected transfer 2 init reply {}", payload[0]);
                    fwHelper = null;
                    return;
                }

                transferStarted = true;
                setDeviceBusy();
                updateProgress(0, true);

                return;
            case DATA_TRANSFER_WATCHFACE_FINISH_ACK_1:
                // The official app does not send the second ack for slot uploads
                handleAck1(mSupport.getCoordinator().supportsWatchfaceSlots() ? null : CmfCommand.DATA_TRANSFER_WATCHFACE_FINISH_ACK_2, payload);
                return;
            case DATA_TRANSFER_FIRMWARE_FINISH_ACK_1:
                // TODO: Confirm if this is being sent in the right characteristic, although it looks
                //  like it does not matter, since it restarts right away
                handleAck1(CmfCommand.DATA_TRANSFER_FIRMWARE_FINISH_ACK_2, payload);
                return;
            case DATA_TRANSFER_AGPS_FINISH_ACK_1:
                handleAck1(CmfCommand.DATA_TRANSFER_AGPS_FINISH_ACK_2, payload);
                return;
            case DATA_CHUNK_REQUEST_AGPS:
                if (fwHelper == null || !fwHelper.isAgps()) {
                    LOG.warn("We are not sending AGPS - refusing request");
                    return;
                }
                handleChunkRequest(CmfCommand.DATA_CHUNK_WRITE_AGPS, payload);
                return;
            case DATA_CHUNK_REQUEST_WATCHFACE:
                if (fwHelper == null || !fwHelper.isWatchface()) {
                    LOG.warn("We are not sending a watchface - refusing request");
                    return;
                }
                handleChunkRequest(CmfCommand.DATA_CHUNK_WRITE_WATCHFACE, payload);
                return;
            case DATA_CHUNK_REQUEST_FIRMWARE:
                if (fwHelper == null || !fwHelper.isFirmware()) {
                    LOG.warn("We are not sending firmware - refusing request");
                    return;
                }
                handleChunkRequest(CmfCommand.DATA_CHUNK_WRITE_FIRMWARE, payload);
                return;
        }

        LOG.warn("Got unknown data command {}", cmd);
    }

    public void onInstallApp(final Uri uri) {
        if (fwHelper != null) {
            if (transferStarted) {
                LOG.warn("Already installing {}", fwHelper.getUri());
                return;
            }
            // The watch never replied to the previous init request (eg. it ignores AGPS it did
            // not ask for), so it is safe to replace it
            LOG.warn("Previous install of {} never started, replacing it", fwHelper.getUri());
        }

        transferStarted = false;

        fwHelper = new CmfFwHelper(uri, mSupport.getContext());
        if (!fwHelper.isValid()) {
            LOG.warn("Uri {} is not valid", uri);
            fwHelper = null;
            return;
        }

        if (fwHelper.isWatchface()) {
            mSupport.sendData(
                    "transfer watchface init request",
                    CmfCommand.DATA_TRANSFER_WATCHFACE_INIT_1_REQUEST,
                    (byte) 0xa5
            );

            return;
        }

        if (fwHelper.isAgps()) {
            final byte[] agps = fwHelper.getBytes();
            cacheAgps(agps);
            final CRC32 crc = new CRC32();
            crc.update(agps);

            final ByteBuffer buf = ByteBuffer.allocate(41).order(ByteOrder.BIG_ENDIAN);
            buf.put((byte) 0x01);
            buf.putInt(agps.length);
            buf.order(ByteOrder.LITTLE_ENDIAN).putInt((int) crc.getValue());
            while (buf.hasRemaining()) {
                buf.put((byte) 0xff);
            }

            mSupport.sendData("agps request ack", CmfCommand.DATA_TRANSFER_AGPS_REQUEST_ACK, (byte) 0xa5);
            mSupport.sendData("transfer agps init request", CmfCommand.DATA_TRANSFER_AGPS_INIT_REQUEST, buf.array());

            return;
        }

        /* FIXME: This is disabled until we figure out how to send the firmware version
        if (fwHelper.isFirmware()) {
            mSupport.sendCommand(
                    "transfer firmware init request",
                    CmfCommand.DATA_TRANSFER_FIRMWARE_INIT_1_REQUEST,
                    (byte) 0xa5
            );

            return;
        }
        */

        LOG.warn("Unsupported fwHelper for {}", fwHelper.getUri());
        fwHelper = null;
    }

    /**
     * The watch asks for AGPS on connect when its data is about a day old, and ignores uploads it
     * did not ask for - so upload the last installed AGPS file when it does.
     */
    public void onAgpsRequested() {
        final File cached = getAgpsCacheFile();
        if (!cached.isFile()) {
            LOG.info("Watch requests AGPS, but no AGPS file was installed yet");
            return;
        }
        if (fwHelper != null && transferStarted) {
            LOG.warn("Watch requests AGPS, but a transfer is in progress");
            return;
        }
        final CmfFwHelper cachedHelper = new CmfFwHelper(Uri.fromFile(cached), mSupport.getContext());
        if (cachedHelper.isAgpsExpired()) {
            LOG.warn("Watch requests AGPS, but the last installed file expired at {}", new Date(cachedHelper.getAgpsValidUntil()));
            return;
        }

        LOG.info("Watch requests AGPS, uploading the last installed file");
        fwHelper = null;
        onInstallApp(Uri.fromFile(cached));
    }

    private File getAgpsCacheFile() {
        return new File(mSupport.getContext().getFilesDir(), "cmf_agps_" + mSupport.getDevice().getAddress().replace(":", "") + ".bin");
    }

    private void cacheAgps(final byte[] agps) {
        final File cached = getAgpsCacheFile();
        try (FileOutputStream out = new FileOutputStream(cached)) {
            out.write(agps);
        } catch (final IOException e) {
            LOG.error("Failed to cache AGPS file", e);
        }
    }

    private void sendWatchfaceSlotRequest() {
        final List<Integer> watchfaceIds = mSupport.getWatchfaceIds();
        if (watchfaceIds == null) {
            LOG.warn("Watchface list not known yet, aborting upload");
            GB.toast(mSupport.getContext(), mSupport.getContext().getString(R.string.cmf_watchface_list_unknown), Toast.LENGTH_LONG, GB.WARN);
            fwHelper = null;
            return;
        }
        if (watchfaceIds.size() >= MAX_WATCHFACES) {
            // Replacing one would need the user to pick it - the watch allows deleting them
            LOG.warn("No free watchface slot: {}", watchfaceIds);
            GB.toast(mSupport.getContext(), mSupport.getContext().getString(R.string.cmf_watchface_no_free_slot), Toast.LENGTH_LONG, GB.WARN);
            fwHelper = null;
            return;
        }

        int newId = 0;
        for (final int id : watchfaceIds) {
            newId = Math.max(newId, id + 1);
        }

        LOG.debug("Uploading watchface into a new slot with id {}", newId);

        // The watch only reports ids, remember the name for the app manager
        GBApplication.getDeviceSpecificSharedPrefs(mSupport.getDevice().getAddress()).edit()
                .putString(CmfWatchProSupport.PREF_WATCHFACE_NAME_PREFIX + newId, fwHelper.getName())
                .apply();

        final ByteBuffer buf = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) 0x02); // add (03 = replace)
        buf.putInt(0); // replaced id
        buf.putInt(newId);
        buf.putInt(fwHelper.getBytes().length);

        mSupport.sendData(
                "transfer watchface slot init request",
                CmfCommand.DATA_TRANSFER_WATCHFACE_INIT_SLOT_REQUEST,
                buf.array()
        );
    }

    private void handleChunkRequest(final CmfCommand commandReply, final byte[] payload) {
        final ByteBuffer buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN);
        final int offset = buf.getInt();
        final int length = buf.getInt();
        final int progress = buf.get();

        LOG.debug("Got chunk request: offset={}, length={}, progress={}", offset, length, progress);

        final TransactionBuilder builder = mSupport.createTransactionBuilder("send chunk offset " + offset);
        updateProgress(builder, progress, true);
        if (commandReply == CmfCommand.DATA_CHUNK_WRITE_FIRMWARE) {
            mSupport.sendFirmware(
                    "send firmware chunk",
                    commandReply,
                    ArrayUtils.subarray(fwHelper.getBytes(), offset, offset + length)
            );
        } else {
            mSupport.sendData(
                    "send data chunk",
                    commandReply,
                    ArrayUtils.subarray(fwHelper.getBytes(), offset, offset + length)
            );
        }
    }

    private void handleAck1(@Nullable final CmfCommand commandReply, final byte[] payload) {
        if (payload[0] != 0x01) {
            LOG.warn("Got unexpected transfer finish reply {}", payload[0]);
            fwHelper = null;
        }

        LOG.debug("Got transfer finish ack 1");

        unsetDeviceBusy();
        updateProgress(100, false);
        if (commandReply != null) {
            mSupport.sendData("transfer finish", commandReply, (byte) 0xa5);
        }
        fwHelper = null;
}

    private void updateProgress(final int progressPercent, boolean ongoing) {
        final TransactionBuilder builder = mSupport.createTransactionBuilder("update data upload progress to " + progressPercent);
        updateProgress(builder, progressPercent, ongoing);
        builder.queue();
    }

    private void updateProgress(final TransactionBuilder builder, final int progressPercent, boolean ongoing) {
        builder.setProgress(
                getUploadMessage(),
                ongoing,
                progressPercent
        );
    }

    private int getUploadMessage() {
        if (fwHelper != null && fwHelper.isWatchface()) {
            return R.string.uploading_watchface;
        } else if (fwHelper != null && fwHelper.isAgps()) {
            return R.string.uploading_agps;
        }
        return R.string.updating_firmware;
    }

    private void setDeviceBusy() {
        final GBDevice device = mSupport.getDevice();
        device.setBusyTask(getUploadMessage(), mSupport.getContext());
        device.sendDeviceUpdateIntent(mSupport.getContext());
    }

    private void unsetDeviceBusy() {
        final GBDevice device = mSupport.getDevice();
        if (device != null && device.isConnected()) {
            if (device.isBusy()) {
                device.unsetBusyTask();
                device.sendDeviceUpdateIntent(mSupport.getContext());
            }
            device.sendDeviceUpdateIntent(mSupport.getContext());
        }
    }
}
