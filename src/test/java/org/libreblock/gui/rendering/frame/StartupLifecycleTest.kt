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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.libreblock.config.options.FullscreenResolutionOption
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.util.MonotonicClock
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StartupLifecycleTest {
    @Test
    fun `only the current video settings screen or a monitor switch polls the mode list`() {
        val interval = WindowStartup.MODE_POLL_NANOS
        assertEquals(false, WindowStartup.pollVideoModes(false, interval * 20, null))
        assertEquals(false, WindowStartup.pollVideoModes(false, interval * 20) { false })
        assertEquals(true, WindowStartup.pollVideoModes(true, 0, null))
        assertEquals(false, WindowStartup.pollVideoModes(false, interval - 1) { error("the menu need not be checked yet") })
        assertEquals(true, WindowStartup.pollVideoModes(false, interval) { true })
    }


    private fun resolution(raw: String) = FullscreenResolutionOption("fullscreenResolution").apply { read(raw) }.mode()

    @Test
    fun `default window geometry and minimum size`() {
        assertEquals(Vec2i(854, 480), Window.DEFAULT_WINDOW_SIZE)
        assertEquals(Vec2i(320, 240), Window.DEFAULT_MINIMUM_WINDOW_SIZE)
        assertEquals(Vec2i(320, 240), WindowStartup.clampSize(100, 50))
        assertEquals(Vec2i(1280, 240), WindowStartup.clampSize(1280, 100))
    }

    @Test
    fun `exclusive fullscreen picks the listed resolution or the desktop mode`() {
        val desktop = WindowStartup.VideoMode(1920, 1080, 8, 8, 8, 60)
        val low = WindowStartup.VideoMode(1280, 720, 8, 8, 8, 60)
        val lowBits = WindowStartup.VideoMode(1024, 768, 5, 6, 5, 60)
        val modes = listOf(desktop, low, lowBits)

        assertEquals(low, WindowStartup.chooseVideoMode(modes, resolution("""{"width":1280,"height":720,"red_bits":8,"green_bits":8,"blue_bits":8,"refresh_rate":60.0}"""), desktop))
        assertEquals(desktop, WindowStartup.chooseVideoMode(modes, null, desktop))
        assertEquals(desktop, WindowStartup.chooseVideoMode(modes, resolution("""{"width":1024,"height":768,"red_bits":5,"green_bits":6,"blue_bits":5,"refresh_rate":60.0}"""), desktop))
        assertEquals(desktop, WindowStartup.chooseVideoMode(modes, resolution("""{"width":800,"height":600,"red_bits":8,"green_bits":8,"blue_bits":8,"refresh_rate":60.0}"""), desktop))
        assertNull(resolution("not json"))
    }

    @Test
    fun `modes with less than 8 bits are not offered`() {
        val desktop = WindowStartup.VideoMode(1920, 1080, 8, 8, 8, 60)
        assertEquals(listOf(desktop), WindowStartup.usable(listOf(desktop, WindowStartup.VideoMode(1024, 768, 5, 6, 5, 60))))
    }

    @Test
    fun `a stored fractional refresh rate selects the mode the window library reports in whole hertz`() {
        val desktop = WindowStartup.VideoMode(1920, 1080, 8, 8, 8, 60)
        val fast = WindowStartup.VideoMode(1280, 720, 8, 8, 8, 144)
        val slow = WindowStartup.VideoMode(1280, 720, 8, 8, 8, 60)
        fun choose(rate: String) = WindowStartup.chooseVideoMode(listOf(desktop, fast, slow), resolution("""{"width":1280,"height":720,"red_bits":8,"green_bits":8,"blue_bits":8,"refresh_rate":$rate}"""), desktop)
        assertEquals(slow, choose("59.96"))
        assertEquals(fast, choose("143.856"))
        assertEquals(desktop, choose("75.0"))
    }

    @Test
    fun `windows borderless padding and monitor fullscreen reconciliation`() {
        assertEquals(1921, WindowStartup.borderlessWidth(1920, windows = true, dxgi = false))
        assertEquals(1920, WindowStartup.borderlessWidth(1920, windows = false, dxgi = false))
        assertEquals(1920, WindowStartup.reportedFramebufferWidth(1921, windowsBorderless = true))
        assertEquals(1921, WindowStartup.reportedFramebufferWidth(1921, windowsBorderless = true, dxgi = true))
        assertEquals(WindowStartup.FullscreenOptions(true, true), WindowStartup.reconcileFullscreen(false, false, true, true))
        assertEquals(WindowStartup.FullscreenOptions(false, true), WindowStartup.reconcileFullscreen(true, true, false, false))
        assertNull(WindowStartup.reconcileFullscreen(true, true, true, false))
    }

    @Test
    fun `windows borderless falls back to the backend when monitor bounds are unavailable`() {
        val requests = mutableListOf<String>()
        assertTrue(WindowStartup.enterBorderless(
            windows = true,
            useMonitorBounds = { requests += "bounds"; false },
            useDesktop = { requests += "desktop"; true },
        ))
        assertEquals(listOf("bounds", "desktop"), requests)
        assertTrue(WindowStartup.enterBorderless(false, { error("queried bounds") }, { true }))
        assertTrue(WindowStartup.enterBorderless(true, { true }, { error("requested desktop") }))
    }

    @Test
    fun `monotonic clock freezes and truncates milliseconds`() {
        MonotonicClock.unfreeze()
        MonotonicClock.freeze()
        try {
            val nanos = MonotonicClock.nanos
            val millis = MonotonicClock.millis
            assertEquals(nanos / 1_000_000L, millis)
            Thread.sleep(2)
            assertEquals(nanos, MonotonicClock.nanos)
            assertEquals(millis, MonotonicClock.millis)
        } finally {
            MonotonicClock.unfreeze()
        }
    }

    @Test
    fun `fps counter updates each second and zeros on multi second stall`() {
        val counter = FpsCounter()

        counter.onFrameEnd(10_000_000L, 500L)
        assertEquals(10_000_000L, counter.lastFrameDurationNanos)
        counter.onFrameEnd(25_000_000L, 999L)
        assertEquals(15_000_000L, counter.lastFrameDurationNanos)
        assertEquals(0, counter.fps)

        counter.onFrameEnd(40_000_000L, 1000L)
        assertEquals(3, counter.fps)
        assertEquals(1000L, counter.lastWindowMs)

        counter.onFrameEnd(50_000_000L, 3500L)
        assertEquals(0, counter.fps)
        assertEquals(3000L, counter.lastWindowMs)
    }
}
