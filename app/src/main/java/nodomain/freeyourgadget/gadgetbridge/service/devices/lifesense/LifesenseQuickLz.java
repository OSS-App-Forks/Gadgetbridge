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

import java.util.Arrays;

/**
 * Compressor for the QuickLZ 1.5 level 3 stream format, which the watch expects for images.
 * <p>
 * A stream is a 9 byte header {@code [flags][totalSize:4 LE][rawSize:4 LE]} followed by groups of
 * a 32 bit little-endian control word and up to 31 items. Bit n of the control word tells whether
 * item n is a literal byte (0) or a back reference (1), bit 31 is a sentinel. The last 10 bytes of
 * the data are always literals, and back references leave at least the last 4 bytes alone.
 */
final class LifesenseQuickLz {
    static final int HEADER_SIZE = 9;

    private static final int FLAG_COMPRESSED = 0x01;
    private static final int FLAG_LONG_HEADER = 0x02;
    private static final int LEVEL = 3;
    private static final int FLAG_MARKER = 0x40;

    private static final int UNCOMPRESSED_END = 4;
    private static final int UNCONDITIONAL_MATCHLEN = 6;
    private static final int MIN_MATCHLEN = 3;
    private static final int MAX_MATCHLEN = 255;
    /** Decompressors may copy overlapping references in steps of 3 bytes. */
    private static final int MIN_OFFSET = 3;
    private static final int MAX_OFFSET = (1 << 17) - 1;

    private static final int HASH_BITS = 12;
    private static final int MAX_CANDIDATES = 16;

    private LifesenseQuickLz() {
    }

    /** Compresses the data, or stores it uncompressed when that is not smaller. */
    static byte[] compress(final byte[] src) {
        final int lastByte = src.length - 1;
        final int lastMatchStart = lastByte - UNCONDITIONAL_MATCHLEN - UNCOMPRESSED_END;
        // Worst case: all literals, with a control word for every 31 of them
        final byte[] dst = new byte[HEADER_SIZE + src.length + 4 * (src.length / 31 + 1)];
        final int[] head = new int[1 << HASH_BITS];
        final int[] previous = new int[src.length];
        Arrays.fill(head, -1);

        int out = HEADER_SIZE;
        int cwordPos = out;
        out += 4;
        long cword = 1L << 31;
        int pos = 0;
        int hashed = 0;
        while (pos <= lastMatchStart) {
            if ((cword & 1) == 1) {
                writeLe(dst, cwordPos, (cword >>> 1) | (1L << 31), 4);
                cwordPos = out;
                out += 4;
                cword = 1L << 31;
            }

            for (; hashed < pos; hashed++) {
                insert(src, hashed, head, previous);
            }
            final int remaining = Math.min(MAX_MATCHLEN, lastByte - pos + 1 - UNCOMPRESSED_END);
            int bestLength = 0;
            int bestOffset = 0;
            int candidate = head[hash(src, pos)];
            for (int i = 0; i < MAX_CANDIDATES && candidate >= 0 && pos - candidate <= MAX_OFFSET; i++) {
                if (pos - candidate >= MIN_OFFSET) {
                    int length = 0;
                    while (length < remaining && src[candidate + length] == src[pos + length]) {
                        length++;
                    }
                    if (length > bestLength) {
                        bestLength = length;
                        bestOffset = pos - candidate;
                    }
                }
                candidate = previous[candidate];
            }

            if (bestLength >= MIN_MATCHLEN) {
                cword = (cword >>> 1) | (1L << 31);
                out = writeReference(dst, out, bestOffset, bestLength);
                pos += bestLength;
            } else {
                dst[out++] = src[pos++];
                cword >>>= 1;
            }
        }
        while (pos <= lastByte) {
            if ((cword & 1) == 1) {
                writeLe(dst, cwordPos, (cword >>> 1) | (1L << 31), 4);
                cwordPos = out;
                out += 4;
                cword = 1L << 31;
            }
            dst[out++] = src[pos++];
            cword >>>= 1;
        }
        while ((cword & 1) != 1) {
            cword >>>= 1;
        }
        writeLe(dst, cwordPos, (cword >>> 1) | (1L << 31), 4);

        if (out >= src.length + HEADER_SIZE) {
            return stored(src);
        }
        writeHeader(dst, true, out, src.length);
        return Arrays.copyOf(dst, out);
    }

    static byte[] stored(final byte[] src) {
        final byte[] dst = new byte[src.length + HEADER_SIZE];
        writeHeader(dst, false, dst.length, src.length);
        System.arraycopy(src, 0, dst, HEADER_SIZE, src.length);
        return dst;
    }

    private static int writeReference(final byte[] dst, final int out, final int offset, final int length) {
        if (length == 3 && offset <= 63) {
            dst[out] = (byte) (offset << 2);
            return out + 1;
        }
        if (length == 3 && offset <= 16383) {
            writeLe(dst, out, (offset << 2) | 1, 2);
            return out + 2;
        }
        if (length <= 18 && offset <= 1023) {
            writeLe(dst, out, ((length - 3) << 2) | (offset << 6) | 2, 2);
            return out + 2;
        }
        if (length <= 33) {
            writeLe(dst, out, ((length - 2) << 2) | ((long) offset << 7) | 3, 3);
            return out + 3;
        }
        writeLe(dst, out, ((long) (length - 3) << 7) | ((long) offset << 15) | 3, 4);
        return out + 4;
    }

    private static void insert(final byte[] src, final int pos, final int[] head, final int[] previous) {
        if (pos + 2 >= src.length) {
            return;
        }
        final int hash = hash(src, pos);
        previous[pos] = head[hash];
        head[hash] = pos;
    }

    private static int hash(final byte[] src, final int pos) {
        final int value = (src[pos] & 0xff) | (src[pos + 1] & 0xff) << 8 | (src[pos + 2] & 0xff) << 16;
        return (value * 0x9E3779B1) >>> (32 - HASH_BITS);
    }

    private static void writeHeader(final byte[] dst, final boolean compressed, final int totalSize, final int rawSize) {
        dst[0] = (byte) (FLAG_MARKER | (LEVEL << 2) | FLAG_LONG_HEADER | (compressed ? FLAG_COMPRESSED : 0));
        writeLe(dst, 1, totalSize, 4);
        writeLe(dst, 5, rawSize, 4);
    }

    private static void writeLe(final byte[] dst, final int pos, final long value, final int bytes) {
        for (int i = 0; i < bytes; i++) {
            dst[pos + i] = (byte) (value >>> (8 * i));
        }
    }
}
