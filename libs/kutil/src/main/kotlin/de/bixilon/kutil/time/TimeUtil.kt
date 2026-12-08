/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.time

import java.text.SimpleDateFormat
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource


object TimeUtil {
    val NULL = now() // TODO

    fun now() = TimeSource.Monotonic.markNow()

    fun SimpleDateFormat.format1(instant: Instant) = format(instant.toEpochMilli())

    fun SimpleDateFormat.format1(instant: kotlin.time.Instant) = format(instant.toEpochMilliseconds())


    fun sleep(duration: Duration) {
        assert(duration > Duration.ZERO)
        val millis = duration.inWholeMilliseconds
        if (duration == Duration.INFINITE || millis == Long.MAX_VALUE) {
            // BUG in jdk 11: when providing nanos the long might overflow and end up negative.
            return Thread.sleep(Long.MAX_VALUE)
        }
        val nanos = (duration.inWholeNanoseconds % 1.milliseconds.inWholeNanoseconds).toInt()

        Thread.sleep(millis, nanos)
    }
}
