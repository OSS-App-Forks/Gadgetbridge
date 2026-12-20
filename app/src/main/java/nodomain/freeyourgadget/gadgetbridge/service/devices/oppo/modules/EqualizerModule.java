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
package nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.modules;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.EqualizerPreset;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.OppoCommand;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.OppoMessage;

public class EqualizerModule extends AbstractModule {
    private static final Logger LOG = LoggerFactory.getLogger(EqualizerModule.class);

    private static final int CUSTOM_ACTION_ADD = 1;
    private static final int CUSTOM_ACTION_MODIFY = 2;
    private static final String CUSTOM_NAME = "Custom1";

    /**
     * A custom equalizer stored on the earbuds.
     *
     * @param selected    whether it is the active equalizer
     * @param id          equalizer id assigned by the earbuds
     * @param gainsByFreq gain in dB for each band frequency in Hz
     */
    public record CustomEqualizer(boolean selected, int id, Map<Integer, Integer> gainsByFreq) {
    }

    public EqualizerModule(@NonNull final Context context) {
        super(context);
    }

    @NonNull
    public OppoMessage encodeReq() {
        return new OppoMessage(OppoCommand.EQ_PRESET_REQ, new byte[0]);
    }

    @NonNull
    public OppoMessage encodeSetPreset(@NonNull final EqualizerPreset preset) {
        LOG.debug("Send EQ preset = {}", preset);
        return new OppoMessage(OppoCommand.EQ_PRESET_SET, new byte[]{(byte) preset.getCode()});
    }

    @NonNull
    public OppoMessage encodeCustomReq() {
        return new OppoMessage(OppoCommand.CUSTOM_EQ_REQ, new byte[0]);
    }

    /**
     * Adds (id < 0) or updates the custom equalizer. The earbuds also select it.
     */
    @NonNull
    public OppoMessage encodeSetCustom(final int id, final int minDb, final int maxDb,
                                       @NonNull final int[] freqs, @NonNull final int[] gains) {
        final byte[] name = CUSTOM_NAME.getBytes(StandardCharsets.UTF_8);
        final ByteBuffer buf = ByteBuffer.allocate(6 + name.length + 3 * freqs.length)
            .order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) (id < 0 ? CUSTOM_ACTION_ADD : CUSTOM_ACTION_MODIFY));
        buf.put((byte) minDb);
        buf.put((byte) maxDb);
        buf.put((byte) Math.max(id, 0));
        buf.put((byte) name.length);
        buf.put(name);
        buf.put((byte) freqs.length);
        for (int i = 0; i < freqs.length; i++) {
            buf.putShort((short) freqs[i]);
            buf.put((byte) gains[i]);
        }

        LOG.debug("Send custom EQ id={} gains={}", id, gains);
        return new OppoMessage(OppoCommand.CUSTOM_EQ_SET, buf.array());
    }

    /**
     * Returns the equalizer id from {@link OppoCommand#EQ_PRESET_RET} or {@link OppoCommand#EQ_PRESET_NOTIFY},
     * or null if there is none (the ack for {@link OppoCommand#EQ_PRESET_SET} only has a status byte).
     */
    @Nullable
    public Integer decodePresetId(@NonNull final byte[] payload, final boolean hasStatus) {
        final int offset = hasStatus ? 1 : 0;
        if (payload.length <= offset) {
            return null;
        }
        return payload[offset] & 0xff;
    }

    /**
     * Decodes the custom equalizer list from {@link OppoCommand#CUSTOM_EQ_RET} (with status byte) or
     * {@link OppoCommand#CUSTOM_EQ_NOTIFY}.
     */
    @NonNull
    public List<CustomEqualizer> decodeCustomList(@NonNull final byte[] payload, final boolean hasStatus) {
        final List<CustomEqualizer> result = new ArrayList<>();
        final ByteBuffer buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        try {
            if (hasStatus) {
                buf.get();
            }
            final int count = buf.get() & 0xff;
            for (int i = 0; i < count; i++) {
                final boolean selected = buf.get() == 1;
                buf.get(); // min dB
                buf.get(); // max dB
                final int id = buf.get() & 0xff;
                final byte[] name = new byte[buf.get() & 0xff];
                buf.get(name);
                final int numBands = buf.get() & 0xff;
                final Map<Integer, Integer> gainsByFreq = new HashMap<>();
                for (int b = 0; b < numBands; b++) {
                    final int freq = buf.getShort() & 0xffff;
                    gainsByFreq.put(freq, (int) buf.get());
                }
                LOG.debug("Got custom EQ id={} name={} selected={} gains={}",
                    id, new String(name, StandardCharsets.UTF_8), selected, gainsByFreq);
                result.add(new CustomEqualizer(selected, id, gainsByFreq));
            }
        } catch (final BufferUnderflowException e) {
            LOG.warn("Custom EQ list too short", e);
        }
        return result;
    }
}
