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

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LifesenseWeatherTypeTest {
    @Test
    public void testNightVariants() {
        assertEquals(0, LifesenseDeviceSupport.weatherType(800, false));
        assertEquals(1, LifesenseDeviceSupport.weatherType(800, true));
        assertEquals(4, LifesenseDeviceSupport.weatherType(801, true));
        assertEquals(6, LifesenseDeviceSupport.weatherType(803, true));
        // no night icon for overcast and rain
        assertEquals(7, LifesenseDeviceSupport.weatherType(804, true));
        assertEquals(12, LifesenseDeviceSupport.weatherType(501, true));
        assertEquals(0xff, LifesenseDeviceSupport.weatherType(999, true));
    }
}
