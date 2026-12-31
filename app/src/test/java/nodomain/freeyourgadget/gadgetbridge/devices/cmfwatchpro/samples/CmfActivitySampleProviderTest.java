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
package nodomain.freeyourgadget.gadgetbridge.devices.cmfwatchpro.samples;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.CmfActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.User;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class CmfActivitySampleProviderTest extends TestBase {
    private GBDevice dummyGBDevice;

    @Override
    public void setUp() throws Exception {
        super.setUp();
        dummyGBDevice = createDummyGDevice("00:00:00:00:20");
    }

    private CmfActivitySample sample(final CmfActivitySampleProvider provider, final int timestamp,
                                     final int cumulativeSteps, final User user, final Device device) {
        final CmfActivitySample sample = provider.createActivitySample();
        sample.setProvider(provider);
        sample.setTimestamp(timestamp);
        sample.setRawKind(0);
        sample.setRawIntensity(0);
        sample.setHeartRate(ActivitySample.NOT_MEASURED);
        sample.setSteps(cumulativeSteps);
        sample.setUserId(user.getId());
        sample.setDeviceId(device.getId());
        return sample;
    }

    private static int ts(final String iso) {
        return (int) Instant.parse(iso).getEpochSecond();
    }

    private static int totalSteps(final List<CmfActivitySample> samples) {
        int total = 0;
        for (final CmfActivitySample s : samples) {
            if (s.getSteps() > 0) {
                total += s.getSteps();
            }
        }
        return total;
    }

    /**
     * The watch reports cumulative day totals. The first sample of each day must keep its steps
     * rather than being zeroed against itself by an inclusive previous-sample lookup.
     */
    @Test
    public void testFirstSampleOfDayKeepsItsSteps() {
        final TimeZone defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            final CmfActivitySampleProvider provider = new CmfActivitySampleProvider(dummyGBDevice, daoSession);
            final User user = DBHelper.getUser(daoSession);
            final Device device = DBHelper.getDevice(dummyGBDevice, daoSession);

            // Day 1: 300 by 01:00, 1500 by end of day; nothing on Day 2; 100 on Day 3
            provider.addGBActivitySamples(Arrays.asList(
                    sample(provider, ts("2026-06-01T01:00:00Z"), 300, user, device),
                    sample(provider, ts("2026-06-01T12:00:00Z"), 1000, user, device),
                    sample(provider, ts("2026-06-01T23:59:55Z"), 1500, user, device),
                    sample(provider, ts("2026-06-03T10:00:00Z"), 100, user, device),
                    sample(provider, ts("2026-06-03T10:15:00Z"), 100, user, device)
            ));

            final List<CmfActivitySample> day1 = provider.getAllActivitySamples(
                    ts("2026-06-01T00:00:00Z"), ts("2026-06-01T23:59:59Z"));
            assertEquals(1500, totalSteps(day1));

            final List<CmfActivitySample> day3 = provider.getAllActivitySamples(
                    ts("2026-06-03T00:00:00Z"), ts("2026-06-03T23:59:59Z"));
            assertEquals(100, totalSteps(day3));
        } finally {
            TimeZone.setDefault(defaultTimeZone);
        }
    }
}
