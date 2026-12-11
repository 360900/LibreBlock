/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.time

import kotlin.math.abs

class WorldTime(
    time: Long = 0L,
    age: Long = 0L,
    val fraction: Float = 0.0f,
    val rate: Float = 0.0f,
) {
    /** Total ticks of the dimension's default clock, sampled by the timelines (rendering/sky, rule 18). */
    val clock = time
    val time = Math.floorMod(time, TICKS_PER_DAY.toLong()).toInt()
    val cycling get() = rate != 0.0f

    val age = abs(age)

    val moonPhase = MoonPhases[(this.age / TICKS_PER_DAY % MoonPhases.VALUES.size).toInt()] // ToDo: Verify
    val phase = DayPhases.of(this.time)
    val progress = phase.getProgress(this.time)

    val day = (this.age + 6000) / TICKS_PER_DAY // day changes at midnight (18k)


    /** One client tick later: the clock advances by [rate], the age by one. */
    fun tick(): WorldTime {
        val advanced = fraction + rate
        val whole = kotlin.math.floor(advanced)
        return WorldTime(clock + whole.toLong(), age + 1, advanced - whole, rate)
    }

    companion object {
        const val TICKS_PER_DAY = 24000
        const val TICKS_PER_DAYf = TICKS_PER_DAY.toFloat()
    }
}
