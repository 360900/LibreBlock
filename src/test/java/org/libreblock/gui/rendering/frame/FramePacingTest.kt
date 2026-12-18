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

package org.libreblock.gui.rendering.frame

import org.junit.jupiter.api.Test
import org.libreblock.config.options.OptionsSpec
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FramePacingTest {

    private fun limit(cap: Int, afk: Boolean = true, minimized: Boolean = false, idle: Long = 0L, level: Boolean = true, screen: Boolean = false) =
        OptionsSpec.framerateLimit(cap, afk, minimized, idle, level, screen)

    @Test
    fun `afk inactivity thresholds at 60000 60001 and 600001 ms`() {
        assertEquals(120, limit(120, idle = 70_000L - 10_000L))
        assertEquals(30, limit(120, idle = 70_001L - 10_000L))
        assertEquals(10, limit(120, idle = 610_001L - 10_000L))
    }

    @Test
    fun `short inactivity respects lower user limit`() {
        assertEquals(20, limit(20, idle = 90_000L))
    }

    @Test
    fun `out of level menu ignores lower user limit`() {
        assertEquals(60, limit(20, afk = false, level = false, screen = true))
    }

    @Test
    fun `minimized overrides unlimited`() {
        assertEquals(10, limit(OptionsSpec.UNLIMITED_FPS, minimized = true))
    }

    @Test
    fun `heavy throttling is reported for minimized and long inactivity only`() {
        assertTrue(OptionsSpec.heavyThrottled(afk = true, minimized = false, idle = 600_001))
        assertFalse(OptionsSpec.heavyThrottled(afk = true, minimized = false, idle = 600_000))
        assertTrue(OptionsSpec.heavyThrottled(afk = false, minimized = true, idle = 0))
        assertFalse(OptionsSpec.heavyThrottled(afk = false, minimized = false, idle = 700_000))
    }

    @Test
    fun `unlimited in level returns 260 and skips limiter`() {
        val limit = limit(OptionsSpec.UNLIMITED_FPS)
        assertEquals(OptionsSpec.UNLIMITED_FPS, limit)

        var now = 10_000_000L
        var parked = 0
        val limiter = FrameLimiter(clock = { now }, park = { parked++; now += it })
        limiter.lastFrame = 1_000_000L
        if (limit < OptionsSpec.UNLIMITED_FPS) limiter.limit(limit)
        assertEquals(1_000_000L, limiter.lastFrame)
        assertEquals(0, parked)

        now = 100_000_000L
        limiter.limit(60)
        assertEquals(0, parked)
        assertEquals(100_000_000L, limiter.lastFrame)
    }

    @Test
    fun `limiter overshoot ema ignores 25ms or more and caps at 2ms`() {
        val limiter = FrameLimiter()
        limiter.overshoot(1_000_000L)
        assertEquals(100_000L, limiter.averageOvershoot)

        limiter.overshoot(30_000_000L)
        assertEquals(100_000L, limiter.averageOvershoot)

        limiter.overshoot(25_000_000L)
        assertEquals(100_000L, limiter.averageOvershoot)

        limiter.overshoot(0L)
        assertEquals(100_000L, limiter.averageOvershoot)

        limiter.averageOvershoot = 1_950_000L
        limiter.overshoot(10_000_000L)
        assertEquals(2_000_000L, limiter.averageOvershoot)
    }

    @Test
    fun `limiter sleeps minus spin safety buffer and resets overshoot on limit change`() {
        var now = 0L
        val sleeps = mutableListOf<Long>()
        val limiter = FrameLimiter(
            clock = { now },
            park = { sleep ->
                sleeps += sleep
                now += sleep + 1_000_000L
            },
        )
        limiter.limit(60)
        assertEquals(listOf(1_000_000_000L / 60 - FrameLimiter.SPIN), sleeps)
        assertEquals(100_000L, limiter.averageOvershoot)

        now = 1_000_000_000L
        limiter.limit(120)
        assertEquals(0L, limiter.averageOvershoot)
        assertEquals(120, limiter.lastLimit)
    }
}
