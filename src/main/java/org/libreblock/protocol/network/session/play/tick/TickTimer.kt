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

package org.libreblock.protocol.network.session.play.tick

import org.libreblock.util.MonotonicClock
import kotlin.math.ceil
import kotlin.time.Duration.Companion.milliseconds

/** The client tick timer: target interval, residual ticks and partial tick selection (world/time-weather-sync). */
class TickTimer {
    @Volatile
    var target = BASE
        private set
    @Volatile
    var residual = 0.0f
        private set
    @Volatile
    var frozen = false
    @Volatile
    var last = 0L
        private set
    var delta = 0.0f
        private set
    val interval get() = target.toDouble().milliseconds
    var pausedResidual = 0.0f
        private set
    var paused = false
        set(value) {
            if (value && !field) pausedResidual = residual else if (!value && field) residual = pausedResidual
            field = value
        }
    private var lastReal = 0L
    private var realDelta = 0.0f

    /** Real-time ticks since the previous frame, 0.5 after a spike above 350 ms (other/client-lifecycle-telemetry). */
    val realtimeDelta get() = if (realDelta > MAX_REALTIME_DELTA) 0.5f else realDelta

    /** Advances by the milliseconds since the last call, the first from 0 ms, and returns the whole ticks to run. */
    @Synchronized
    fun advance(now: Long, target: Float): Int {
        this.target = target
        delta = (now - last).toFloat() / target
        val residual = this.residual + delta
        val ticks = residual.toInt()
        this.residual = residual - ticks
        last = now
        return ticks
    }

    /** The ticks [advance] would return, without advancing. */
    @Synchronized
    fun due(now: Long, target: Float): Int = (residual + (now - last).toFloat() / target).toInt()

    /** The milliseconds from [now] until [advance] has a tick to run, at least 1. */
    @Synchronized
    internal fun untilTick(now: Long): Long = (ceil((1.0f - residual) * target).toLong() - (now - last)).coerceAtLeast(1L)

    /** Counts from [now], without a remainder. */
    @Synchronized
    fun restart(now: Long) {
        residual = 0.0f
        last = now
    }

    /** Goes on where [other] stands, with its remainder. */
    @Synchronized
    fun follow(other: TickTimer) {
        target = other.target
        delta = other.delta
        residual = other.residual
        last = other.last
    }

    fun advanceReal(now: Long) {
        realDelta = (now - lastReal).toFloat() / BASE
        lastReal = now
    }

    /** The partial tick of the last advance, kept while paused (other/client-lifecycle-telemetry). */
    fun partial(ignoreFrozen: Boolean) = when {
        !ignoreFrozen && frozen -> 1.0f
        paused -> pausedResidual
        else -> residual
    }

    fun unfrozen() = partial(true)

    fun world() = partial(false)

    fun entity(frozen: Boolean) = if (frozen) world() else unfrozen()

    fun camera(frozen: Boolean) = if (frozen) 1.0f else unfrozen()

    companion object {
        const val BASE = 50.0f
        const val MAX_TICKS = 10
        const val MAX_REALTIME_DELTA = 7.0f

        /** The client's game time accumulator: one per client, with both timestamps at 0 ms of the client clock (other/client-lifecycle-telemetry). */
        val GAME = TickTimer()

        fun millis() = MonotonicClock.millis

        fun target(loaded: Boolean, running: Boolean, millisPerTick: Float) = if (loaded && running) maxOf(BASE, millisPerTick) else BASE
    }
}
