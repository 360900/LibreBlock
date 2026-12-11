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

/** Level world age and the dimension's default clock as last ticked (world/time-weather-sync, rules 1, 8, 9 and 11). */
class WorldTime(
    val age: Long = 0L,
    val clock: Long = 0L,
    val paused: Boolean = false,
) {
    val time = Math.floorMod(clock, TICKS_PER_DAY.toLong()).toInt()
    val phase = DayPhases.of(time)
    val moonPhase = MoonPhases[(Math.floorMod(clock, MOON_PERIOD) / TICKS_PER_DAY).toInt()]
    val day = (clock / TICKS_PER_DAY).toInt()

    companion object {
        const val TICKS_PER_DAY = 24000
        const val MOON_PERIOD = 192000L

        /** Global shader time uniform: signed remainder of the world age, not euclidean (Constants and formulas). */
        fun shaderTime(age: Long, partial: Float) = ((age % TICKS_PER_DAY).toFloat() + partial) / TICKS_PER_DAY.toFloat()
    }
}
