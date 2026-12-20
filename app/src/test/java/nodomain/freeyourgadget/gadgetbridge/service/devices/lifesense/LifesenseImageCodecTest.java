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

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class LifesenseImageCodecTest {
    @Test
    public void testWeatherSummaryMatchesOfficialApp() {
        // Captured from the official app: 160x32 city image, 346 bytes compressed, sent at 22:19
        final LifesenseImageCodec.Image image = new LifesenseImageCodec.Image(160, 32, new byte[346]);
        final List<byte[]> writes = LifesenseImageCodec.wrap(LifesenseImageCodec.encodeWeatherSummary(image, 22, 19), 20);
        assertEquals(2, writes.size());
        assertArrayEquals(GB.hexStringToByteArray("01001b03010000a0002001011613000300000000"), writes.get(0));
        assertArrayEquals(GB.hexStringToByteArray("0200000000015a0001014e000000000000000000"), writes.get(1));
    }

    @Test
    public void testWeatherContent() {
        final byte[] data = new byte[346];
        data[0] = 0x4f;
        data[345] = (byte) 0xf0;
        final byte[] content = LifesenseImageCodec.encodeContent(LifesenseImageCodec.IMAGE_CMD_WEATHER, new LifesenseImageCodec.Image(160, 32, data));
        assertEquals(354, content.length);
        assertArrayEquals(GB.hexStringToByteArray("0302015a00004f"), Arrays.copyOf(content, 7));
        // sum16 of everything before it: 03 + 02 + 01 + 5a + 4f + f0
        assertEquals(0x01, content[352] & 0xff);
        assertEquals(0x9f, content[353] & 0xff);

        final List<byte[]> writes = LifesenseImageCodec.wrap(content, 20);
        assertEquals(19, writes.size());
        assertArrayEquals(GB.hexStringToByteArray("0101620302015a00004f00000000000000000000"), writes.get(0));
        assertArrayEquals(GB.hexStringToByteArray("130000000000000000000000f0019f0000000000"), writes.get(18));
    }
}
