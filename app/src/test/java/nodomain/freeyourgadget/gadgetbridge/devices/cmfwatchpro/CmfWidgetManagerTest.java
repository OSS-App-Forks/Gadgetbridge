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
package nodomain.freeyourgadget.gadgetbridge.devices.cmfwatchpro;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class CmfWidgetManagerTest {
    // Pages as reported by a Watch Pro 2 (a06d, without the leading 01 and flag)
    private static final String PAGES = "0401025D00570201031900" + "2E002300" + "01035C0004005A02" + "010348005100" + "5300";

    @Test
    public void decodeEncode() {
        final List<List<String>> pages = CmfWidgetManager.decodePages(PAGES);
        assertEquals(4, pages.size());
        assertEquals(Arrays.asList("93:0", "87:2"), pages.get(0));
        assertEquals(Arrays.asList("25:0", "46:0", "35:0"), pages.get(1));
        assertEquals(Arrays.asList("92:0", "4:0", "90:2"), pages.get(2));
        assertEquals(PAGES, CmfWidgetManager.encodePages(pages));
    }
}
