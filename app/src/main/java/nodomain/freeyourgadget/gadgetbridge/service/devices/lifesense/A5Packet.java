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

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import nodomain.freeyourgadget.gadgetbridge.devices.lifesense.LifesenseConstants;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * A Lifesense A5 protocol packet.
 * <p>
 * On the wire, a packet is split into 20 byte frames:
 * <pre>
 * first frame: [serial hi | 0x80][serial lo][length][frame index = 1][up to 16 bytes]
 * next frames: [frame index][up to 19 bytes]
 * </pre>
 * The concatenated frame data is {@code AA 01 [cmd] [data...] [crc32]}, where length counts
 * everything including the CRC. The CRC is CRC-32 (reflected, poly 0xEDB88320) with initial
 * value 0 and no final xor, stored big-endian.
 */
public class A5Packet {
    private static final int FIRST_FRAME_DATA = 16;
    private static final int NEXT_FRAME_DATA = 19;

    private final int serial;
    private final byte command;
    private final byte[] data;

    public A5Packet(final int serial, final byte command, final byte[] data) {
        this.serial = serial;
        this.command = command;
        this.data = data;
    }

    public int getSerial() {
        return serial;
    }

    public byte getCommand() {
        return command;
    }

    /** Payload after the command byte. */
    public byte[] getData() {
        return data;
    }

    /** Full payload after the AA01 command version, including what would be the command byte. */
    public byte[] getContent() {
        final byte[] ret = new byte[data.length + 1];
        ret[0] = command;
        System.arraycopy(data, 0, ret, 1, data.length);
        return ret;
    }

    public List<byte[]> encode() {
        final ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(LifesenseConstants.COMMAND_VERSION, 0, LifesenseConstants.COMMAND_VERSION.length);
        body.write(command);
        body.write(data, 0, data.length);
        final long crc = crc32(body.toByteArray());
        body.write((int) (crc >> 24));
        body.write((int) (crc >> 16));
        body.write((int) (crc >> 8));
        body.write((int) crc);
        final byte[] bytes = body.toByteArray();
        if (bytes.length > 0xff) {
            throw new IllegalArgumentException("A5 packet too long: " + bytes.length);
        }

        final List<byte[]> frames = new ArrayList<>();
        int pos = 0;
        int frameIndex = 1;
        while (pos < bytes.length) {
            final int chunk = Math.min(bytes.length - pos, frameIndex == 1 ? FIRST_FRAME_DATA : NEXT_FRAME_DATA);
            final ByteArrayOutputStream frame = new ByteArrayOutputStream(20);
            if (frameIndex == 1) {
                frame.write(((serial >> 8) & 0xff) | 0x80);
                frame.write(serial & 0xff);
                frame.write(bytes.length);
            }
            frame.write(frameIndex);
            frame.write(bytes, pos, chunk);
            frames.add(frame.toByteArray());
            pos += chunk;
            frameIndex++;
        }
        return frames;
    }

    static long crc32(final byte[] bytes) {
        long crc = 0;
        for (final byte b : bytes) {
            crc ^= (b & 0xff);
            for (int i = 0; i < 8; i++) {
                crc = (crc & 1) != 0 ? (crc >>> 1) ^ 0xedb88320L : crc >>> 1;
            }
        }
        return crc & 0xffffffffL;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "A5Packet{serial=%04x, cmd=%02x, data=%s}", serial, command & 0xff, GB.hexdump(data));
    }

    /**
     * Reassembles frames received on a single characteristic into packets.
     */
    public static class Reassembler {
        private int serial;
        private int length;
        private ByteArrayOutputStream buffer;

        /**
         * @return the complete packet if this frame completed one, null otherwise
         * @throws IllegalArgumentException if the packet is malformed or the CRC does not match
         */
        @Nullable
        public A5Packet add(final byte[] frame) {
            if (frame.length == 0) {
                return null;
            }
            if ((frame[0] & 0x80) != 0) {
                if (frame.length < 4) {
                    throw new IllegalArgumentException("A5 first frame too short: " + GB.hexdump(frame));
                }
                serial = ((frame[0] & 0xff) << 8) | (frame[1] & 0xff);
                length = frame[2] & 0xff;
                buffer = new ByteArrayOutputStream(length);
                buffer.write(frame, 4, frame.length - 4);
            } else if (buffer != null) {
                buffer.write(frame, 1, frame.length - 1);
            } else {
                throw new IllegalArgumentException("A5 continuation frame without start: " + GB.hexdump(frame));
            }

            if (buffer.size() < length) {
                return null;
            }

            // Frames are padded with zeros, only take what the length says
            final byte[] bytes = Arrays.copyOf(buffer.toByteArray(), length);
            buffer = null;
            if (length < 7) {
                throw new IllegalArgumentException("A5 packet too short: " + GB.hexdump(bytes));
            }
            final byte[] body = Arrays.copyOf(bytes, length - 4);
            final long expectedCrc = ((bytes[length - 4] & 0xffL) << 24) | ((bytes[length - 3] & 0xffL) << 16) |
                    ((bytes[length - 2] & 0xffL) << 8) | (bytes[length - 1] & 0xffL);
            if (crc32(body) != expectedCrc) {
                throw new IllegalArgumentException("A5 packet CRC mismatch: " + GB.hexdump(bytes));
            }
            if (body[0] != LifesenseConstants.COMMAND_VERSION[0] || body[1] != LifesenseConstants.COMMAND_VERSION[1]) {
                throw new IllegalArgumentException("A5 packet with unknown command version: " + GB.hexdump(bytes));
            }
            return new A5Packet(serial, body[2], Arrays.copyOfRange(body, 3, body.length));
        }
    }
}
