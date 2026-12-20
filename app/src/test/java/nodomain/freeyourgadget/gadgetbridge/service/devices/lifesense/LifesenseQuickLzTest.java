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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

public class LifesenseQuickLzTest {
    @Test
    public void testRoundTripSizes() {
        final Random random = new Random(42);
        for (int size = 1; size < 300; size++) {
            final byte[] sparse = new byte[size];
            for (int i = 0; i < size; i += 7) {
                sparse[i] = (byte) random.nextInt();
            }
            assertRoundTrip(sparse);

            final byte[] noise = new byte[size];
            random.nextBytes(noise);
            assertRoundTrip(noise);
        }
    }

    @Test
    public void testCompressesTextBitmap() {
        // 96x32 monochrome bitmap: mostly blank, a few repeating glyph-like rows
        final byte[] bitmap = new byte[96 * 32 / 8];
        for (int row = 8; row < 24; row++) {
            for (int col = 1; col < 10; col++) {
                bitmap[row * 12 + col] = (byte) ((row % 3 == 0) ? 0x3c : 0x66);
            }
        }
        final byte[] compressed = assertRoundTrip(bitmap);
        assertEquals(0x4f, compressed[0] & 0xff);
        assertTrue("compressed to " + compressed.length, compressed.length < bitmap.length / 2);
    }

    @Test
    public void testLongRuns() {
        assertRoundTrip(new byte[12800]);
        final byte[] stripes = new byte[5000];
        for (int i = 0; i < stripes.length; i++) {
            stripes[i] = (byte) (i / 300);
        }
        assertRoundTrip(stripes);
    }

    @Test
    public void testStoredWhenIncompressible() {
        final byte[] noise = new byte[64];
        new Random(1).nextBytes(noise);
        final byte[] compressed = LifesenseQuickLz.compress(noise);
        assertEquals(0x4e, compressed[0] & 0xff);
        assertEquals(64 + 9, compressed.length);
    }

    private static byte[] assertRoundTrip(final byte[] data) {
        final byte[] compressed = LifesenseQuickLz.compress(data);
        assertEquals(compressed.length, readLe(compressed, 1, 4));
        assertEquals(data.length, readLe(compressed, 5, 4));
        assertArrayEquals(data, decompress(compressed));
        return compressed;
    }

    /** Byte-wise QuickLZ 1.5 level 3 decompressor, following the reference implementation. */
    private static byte[] decompress(final byte[] src) {
        final int size = (int) readLe(src, 5, 4);
        final byte[] dst = new byte[size];
        if ((src[0] & 1) == 0) {
            System.arraycopy(src, 9, dst, 0, size);
            return dst;
        }
        final int lastDestinationByte = size - 1;
        final int lastMatchStart = lastDestinationByte - 6 - 4;
        int in = 9;
        int out = 0;
        long cword = 1;
        while (true) {
            if (cword == 1) {
                cword = readLe(src, in, 4);
                in += 4;
            }
            final long fetch = readLe(src, in, Math.min(4, src.length - in));
            if ((cword & 1) == 1) {
                cword >>>= 1;
                final int offset;
                final int length;
                if ((fetch & 3) == 0) {
                    offset = (int) ((fetch & 0xff) >>> 2);
                    length = 3;
                    in++;
                } else if ((fetch & 2) == 0) {
                    offset = (int) ((fetch & 0xffff) >>> 2);
                    length = 3;
                    in += 2;
                } else if ((fetch & 1) == 0) {
                    offset = (int) ((fetch & 0xffff) >>> 6);
                    length = (int) ((fetch >>> 2) & 15) + 3;
                    in += 2;
                } else if ((fetch & 127) != 3) {
                    offset = (int) ((fetch >>> 7) & 0x1ffff);
                    length = (int) ((fetch >>> 2) & 0x1f) + 2;
                    in += 3;
                } else {
                    offset = (int) (fetch >>> 15);
                    length = (int) ((fetch >>> 7) & 255) + 3;
                    in += 4;
                }
                assertTrue("offset " + offset, offset >= 3 && offset <= out);
                for (int i = 0; i < length; i++) {
                    dst[out + i] = dst[out + i - offset];
                }
                out += length;
            } else if (out < lastMatchStart) {
                dst[out++] = src[in++];
                cword >>>= 1;
            } else {
                while (out <= lastDestinationByte) {
                    if (cword == 1) {
                        in += 4;
                        cword = 1L << 31;
                    }
                    dst[out++] = src[in++];
                    cword >>>= 1;
                }
                assertEquals("trailing bytes", src.length, in);
                return dst;
            }
        }
    }

    private static long readLe(final byte[] data, final int pos, final int bytes) {
        long value = 0;
        for (int i = 0; i < bytes; i++) {
            value |= (long) (data[pos + i] & 0xff) << (8 * i);
        }
        return value;
    }
}
