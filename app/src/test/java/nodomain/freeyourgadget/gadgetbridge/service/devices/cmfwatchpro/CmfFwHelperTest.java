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
package nodomain.freeyourgadget.gadgetbridge.service.devices.cmfwatchpro;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

public class CmfFwHelperTest {
    @Test
    public void agpsValidUntil() {
        // Section 1 with 3 records: 2 slots of 6 hours, starting 2026-10-27 00:00 GPS time
        final int firstSlot = 0x0642c0;
        final byte[] agps = new byte[16 + 3 * 72 + 16];
        System.arraycopy("00000001000000d8".getBytes(StandardCharsets.US_ASCII), 0, agps, 0, 16);
        writeSlot(agps, 16, firstSlot, 1);
        writeSlot(agps, 16 + 72, firstSlot, 2);
        writeSlot(agps, 16 + 144, firstSlot + 6, 1);

        assertEquals(Instant.parse("2026-10-27T12:00:00Z").toEpochMilli(), CmfFwHelper.parseAgpsValidUntil(agps));
    }

    @Test
    public void agpsInvalidHeader() {
        assertEquals(0, CmfFwHelper.parseAgpsValidUntil("00000001zzzzzzzz".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(0, CmfFwHelper.parseAgpsValidUntil(new byte[4]));
    }

    private static void writeSlot(final byte[] agps, final int offset, final int gpsHours, final int satellite) {
        agps[offset] = (byte) gpsHours;
        agps[offset + 1] = (byte) (gpsHours >> 8);
        agps[offset + 2] = (byte) (gpsHours >> 16);
        agps[offset + 3] = (byte) satellite;
    }
}
