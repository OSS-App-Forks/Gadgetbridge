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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.Instant;

public class CmfWorldClockCitiesTest {
    // When the official app sent these entries
    private static final Instant NOW = Instant.parse("2026-10-28T13:19:00Z");

    @Test
    public void matchesOfficialApp() {
        assertCity("Australia/Adelaide", 2, 3600, 0x6ac12d88, 0x6bb11e88);
        assertCity("Europe/Amsterdam", 7, 3600, 0x6ba85b90, 0x6cc67110);
        assertCity("America/Chicago", 125, 3600, 1772956800, 1793516400);
    }

    @Test
    public void noDst() {
        assertCity("Asia/Dubai", 1, 0, 0, 0);
    }

    @Test
    public void sameOffsetFallback() {
        // Not in the table, same offsets as Asia/Dubai
        assertEquals(Integer.valueOf(1), CmfWorldClockCities.findCityId("Asia/Tbilisi", NOW));
    }

    private static void assertCity(final String zone, final int expectedId, final int shift, final int start, final int end) {
        final Integer cityId = CmfWorldClockCities.findCityId(zone, NOW);
        assertEquals(Integer.valueOf(expectedId), cityId);
        assertArrayEquals(new int[]{shift, start, end}, CmfWorldClockCities.getDst(CmfWorldClockCities.getZoneId(cityId), NOW));
    }
}
