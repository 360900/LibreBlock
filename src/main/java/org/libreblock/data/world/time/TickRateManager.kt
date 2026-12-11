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

import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity

/** The level's tick rate, freeze and step state (world/time-weather-sync, rules 14 to 18). */
class TickRateManager {
    var rate = DEFAULT_RATE
        private set
    var nanosPerTick = DEFAULT_NANOS
        private set
    var frozen = false
        private set
    var steps = 0
        private set
    var runningNormally = true
        private set

    val millisPerTick get() = nanosPerTick.toFloat() / 1000000.0f
    val stepping get() = steps > 0
    val relativeSpeed get() = if (rate > DEFAULT_RATE) rate / DEFAULT_RATE else 1.0f

    fun reset() {
        rate = DEFAULT_RATE
        nanosPerTick = DEFAULT_NANOS
        frozen = false
        steps = 0
        runningNormally = true
    }

    fun state(rate: Float, frozen: Boolean) {
        this.rate = maxOf(rate, 1.0f)
        this.nanosPerTick = (1000000000.0 / this.rate.toDouble()).toLong()
        this.frozen = frozen
    }

    fun step(steps: Int) {
        this.steps = steps
    }

    fun tick() {
        runningNormally = !frozen || steps > 0
        if (steps > 0) steps--
    }

    fun isFrozen(entity: Entity) = !runningNormally && entity !is PlayerEntity && !entity.carriesPlayer()

    private fun Entity.carriesPlayer(): Boolean = attachment.passengerList.any { it is PlayerEntity || it.carriesPlayer() }

    companion object {
        const val DEFAULT_RATE = 20.0f
        const val DEFAULT_NANOS = 50000000L
    }
}
