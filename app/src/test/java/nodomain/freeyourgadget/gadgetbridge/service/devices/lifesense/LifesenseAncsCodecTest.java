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

import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class LifesenseAncsCodecTest {
    @Test
    public void testIncomingCall() {
        final List<byte[]> writes = LifesenseAncsCodec.encodeIncomingCall("Bob");
        assertEquals(1, writes.size());
        assertArrayEquals(GB.hexStringToByteArray("01070100426f620114"), writes.get(0));
    }

    @Test
    public void testCallControlAck() {
        assertArrayEquals(GB.hexStringToByteArray("0105c0010100c2"), LifesenseAncsCodec.encodeCallControlAck(1));
    }

    @Test
    public void testMessageTitle() {
        assertArrayEquals(GB.hexStringToByteArray("0400000b00000000010002486900c3"),
                LifesenseAncsCodec.encodeMessageTitle(11, 1, "Hi"));
    }

    @Test
    public void testMessageContent() {
        final List<byte[]> parts = LifesenseAncsCodec.encodeMessageContent(4, 1, 3, "Hi", 100);
        assertEquals(1, parts.size());
        assertArrayEquals(GB.hexStringToByteArray("c1040000000101010300024869017e"), parts.get(0));
    }

    @Test
    public void testWrap() {
        final byte[] message = new byte[20];
        for (int i = 0; i < message.length; i++) {
            message[i] = (byte) (i + 1);
        }
        final List<byte[]> writes = LifesenseAncsCodec.wrap(message);
        assertEquals(2, writes.size());
        assertArrayEquals(GB.hexStringToByteArray("01140102030405060708090a0b0c0d0e0f101112"), writes.get(0));
        assertArrayEquals(GB.hexStringToByteArray("0213140000000000000000000000000000000000"), writes.get(1));
    }

    @Test
    public void testWrapShort() {
        final List<byte[]> writes = LifesenseAncsCodec.wrap(new byte[]{0x0a, 0x0b});
        assertEquals(1, writes.size());
        assertArrayEquals(GB.hexStringToByteArray("01020a0b"), writes.get(0));
    }

    @Test
    public void testTruncateUtf8() {
        // 'é' is 2 bytes and must not be cut in half
        assertArrayEquals(new byte[]{'a'}, LifesenseAncsCodec.truncateUtf8("aéb", 2));
        assertEquals(0, LifesenseAncsCodec.truncateUtf8(null, 2).length);
    }
}
