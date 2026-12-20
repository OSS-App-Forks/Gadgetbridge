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

import androidx.annotation.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.zone.ZoneRules;
import java.time.zone.ZoneOffsetTransition;

/**
 * The watch has its own table of world clock cities, referenced by id. The base UTC offset comes
 * from the watch, the phone only sends the DST shift and the current or next DST period.
 * Ids follow the order of the city list in the official app.
 */
public final class CmfWorldClockCities {
    private static final Object[][] CITIES = new Object[][]{
            {1, "Asia/Dubai"}, {2, "Australia/Adelaide"}, {3, "Africa/Algiers"},
            {4, "America/Edmonton"}, {5, "Asia/Almaty"}, {6, "America/Anchorage"},
            {7, "Europe/Amsterdam"}, {8, "Europe/Istanbul"}, {9, "Asia/Amman"},
            {10, "Indian/Antananarivo"}, {11, "Pacific/Auckland"}, {12, "Europe/Oslo"},
            {13, "Asia/Baghdad"}, {14, "Europe/Paris"}, {15, "America/Sao_Paulo"},
            {16, "Asia/Shanghai"}, {17, "Asia/Beirut"}, {18, "Europe/Berlin"},
            {19, "Europe/Budapest"}, {20, "Europe/Bucharest"}, {21, "Europe/Prague"},
            {22, "Australia/Brisbane"}, {23, "Europe/Brussels"}, {24, "America/Argentina/Buenos_Aires"},
            {25, "Asia/Chita"}, {26, "Australia/Darwin"}, {27, "Asia/Dhaka"},
            {28, "Asia/Tehran"}, {29, "Asia/Dubai"}, {30, "Asia/Tokyo"},
            {31, "Europe/Dublin"}, {32, "America/Toronto"}, {33, "Europe/Berlin"},
            {34, "America/Phoenix"}, {35, "Asia/Vladivostok"}, {36, "Europe/Copenhagen"},
            {37, "Africa/Harare"}, {38, "America/Havana"}, {39, "Europe/Helsinki"},
            {40, "Asia/Ho_Chi_Minh"}, {41, "Europe/Warsaw"}, {42, "America/New_York"},
            {43, "Pacific/Auckland"}, {44, "Asia/Kathmandu"}, {45, "America/Caracas"},
            {46, "Europe/Kaliningrad"}, {47, "Europe/Kyiv"}, {48, "Asia/Kuala_Lumpur"},
            {49, "Asia/Phnom_Penh"}, {50, "America/Jamaica"}, {51, "America/Los_Angeles"},
            {52, "Asia/Kabul"}, {53, "Africa/Cairo"}, {54, "Africa/Johannesburg"},
            {55, "Asia/Karachi"}, {56, "Asia/Kamchatka"}, {57, "Africa/Casablanca"},
            {58, "Africa/Khartoum"}, {59, "Asia/Kuwait"}, {60, "America/La_Paz"},
            {61, "Africa/Lagos"}, {62, "Atlantic/Reykjavik"}, {63, "America/Lima"},
            {64, "Europe/Lisbon"}, {65, "Asia/Riyadh"}, {66, "America/Sao_Paulo"},
            {67, "Europe/London"}, {68, "Europe/Rome"}, {69, "America/Los_Angeles"},
            {70, "Europe/Madrid"}, {71, "Asia/Magadan"}, {72, "America/Managua"},
            {73, "Asia/Bangkok"}, {74, "Asia/Manila"}, {75, "Asia/Muscat"},
            {76, "America/Montevideo"}, {77, "Asia/Kolkata"}, {78, "America/Los_Angeles"},
            {79, "Europe/Minsk"}, {80, "Europe/Moscow"}, {81, "America/Mexico_City"},
            {82, "America/Nassau"}, {83, "Africa/Nairobi"}, {84, "America/New_York"},
            {85, "Asia/Pyongyang"}, {86, "Australia/Perth"}, {87, "Atlantic/Cape_Verde"},
            {88, "Europe/Zurich"}, {89, "Europe/Zagreb"}, {90, "Europe/Samara"},
            {91, "Europe/Moscow"}, {92, "Indian/Christmas"}, {93, "America/Santiago"},
            {94, "America/Puerto_Rico"}, {95, "America/El_Salvador"}, {96, "Asia/Seoul"},
            {97, "Europe/Stockholm"}, {98, "Europe/Sofia"}, {99, "Pacific/Fiji"},
            {100, "Asia/Taipei"}, {101, "Europe/Tallinn"}, {102, "Pacific/Honolulu"},
            {103, "America/Tegucigalpa"}, {104, "America/Guatemala"}, {105, "Europe/Vienna"},
            {106, "Africa/Windhoek"}, {107, "America/Vancouver"}, {108, "America/Winnipeg"},
            {109, "Asia/Hong_Kong"}, {110, "Asia/Kolkata"}, {111, "Australia/Sydney"},
            {112, "Asia/Singapore"}, {113, "Asia/Novosibirsk"}, {114, "Africa/Addis_Ababa"},
            {115, "Europe/Athens"}, {116, "Asia/Aden"}, {117, "Asia/Jakarta"},
            {118, "Asia/Yangon"}, {119, "America/Asuncion"}, {120, "America/New_York"},
            {121, "Asia/Jerusalem"}, {122, "Asia/Irkutsk"}, {123, "Asia/Karachi"},
            {124, "Europe/Istanbul"}, {125, "America/Chicago"},
    };

    private CmfWorldClockCities() {
    }

    /**
     * Find the watch city for a time zone: same rules if possible, otherwise the same offset now
     * and in 6 months.
     */
    @Nullable
    public static Integer findCityId(final String timeZoneId, final Instant now) {
        final ZoneRules rules;
        try {
            rules = ZoneId.of(timeZoneId).getRules();
        } catch (final Exception e) {
            return null;
        }

        for (final Object[] city : CITIES) {
            if (ZoneId.of((String) city[1]).getRules().equals(rules)) {
                return (Integer) city[0];
            }
        }

        final Instant later = now.plusSeconds(183L * 24 * 3600);
        for (final Object[] city : CITIES) {
            final ZoneRules cityRules = ZoneId.of((String) city[1]).getRules();
            if (cityRules.getOffset(now).equals(rules.getOffset(now)) && cityRules.getOffset(later).equals(rules.getOffset(later))) {
                return (Integer) city[0];
            }
        }

        return null;
    }

    @Nullable
    public static String getZoneId(final int cityId) {
        for (final Object[] city : CITIES) {
            if ((Integer) city[0] == cityId) {
                return (String) city[1];
            }
        }
        return null;
    }

    /**
     * @return DST shift in seconds, start and end of the current or next DST period (epoch
     * seconds), or all zeros if the zone does not observe DST
     */
    public static int[] getDst(final String zoneId, final Instant now) {
        final ZoneRules rules = ZoneId.of(zoneId).getRules();

        if (rules.isDaylightSavings(now)) {
            final ZoneOffsetTransition start = rules.previousTransition(now);
            final ZoneOffsetTransition end = rules.nextTransition(now);
            if (start != null && end != null) {
                return new int[]{(int) rules.getDaylightSavings(now).getSeconds(), (int) start.toEpochSecond(), (int) end.toEpochSecond()};
            }
        } else {
            final ZoneOffsetTransition start = rules.nextTransition(now);
            if (start != null && rules.isDaylightSavings(start.getInstant())) {
                final ZoneOffsetTransition end = rules.nextTransition(start.getInstant());
                if (end != null) {
                    return new int[]{(int) rules.getDaylightSavings(start.getInstant()).getSeconds(), (int) start.toEpochSecond(), (int) end.toEpochSecond()};
                }
            }
        }

        return new int[]{0, 0, 0};
    }
}
