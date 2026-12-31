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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class A5PacketTest {
    @Test
    public void testEncodeSingleFrame() {
        // auth response starting random code pairing, captured from the official app
        final List<byte[]> frames = new A5Packet(0x8001, (byte) 0x05, new byte[0]).encode();
        assertEquals(1, frames.size());
        assertArrayEquals(GB.hexStringToByteArray("80010701aa0105bd9e1d78"), frames.get(0));
    }

    @Test
    public void testEncodeMultiFrame() {
        // device info response with the user info, captured from the official app
        final byte[] data = GB.hexStringToByteArray("6adf144fff000258ff00001101000186a000000000000108001600");
        final List<byte[]> frames = new A5Packet(0x8003, (byte) 0x50, data).encode();
        assertEquals(2, frames.size());
        assertArrayEquals(GB.hexStringToByteArray("80032201aa01506adf144fff000258ff00001101"), frames.get(0));
        assertArrayEquals(GB.hexStringToByteArray("02000186a000000000000108001600939e0051"), frames.get(1));
    }

    @Test
    public void testDecodeLoginRequest() {
        final A5Packet.Reassembler reassembler = new A5Packet.Reassembler();
        assertNull(reassembler.add(GB.hexStringToByteArray("80011701aa010102030405060708090a0b0c0d0e")));
        final A5Packet packet = reassembler.add(GB.hexStringToByteArray("020f1004f8e157f2000000000000000000000000"));
        assertNotNull(packet);
        assertEquals(0x8001, packet.getSerial());
        assertArrayEquals(GB.hexStringToByteArray("0102030405060708090a0b0c0d0e0f1004"), packet.getContent());
    }

    @Test
    public void testDecodeDeviceInfo() {
        final A5Packet.Reassembler reassembler = new A5Packet.Reassembler();
        assertNull(reassembler.add(GB.hexStringToByteArray("80032901aa015001020304050634333652305430")));
        assertNull(reassembler.add(GB.hexStringToByteArray("02363248313030460300000000312e332e302e36")));
        final A5Packet packet = reassembler.add(GB.hexStringToByteArray("033200c882013800000000000000000000000000"));
        assertNotNull(packet);
        assertEquals(0x8003, packet.getSerial());
        assertEquals(0x50, packet.getCommand());
        assertArrayEquals(GB.hexStringToByteArray("01020304050634333652305430363248313030460300000000312e332e302e363200"), packet.getData());
    }

    @Test(expected = IllegalArgumentException.class)
    public void testDecodeBadCrc() {
        new A5Packet.Reassembler().add(GB.hexStringToByteArray("80010701aa0105bd9e1d79"));
    }
}
