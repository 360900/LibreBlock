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

package org.libreblock.gui.rendering.system.window.glfw

import org.libreblock.gui.rendering.system.window.WindowCreationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_PLATFORM_WAYLAND
import org.lwjgl.glfw.GLFW.GLFW_PLATFORM_X11

class GlfwPlatformTest {

    @Test
    fun `wayland is used when it is the only display`() {
        assertEquals(GLFW_PLATFORM_WAYLAND, GlfwUtil.linuxPlatform(mapOf("WAYLAND_DISPLAY" to "wayland-0")))
        assertEquals(GLFW_PLATFORM_WAYLAND, GlfwUtil.linuxPlatform(mapOf("DISPLAY" to "", "WAYLAND_DISPLAY" to "wayland-0")))
    }

    @Test
    fun `an x server comes first`() {
        assertEquals(GLFW_PLATFORM_X11, GlfwUtil.linuxPlatform(mapOf("DISPLAY" to ":0", "WAYLAND_DISPLAY" to "wayland-0")))
        assertEquals(GLFW_PLATFORM_X11, GlfwUtil.linuxPlatform(emptyMap()))
    }

    @Test
    fun `the monitor on wayland is the one the window was shown on`() {
        val outputs = mapOf(1L to 11L, 2L to 22L)
        fun monitor(vararg shown: Long) = GlfwUtil.waylandMonitor(shown.toSet(), listOf(1L, 2L), 1L, outputs::getValue)
        assertEquals(2L, monitor(22L))
        assertEquals(1L, monitor(11L))
        assertEquals(2L, monitor(22L, 99L)) // another library's object for the same output
        assertEquals(1L, monitor())
        assertEquals(1L, monitor(33L)) // removed
    }

    @Test
    fun `a missing display ends with one line instead of a crash report`() {
        val error = GlfwWindow.unavailable(IllegalStateException("X11: The DISPLAY environment variable is missing"))
        assertEquals("Can not open a window: X11: The DISPLAY environment variable is missing", WindowCreationException.find(IllegalStateException("Window initialization failed", error))?.message)
    }

    /** Follows GLFW on Wayland: showing is ignored with a monitor, and a monitor does not show the window. */
    private class WaylandLike(var monitor: Long) {
        var visible = false

        fun show() {
            val own = monitor
            GlfwUtil.showWindow({ visible }, { if (monitor == 0L) visible = true }, own, { monitor = 0L }, { monitor = own })
        }
    }

    @Test
    fun `a fullscreen window is shown on wayland and stays fullscreen`() {
        val window = WaylandLike(monitor = 7L)
        window.show()
        assertEquals(true, window.visible)
        assertEquals(7L, window.monitor)
    }

    @Test
    fun `a window that is visible already keeps its monitor all the time`() {
        GlfwUtil.showWindow({ true }, {}, 7L, { error("detached") }, { error("attached") })
        GlfwUtil.showWindow({ false }, {}, 0L, { error("detached") }, { error("attached") })
    }
}
