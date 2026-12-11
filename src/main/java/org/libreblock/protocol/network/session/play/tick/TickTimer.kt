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
    private var last = -1L
    var delta = 0.0f
        private set
    var pausedResidual = 0.0f
        private set
    var paused = false
        set(value) {
            if (value && !field) pausedResidual = residual else if (!value && field) residual = pausedResidual
            field = value
        }
    private var lastReal = 0L
    private var realDelta = 0.0f

    /** Real-time ticks since the previous frame, 0.5 after a spike above 350 ms (other/client-lifecycle-telemetry, rule 20). */
    val realtimeDelta get() = if (realDelta > MAX_REALTIME_DELTA) 0.5f else realDelta

    /** Advances by the milliseconds since the last call and returns the whole ticks to run. */
    fun advance(now: Long, target: Float): Int {
        this.target = target
        if (last < 0L) last = now
        delta = (now - last).toFloat() / target
        residual += delta
        last = now
        val ticks = residual.toInt()
        residual -= ticks
        return ticks
    }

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

    fun restart() {
        last = -1L
        residual = 0.0f
    }

    /** The residual as it would be at [now], below 1 as the next advance runs the due tick. */
    fun unfrozen(now: Long = millis()) = if (last < 0L) residual else minOf(residual + (now - last).toFloat() / target, 1.0f)

    fun world(now: Long = millis()) = if (frozen) 1.0f else unfrozen(now)

    fun entity(frozen: Boolean, now: Long = millis()) = if (frozen) world(now) else unfrozen(now)

    fun camera(frozen: Boolean, now: Long = millis()) = if (frozen) 1.0f else unfrozen(now)

    companion object {
        const val BASE = 50.0f
        const val MAX_TICKS = 10
        const val MAX_REALTIME_DELTA = 7.0f

        fun millis() = System.nanoTime() / 1000000L

        fun target(loaded: Boolean, running: Boolean, millisPerTick: Float) = if (loaded && running) maxOf(BASE, millisPerTick) else BASE
    }
}
