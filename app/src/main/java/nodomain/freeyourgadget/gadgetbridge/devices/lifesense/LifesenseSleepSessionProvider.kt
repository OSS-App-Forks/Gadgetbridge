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
package nodomain.freeyourgadget.gadgetbridge.devices.lifesense

import nodomain.freeyourgadget.gadgetbridge.devices.LifesenseSleepSessionSampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.LifesenseSleepStageSampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.SleepSessionProvider
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession
import nodomain.freeyourgadget.gadgetbridge.model.SleepStage

class LifesenseSleepSessionProvider(
    private val device: GBDevice,
    private val session: DaoSession
) : SleepSessionProvider {
    override fun getSleepSessions(tsFrom: Int, tsTo: Int): List<SleepSession> {
        val sleepSessions = ArrayList<SleepSession>()

        val fromMillis: Long = (tsFrom - LOOK_BACK_SECONDS) * 1000L
        val toMillis: Long = tsTo * 1000L

        val sleepSessionSampleProvider = LifesenseSleepSessionSampleProvider(device, session)
        val sleepSessionSamples = sleepSessionSampleProvider.getAllSamples(fromMillis, toMillis)
        if (sleepSessionSamples.isEmpty()) {
            return emptyList()
        }

        val sleepStagesSampleProvider = LifesenseSleepStageSampleProvider(device, session)

        for (sessionSample in sleepSessionSamples) {
            val wakeupTime = sessionSample.wakeupTime ?: continue
            val stageSamples = sleepStagesSampleProvider.getAllSamples(sessionSample.timestamp, wakeupTime)

            // Stage durations are stored in minutes
            val unsanitizedStages = stageSamples.map {
                SleepStage(
                    sleepStageToActivityKind(it.stage),
                    it.timestamp,
                    it.timestamp + it.duration * 60 * 1000L
                )
            }

            SleepSessionProvider.sanitizeStages(
                unsanitizedStages,
                sessionSample.timestamp,
                wakeupTime
            )?.let { sleepSessions.add(it) }
        }

        return sleepSessions
            .filter { (it.startTime / 1000L) in tsFrom..<tsTo }
            .sortedBy { it.startTime }
    }

    companion object {
        private const val LOOK_BACK_SECONDS: Int = 12 * 60 * 60

        fun sleepStageToActivityKind(sleepStage: Int): ActivityKind {
            return when (sleepStage) {
                LifesenseConstants.SLEEP_STAGE_AWAKE -> ActivityKind.AWAKE_SLEEP
                LifesenseConstants.SLEEP_STAGE_LIGHT -> ActivityKind.LIGHT_SLEEP
                LifesenseConstants.SLEEP_STAGE_DEEP -> ActivityKind.DEEP_SLEEP
                LifesenseConstants.SLEEP_STAGE_REM -> ActivityKind.REM_SLEEP
                else -> ActivityKind.UNKNOWN
            }
        }
    }
}
