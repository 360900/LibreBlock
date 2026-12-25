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

package org.libreblock.gui.rendering.system.window.glfw.wayland

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Timeout(10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD) // a wait without an end would hang the run
class FramePacerTest {
    private var now = 0L
    private var requests = 0

    /** Milliseconds until the screen takes a frame, null for a hidden window. */
    private var shownAfter: Long? = 16L
    private val pacer: FramePacer = FramePacer({ requests++ }, ::await) { now }

    private fun await(millis: Int): Boolean {
        val after = shownAfter
        if (after == null || after > millis) {
            now += millis
            return false
        }
        now += after
        pacer.shown()
        return true
    }

    private fun frames(count: Int): Long {
        val start = now
        repeat(count) { pacer.frame() }
        return now - start
    }

    @Test
    fun `each frame waits until the last one is on the screen`() {
        assertEquals(0L, frames(1))
        assertEquals(160L, frames(10))
        assertEquals(11, requests)
    }

    @Test
    fun `a hidden window slows the frames down but never stops them`() {
        frames(1)
        shownAfter = null
        assertEquals(10 * FramePacer.HIDDEN_FRAME, frames(10))
        assertEquals(1, requests) // the callback asked for is still to come
    }

    @Test
    fun `a window shown again is back at the rate of the screen`() {
        frames(1)
        shownAfter = null
        frames(5)
        shownAfter = 16L
        assertEquals(160L, frames(10))
    }

    @Test
    fun `events that are not the callback do not end the wait`() {
        var events = 0
        lateinit var pacer: FramePacer
        pacer = FramePacer({}, { now += 5; if (++events == 3) pacer.shown(); true }) { now }
        repeat(2) { pacer.frame() }
        assertEquals(15L, now)
    }

    @Test
    fun `a callback the compositor lost is asked for again`() {
        frames(1)
        shownAfter = null
        frames(5) // hidden, and shown again without the callback
        while (requests == 1) {
            frames(1)
            check(now < 10_000L) { "Never asked again" }
        }
        shownAfter = 16L
        assertEquals(160L, frames(10))
    }

    @Test
    fun `a window hidden for long asks ever less, until it is shown`() {
        frames(1)
        shownAfter = null
        while (now < 3_600_000L) frames(1)
        assertTrue(requests < 80, "$requests")
        val before = requests
        pacer.retry()
        frames(1)
        assertEquals(before + 1, requests)
    }

    @Test
    fun `a longer swap interval keeps its rate on a screen that waits for the frame`() {
        now = 1_000L
        lateinit var pacer: FramePacer
        var asked = false
        pacer = FramePacer({ asked = true }, { if (asked) { asked = false; pacer.shown() } else now += it; true }) { now }
        pacer.frame(2, 50)
        val start = now
        repeat(10) { pacer.frame(2, 50) }
        assertEquals(390L, now - start)
    }

    @Test
    fun `a longer swap interval skips refreshes`() {
        // a screen with 50 refreshes a second that gives the callback with each
        var asked: Long? = null
        val shown = ArrayList<Long>()
        lateinit var pacer: FramePacer
        fun next(time: Long) = (time / 20L + 1L) * 20L
        pacer = FramePacer({ asked = next(now) }, { millis ->
            val at = asked
            if (at == null || at > now + millis) {
                now += millis
                false
            } else {
                now = at
                asked = null
                pacer.shown()
                true
            }
        }) { now }
        for (interval in 1..4) {
            shown.clear()
            repeat(6) {
                pacer.frame(interval, 50)
                shown += next(now)
            }
            assertEquals(List(4) { interval * 20L }, shown.drop(1).zipWithNext { a, b -> b - a }, "$interval")
        }
        val start = now
        repeat(5) { pacer.frame(Int.MAX_VALUE, 50) }
        assertEquals(5 * FramePacer.HIDDEN_FRAME, now - start) // never stops the game
    }
}
