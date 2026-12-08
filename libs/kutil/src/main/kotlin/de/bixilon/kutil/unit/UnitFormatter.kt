/*
 * Minosoft
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.unit

import de.bixilon.kutil.time.DurationUtil.inWholeWeeks
import de.bixilon.kutil.time.DurationUtil.weeks
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

object UnitFormatter {
    private val SI_PREFIXES = arrayOf("", "k", "M", "G", "T", "P", "E", "Z", "Y")

    fun Long.formatSI(): String {
        return formatUnit(this, SI_PREFIXES, 1000L)
    }

    fun Int.formatSI(): String {
        return this.toLong().formatSI()
    }

    fun formatUnit(number: Long, units: Array<String>, factor: Long): String {
        var currentFactor = 1L

        for (unit in units) {
            val fractionalFactor = currentFactor * 10
            if (number < fractionalFactor) {
                // comma
                val nonFractional = number / currentFactor
                val fractional = (number - (nonFractional * currentFactor)) * 10 / currentFactor
                return "$nonFractional.$fractional $unit"
            }
            val nextFactor = currentFactor * factor
            if (number < nextFactor) {
                return "${number / currentFactor} $unit"
            }

            currentFactor = nextFactor
        }

        return number.toString() // This number is far too big, no clue what we should do with it...
    }

    fun Duration.format(): String {
        if (this.isNegative()) {
            return "-" + (-this)._format()
        }
        return this._format()
    }

    fun formatFractional(value: Int, unit: String, factor: Int): String {
        val number = value / factor

        if (number >= 10) return "$number $unit" // value larger than 10, no fraction

        val fraction = (value % factor) * 10 / factor

        return "$number.$fraction $unit"
    }

    private fun Duration._format(): String {
        assert(!this.isNegative())

        return when {
            this == Duration.ZERO -> "0 s"
            this < 1.nanoseconds -> "<1 ns"
            this < 1.microseconds -> formatFractional(this.inWholeNanoseconds.toInt() * 1000, "ns", 1000)
            this < 1.milliseconds -> formatFractional(this.inWholeNanoseconds.toInt(), "µs", 1000)
            this < 1.seconds -> formatFractional(this.inWholeMicroseconds.toInt(), "ms", 1000)
            this < 1.minutes -> formatFractional(this.inWholeMilliseconds.toInt(), "s", 1000)

            this < 1.hours -> "${this.inWholeMinutes} m"
            this < 1.days -> "${this.inWholeHours} h"
            this < 1.weeks -> "${this.inWholeDays} d"
            else -> "${this.inWholeWeeks} w"

            // TODO: Months, Years (but they are not fixed in size...)
        }
    }
}
