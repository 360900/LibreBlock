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

package org.libreblock.gui.rendering.frame

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwapPacerTest {
    /** A display that takes a frame every [refresh] ns, and a driver that spins until it did. */
    private class Display(var refresh: Long, private val overshoot: Long = 50_000L) {
        var now = 1_000_000_000L
        var spun = 0L
        var frames = 0
        var submits = 0
        private var taken = now
        val pacer = SwapPacer({ now }, { now += it + overshoot }) { submits++; now += CALL; spin() }

        private fun spin() {
            if (now >= taken) return
            spun += taken - now
            now = taken
        }

        /** Work that can overlap the wait, then work after it. */
        fun frame(before: Long, after: Long) {
            now += before
            spin() // the first draw
            now += after
            taken = (now / refresh + 1) * refresh
            frames++
            pacer.swapped()
        }

        fun run(frames: Int, before: Long = 1_000_000L, after: Long = 1_000_000L) = repeat(frames) { frame(before, after) }
    }

    @Test
    fun `most of the wait is slept through and no refresh is missed`() {
        val display = Display(REFRESH)
        display.run(50)
        display.spun = 0L
        val start = display.now
        display.run(600)
        assertEquals(600L, (display.now - start) / REFRESH)
        assertTrue(display.spun / 600 < 1_100_000L, "${display.spun / 600} ns")
    }

    @Test
    fun `input is read after the wait`() {
        val display = Display(REFRESH)
        display.run(50)
        assertTrue(display.now % REFRESH < 200_000L)
    }

    @Test
    fun `a faster display is followed at once`() {
        val display = Display(REFRESH)
        display.run(50)
        display.refresh = REFRESH / 2
        display.run(10)
        val start = display.now
        display.run(600)
        assertEquals(600L, (display.now - start) / display.refresh)
    }

    @Test
    fun `heavy frames keep their overlap with the wait`() {
        val display = Display(REFRESH)
        display.run(50)
        val start = display.now
        display.run(600, before = 9_000_000L, after = 9_000_000L)
        val before = display.submits
        display.run(100, before = 9_000_000L, after = 9_000_000L)
        assertEquals(before, display.submits)
        assertTrue(display.now > start)
    }

    @Test
    fun `a slower display is followed after a pause`() {
        val display = Display(REFRESH / 2)
        display.run(100)
        display.refresh = REFRESH
        display.run(300)
        display.spun = 0L
        display.run(100)
        assertTrue(display.spun / 100 < 1_100_000L, "${display.spun / 100} ns")
    }

    @Test
    fun `frames of a bit more than half the interval still sleep`() {
        val display = Display(REFRESH / 12 * 5) // 144 Hz
        display.run(200, before = 1_900_000L, after = 1_900_000L)
        display.spun = 0L
        val start = display.now
        display.run(600, before = 1_900_000L, after = 1_900_000L)
        assertEquals(600L, (display.now - start) / display.refresh)
        assertTrue(display.spun / 600 < 1_100_000L, "${display.spun / 600} ns")
    }

    @Test
    fun `a single slow frame does not end the sleep`() {
        val display = Display(REFRESH)
        repeat(20) {
            display.run(20)
            display.frame(9_000_000L, 1_000_000L)
            display.run(1)
            display.frame(20_000_000L, 1_000_000L)
        }
        display.run(10)
        display.spun = 0L
        display.run(100)
        assertTrue(display.spun / 100 < 1_100_000L, "${display.spun / 100} ns")
    }

    @Test
    fun `missed refreshes turn it off, for longer each time`() {
        val display = Display(REFRESH)
        display.run(50)
        val start = display.now
        display.run(10_000, before = 12_000_000L, after = 4_000_000L)
        val overlapped = 10_000L * REFRESH
        assertTrue(display.now - start < overlapped + 100 * REFRESH, "${(display.now - start - overlapped) / REFRESH} lost")
    }

    @Test
    fun `without a wait nothing is slept`() {
        var now = 1L
        var parked = 0
        val pacer = SwapPacer({ now }, { parked++ }) { now += CALL }
        repeat(100) {
            now += REFRESH
            pacer.swapped()
        }
        assertEquals(0, parked)
    }

    @Test
    fun `an interrupted thread does not hang`() {
        val display = Display(REFRESH)
        display.run(50)
        Thread.currentThread().interrupt()
        try {
            display.run(5)
        } finally {
            assertTrue(Thread.interrupted())
        }
    }

    private companion object {
        const val REFRESH = 16_666_667L
        const val CALL = 5_000L
    }
}
