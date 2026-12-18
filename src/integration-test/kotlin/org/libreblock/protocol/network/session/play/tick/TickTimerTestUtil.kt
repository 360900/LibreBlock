/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
import org.testng.Assert.assertEquals

object TickTimerTestUtil {

    /** Runs [block] with the client clock stopped and the timer unpaused, unfrozen and at [residual] for the stopped millisecond. */
    fun TickTimer.withResidual(residual: Float, block: () -> Unit) {
        val paused = paused
        val frozen = frozen
        MonotonicClock.freeze()
        try {
            this.paused = false
            this.frozen = false
            val millis = TickTimer.millis()
            advance(millis - 2L, TickTimer.BASE)
            advance(millis - 1L, 1.0f / ZERO_DELTA)
            advance(millis, 1.0f / residual)
            advance(millis, TickTimer.BASE)
            assertEquals(this.residual, residual, 1.0E-5f)
            block()
        } finally {
            MonotonicClock.unfreeze()
            this.frozen = frozen
            this.paused = paused
        }
    }

    /** A delta whose sum with any residual below 1 rounds to itself, a whole number of ticks. */
    private const val ZERO_DELTA = 33554432.0f
}
