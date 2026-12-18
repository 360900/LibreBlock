/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import org.junit.jupiter.api.Test
import org.libreblock.data.world.time.TickRateManager
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.ticking
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

class ClientTickTimerTest {

    private fun timer(last: Long, residual: Float) = TickTimer().apply {
        advance(0L, 1.0f)
        advance(1L, 1.0f / residual)
        advance(last, Float.POSITIVE_INFINITY)
    }

    private fun level(rate: Float, frozen: Boolean = false) = TickRateManager().apply { state(rate, frozen) }

    private fun target(level: TickRateManager) = TickTimer.target(true, level.runningNormally, level.millisPerTick)

    @Test
    fun `game time ticks follow the tick rate target`() {
        val timer = TickTimer()
        timer.advance(0L, 100.0f)
        assertEquals(0.5f, timer.ticks(50L))
        timer.advance(10L, TickTimer.BASE)
        assertEquals(1.0f, timer.ticks(50L))
    }

    @Test
    fun `base rate without level`() {
        val timer = timer(1000L, 0.25f)
        val ticks = timer.advance(1135L, TickTimer.target(false, true, 100.0f))
        assertEquals(2.7f, timer.delta, 1.0e-6f)
        assertEquals(2, ticks)
        assertEquals(0.95f, timer.residual, 1.0e-5f)
        assertEquals(2, minOf(TickTimer.MAX_TICKS, ticks))
    }

    @Test
    fun `stall drops excess ticks`() {
        val timer = timer(1000L, 0.4f)
        val ticks = timer.advance(1765L, TickTimer.BASE)
        assertEquals(15.3f, timer.delta, 1.0e-5f)
        assertEquals(15, ticks)
        assertEquals(0.7f, timer.residual, 1.0e-4f)
        assertEquals(10, minOf(TickTimer.MAX_TICKS, ticks))
    }

    @Test
    fun `slower server rate`() {
        val level = level(10.0f).apply { tick() }
        val timer = TickTimer().apply { advance(0L, target(level)) }
        assertEquals(100.0f, target(level))
        assertEquals(2, timer.advance(250L, target(level)))
        assertEquals(2.5f, timer.delta)
        assertEquals(0.5f, timer.residual)
    }

    @Test
    fun `rate below one is clamped`() {
        val level = level(0.25f).apply { tick() }
        assertEquals(1.0f, level.rate)
        assertEquals(1_000_000_000L, level.nanosPerTick)
        assertEquals(1000.0f, target(level))
    }

    @Test
    fun `faster server rate does not speed up the client`() {
        val level = level(40.0f).apply { tick() }
        val timer = TickTimer().apply { advance(0L, target(level)) }
        assertEquals(25.0f, level.millisPerTick)
        assertEquals(50.0f, target(level))
        assertEquals(2, timer.advance(100L, target(level)))
        assertEquals(2.0f, level.relativeSpeed)
        assertEquals(1.0f, level(10.0f).relativeSpeed)
    }

    @Test
    fun `frozen level with steps`() {
        val level = level(10.0f, frozen = true).apply { step(2) }

        level.tick()
        assertTrue(level.runningNormally)
        assertEquals(1, level.steps)
        level.tick()
        assertTrue(level.runningNormally)
        assertEquals(0, level.steps)
        level.tick()
        assertFalse(level.runningNormally)
        assertEquals(50.0f, target(level))

        val timer = timer(0L, 0.3f).apply { frozen = !level.runningNormally }
        assertEquals(1.0f, timer.partial(false))
        assertEquals(0.3f, timer.partial(true), 1.0e-6f)
    }

    @Test
    fun `pause keeps the paused residual`() {
        val timer = timer(0L, 0.35f)
        timer.paused = true
        timer.advance(75L, TickTimer.BASE)
        assertEquals(0.85f, timer.residual, 1.0e-6f)
        assertEquals(0.35f, timer.partial(false), 1.0e-6f)
        timer.paused = false
        assertEquals(0.35f, timer.residual, 1.0e-6f)
        assertEquals(0.35f, timer.partial(false), 1.0e-6f)
    }

    @Test
    fun `paused frames select the paused residual`() {
        val timer = timer(0L, 0.35f)
        timer.paused = true
        timer.advance(75L, TickTimer.BASE)
        assertEquals(0.35f, timer.unfrozen(90L), 1.0e-6f)
        assertEquals(0.35f, timer.world(90L), 1.0e-6f)
        assertEquals(0.35f, timer.entity(true, 90L), 1.0e-6f)
        assertEquals(0.35f, timer.since(30.milliseconds), 1.0e-6f)
        timer.frozen = true
        assertEquals(1.0f, timer.world(90L))
        assertEquals(1.0f, timer.since(30.milliseconds, true))
        assertEquals(0.35f, timer.since(30.milliseconds), 1.0e-6f)
        assertEquals(1.0f, timer.camera(true, 90L))
        timer.frozen = false
        timer.paused = false
        assertEquals(0.6f, timer.since(30.milliseconds), 1.0e-6f)
    }

    @Test
    fun `frames during the ticks of an advance see the end of the previous tick`() {
        val timer = timer(0L, 0.5f)
        assertEquals(2, timer.advance(80L, TickTimer.BASE))
        assertEquals(1.0f, timer.entity(false, 85L))
        timer.ticked()
        assertEquals(0.1f, timer.entity(false, 80L), 1.0e-6f)
        assertEquals(0, timer.advance(85L, TickTimer.BASE))
        assertEquals(0.2f, timer.entity(false, 85L), 1.0e-6f)
        assertEquals(1, timer.advance(130L, TickTimer.BASE))
        assertEquals(1.0f, timer.entity(false, 130L))
        assertEquals(0, timer.advance(135L, TickTimer.BASE))
        assertEquals(0.2f, timer.entity(false, 135L), 1.0e-6f)
    }

    @Test
    fun `frozen entities follow the lagged world partial tick`() {
        val timer = timer(0L, 0.25f).apply { advance(0L, TickTimer.BASE) }
        val stale = 80.milliseconds

        assertEquals(0.25f, timer.world(0L), 1.0e-6f)
        assertEquals(0.25f, timer.since(stale, true, 0L), 1.0e-6f)
        assertEquals(1.0f, timer.camera(true, 0L))
        assertEquals(0.2f, timer.since(10.milliseconds, false, 0L), 1.0e-6f)

        timer.frozen = true
        timer.advance(3L, 20.0f)
        assertEquals(0.4f, timer.residual, 1.0e-6f)
        assertEquals(1.0f, timer.world(3L))
        assertEquals(1.0f, timer.since(stale, true, 3L))
        assertEquals(1.0f, timer.camera(true, 3L))
        assertEquals(0.5f, timer.since(10.milliseconds, false, 3L), 1.0e-6f)

        timer.frozen = false
        assertEquals(0.4f, timer.since(stale, true, 3L), 1.0e-6f)
    }

    @Test
    fun `realtime delta ignores the server rate`() {
        val timer = TickTimer().apply { advanceReal(5000L) }
        timer.advance(0L, target(level(10.0f).apply { tick() }))
        timer.advanceReal(5350L)
        assertEquals(7.0f, timer.realtimeDelta)
    }

    @Test
    fun `realtime delta spike`() {
        val timer = TickTimer().apply { advanceReal(5000L) }
        timer.advanceReal(5351L)
        assertEquals(0.5f, timer.realtimeDelta)
    }

    @Test
    fun `first game time advance counts from zero`() {
        val timer = TickTimer()
        assertEquals(25, timer.advance(1260L, TickTimer.BASE))
        assertEquals(25.2f, timer.delta, 1.0e-5f)
        assertEquals(0.2f, timer.residual, 1.0e-4f)
        assertEquals(10, minOf(TickTimer.MAX_TICKS, 25))
    }

    @Test
    fun `first realtime frame starts at zero`() {
        val timer = TickTimer()
        timer.advanceReal(351L)
        assertEquals(0.5f, timer.realtimeDelta)
    }

    private fun guiTicks(target: Float, frames: Int, frame: Double): Int {
        val start = TimeSource.Monotonic.markNow()
        val ticks = FrameTicks().apply { due(start, target) }
        return (1..frames).sumOf { ticks.due(start + (it * frame).milliseconds, target) }
    }

    @Test
    fun `gui ticks follow the client tick rate at any frame rate`() {
        assertEquals(20, guiTicks(TickTimer.BASE, 60, 1000.0 / 60.0))
        assertEquals(20, guiTicks(TickTimer.BASE, 144, 1000.0 / 144.0))
        assertEquals(20, guiTicks(TickTimer.BASE, 10, 100.0))
        assertEquals(10, guiTicks(target(level(10.0f).apply { tick() }), 60, 1000.0 / 60.0))
        assertEquals(20, guiTicks(target(level(30.0f).apply { tick() }), 60, 1000.0 / 60.0))
    }

    @Test
    fun `gui ticks after a stall`() {
        val start = TimeSource.Monotonic.markNow()
        val ticks = FrameTicks()
        assertEquals(1, ticks.due(start, TickTimer.BASE))
        assertEquals(0, ticks.due(start + 49.milliseconds, TickTimer.BASE))
        assertEquals(10, ticks.due(start + 1000.milliseconds, TickTimer.BASE))
        assertEquals(0, ticks.due(start + 1040.milliseconds, TickTimer.BASE))
        assertEquals(1, ticks.due(start + 1050.milliseconds, TickTimer.BASE))
    }

    @Test
    fun `the client ticks while the local player is dead`() {
        assertTrue(PlaySessionStates.PLAYING.ticking)
        assertTrue(PlaySessionStates.DEAD.ticking)
        assertFalse(PlaySessionStates.SPAWNING.ticking)
        assertFalse(PlaySessionStates.DISCONNECTED.ticking)
    }
}
