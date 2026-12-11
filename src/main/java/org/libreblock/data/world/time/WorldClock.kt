/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.math.floor

/** One `minecraft:world_clock` entry: total ticks, fractional remainder and rate per world age tick (world/time-weather-sync, rules 3 to 5). */
class WorldClock(
    var total: Long = 0L,
    var partial: Float = 0.0f,
    var rate: Float = 1.0f,
) {
    val paused get() = rate == 0.0f

    fun advance(delta: Long) {
        val acc = partial.toDouble() + delta.toDouble() * rate.toDouble()
        val whole = floor(acc).toInt()
        partial = (acc - whole.toDouble()).toFloat()
        total += whole.toLong()
    }

    fun set(total: Long, partial: Float, rate: Float) {
        this.total = total
        this.partial = partial
        this.rate = rate
    }
}

/** The play connection's clocks, advanced to each new level world age (world/time-weather-sync, rules 2 and 5). */
class ClockManager {
    private val clocks: MutableMap<ResourceLocation, WorldClock> = LinkedHashMap()
    var last = 0L
        private set

    @Synchronized
    operator fun get(clock: ResourceLocation) = clocks.getOrPut(clock) { WorldClock() }

    @Synchronized
    fun total(clock: ResourceLocation?) = clock?.let { this[it].total } ?: 0L

    @Synchronized
    fun advance(age: Long) {
        val delta = age - last
        last = age
        for (clock in clocks.values) clock.advance(delta)
    }
}
