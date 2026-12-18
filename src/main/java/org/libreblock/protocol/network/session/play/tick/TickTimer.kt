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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** The client tick timer: target interval, residual ticks and partial tick selection (world/time-weather-sync, rules 19 to 21). */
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
    private var last = 0L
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
    @Volatile
    private var ticking = false
    private var lastReal = 0L
    private var realDelta = 0.0f

    /** Real-time ticks since the previous frame, 0.5 after a spike above 350 ms (other/client-lifecycle-telemetry, rule 20). */
    val realtimeDelta get() = if (realDelta > MAX_REALTIME_DELTA) 0.5f else realDelta

    /** Advances by the milliseconds since the last call, the first from 0 ms, and returns the whole ticks to run; until [ticked] or an advance without ticks, frames see a partial tick of 1. */
    @Synchronized
    fun advance(now: Long, target: Float): Int {
        this.target = target
        delta = (now - last).toFloat() / target
        val residual = this.residual + delta
        val ticks = residual.toInt()
        ticking = ticks > 0
        this.residual = residual - ticks
        last = now
        return ticks
    }

    fun ticked() {
        ticking = false
    }

    /** Game-time ticks in [millis] at the current target interval. */
    fun ticks(millis: Long) = millis.toFloat() / target

    fun advanceReal(now: Long) {
        realDelta = (now - lastReal).toFloat() / BASE
        lastReal = now
    }

    /** The partial tick of the last advance, kept while paused (other/client-lifecycle-telemetry, rule 19). */
    fun partial(ignoreFrozen: Boolean) = when {
        !ignoreFrozen && frozen -> 1.0f
        paused -> pausedResidual
        else -> residual
    }

    /** The residual as it would be at [now], below 1 as the next advance runs the due tick, or the paused residual. */
    fun unfrozen(now: Long = millis()) = if (paused) pausedResidual else if (ticking) 1.0f else minOf(residual + (now - last).toFloat() / target, 1.0f)

    fun world(now: Long = millis()) = if (frozen) 1.0f else unfrozen(now)

    fun entity(frozen: Boolean, now: Long = millis()) = if (frozen) world(now) else unfrozen(now)

    fun camera(frozen: Boolean, now: Long = millis()) = if (frozen) 1.0f else unfrozen(now)

    /** The partial tick [elapsed] after the last tick of a ticked object; frozen objects and paused frames take the entity partial tick at [now]. */
    fun since(elapsed: Duration, frozen: Boolean = false, now: Long = millis()) = if (frozen || paused) entity(frozen, now) else (elapsed / interval).toFloat().coerceIn(0.0f, 1.0f)

    companion object {
        const val BASE = 50.0f
        const val MAX_TICKS = 10
        const val MAX_REALTIME_DELTA = 7.0f

        /** The client's game time accumulator: one per client, with both timestamps at 0 ms of the client clock (other/client-lifecycle-telemetry, rules 3 and 13). */
        val GAME = TickTimer()

        fun millis() = MonotonicClock.millis

        fun target(loaded: Boolean, running: Boolean, millisPerTick: Float) = if (loaded && running) maxOf(BASE, millisPerTick) else BASE
    }
}
