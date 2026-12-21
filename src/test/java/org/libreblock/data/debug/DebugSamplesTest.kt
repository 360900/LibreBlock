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

package org.libreblock.data.debug

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DebugSamplesTest {

    @Test
    fun `ping records the monotonic round trip of the echoed timestamp`() {
        val samples = DebugSamples()
        samples.pong(1000L, now = 1250L)
        assertEquals(listOf(250L), samples.ping.toList())
    }

    @Test
    fun `tick time averages the work of the last ticks without idle`() {
        val samples = DebugSamples()
        assertNull(samples.tickTime())
        samples.ticks += longArrayOf(900_000_000L, 0L, 0L, 0L)
        repeat(DebugSamples.TICK_TIME_WINDOW / 2) {
            samples.ticks += longArrayOf(50_000_000L, 1L, 1L, 48_000_000L)
            samples.ticks += longArrayOf(50_000_000L, 1L, 1L, 46_000_000L)
        }
        assertEquals(3.0f, samples.tickTime())
    }

    @Test
    fun `frame window reports median and worst, then starts over`() {
        val samples = DebugSamples()
        var now = 1_000_000_000L
        samples.frameEnd(now)
        for (ms in longArrayOf(10, 20, 30, 40, 500)) {
            now += ms * 1_000_000L
            samples.frameEnd(now)
        }
        assertEquals(Triple(30.05f, 500.0f, 5), samples.frameWindow.drain())
        assertEquals(Triple(0.0f, 0.0f, 0), samples.frameWindow.drain())
    }

    @Test
    fun `frame window clamps frames longer than its histogram`() {
        val window = DebugSamples.FrameWindow()
        window += 5_000_000_000L
        val (median, worst, count) = window.drain()
        assertEquals(999.95f, median, 0.001f)
        assertEquals(5000.0f, worst)
        assertEquals(1, count)
    }
}
