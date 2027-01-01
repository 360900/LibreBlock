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

import org.libreblock.gui.rendering.frame.WindowStartup
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.lwjgl.glfw.GLFW.*

class GlfwWindowFullscreenTest {
    @Test
    @Timeout(10)
    fun `changing fullscreen mode preserves windowed geometry with delayed resize events`() = GlfwPlatform().use { select ->
        select(GLFW_PLATFORM_NULL)
        val exclusive = GameOptionsManager.options.exclusiveFullscreen
        val previous = exclusive.value
        try {
            assertTrue(glfwInit())
            val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
            val window = GlfwWindow(context)
            val type = GlfwWindow::class.java

            glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
            val size = Vec2i(640, 360)
            val pos = Vec2i(73, 58)
            val handle = glfwCreateWindow(size.x, size.y, "LibreBlock", 0, 0)
            assertNotEquals(handle, 0L)
            type.getDeclaredField("window").apply { isAccessible = true }.setLong(window, handle)
            try {
                val resize = type.getDeclaredMethod("onResize", Long::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply { isAccessible = true }
                fun geometry(read: (Long, IntArray, IntArray) -> Unit): Vec2i {
                    val x = IntArray(1)
                    val y = IntArray(1)
                    read(handle, x, y)
                    return Vec2i(x[0], y[0])
                }
                fun deliverResize() {
                    val current = geometry(::glfwGetWindowSize)
                    resize.invoke(window, handle, current.x, current.y)
                }

                glfwSetWindowPos(handle, pos.x, pos.y)
                deliverResize()
                exclusive.set(true)
                window.fullscreen = true
                deliverResize()
                assertNotEquals(window.windowSize, size)

                val fullscreenSize = geometry(::glfwGetWindowSize)
                var delayed = 0
                glfwSetWindowSizeCallback(handle) { _, width, height ->
                    if (Vec2i(width, height) != size) return@glfwSetWindowSizeCallback
                    delayed++
                    glfwSetWindowSize(handle, fullscreenSize.x, fullscreenSize.y)
                }
                exclusive.set(false)
                window.refreshFullscreen()
                glfwSetWindowSizeCallback(handle, null)?.free()
                assertEquals(1, delayed)
                deliverResize()
                window.fullscreen = false

                assertEquals(size, geometry(::glfwGetWindowSize))
                assertEquals(pos, geometry(::glfwGetWindowPos))
            } finally {
                window.destroy()
            }
        } finally {
            exclusive.set(previous)
            glfwTerminate()
        }
    }

    @Test
    @Timeout(10)
    fun `a fullscreen window is hidden too`() = GlfwPlatform().use { select ->
        select(GLFW_PLATFORM_NULL)
        try {
            assertTrue(glfwInit())
            val window = GlfwWindow(UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext)
            val type = GlfwWindow::class.java
            glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
            val monitor = glfwGetPrimaryMonitor()
            val handle = glfwCreateWindow(640, 360, "LibreBlock", monitor, 0)
            assertNotEquals(handle, 0L)
            type.getDeclaredField("window").apply { isAccessible = true }.setLong(window, handle)
            window.visible = true
            assertEquals(monitor, glfwGetWindowMonitor(handle))
            assertEquals(GLFW_TRUE, glfwGetWindowAttrib(handle, GLFW_VISIBLE))
            window.visible = false
            assertEquals(GLFW_FALSE, glfwGetWindowAttrib(handle, GLFW_VISIBLE))
        } finally {
            glfwTerminate()
        }
    }

    /** A removed monitor makes GLFW end fullscreen itself, at a place and size of its own. */
    private fun removeMonitor(saved: Vec2i, expected: Vec2i, then: (GlfwWindow, Long, poll: () -> Unit) -> Unit = { _, _, _ -> }) = GlfwPlatform().use { select ->
        select(GLFW_PLATFORM_NULL)
        val options = GameOptionsManager.options
        val previous = options.exclusiveFullscreen.value to options.fullscreen.value
        try {
            assertTrue(glfwInit())
            val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
            val renderer = UnsafeUtil.UNSAFE.allocateInstance(RendererManager::class.java) as RendererManager
            RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(renderer, LinkedHashMap<Any, Any>())
            RenderContext::class.java.getDeclaredField("renderer").apply { isAccessible = true }.set(context, renderer)
            val window = GlfwWindow(context)
            val type = GlfwWindow::class.java
            glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
            val handle = glfwCreateWindow(640, 360, "LibreBlock", 0, 0)
            assertNotEquals(handle, 0L)
            type.getDeclaredField("window").apply { isAccessible = true }.setLong(window, handle)
            try {
                glfwSetWindowPos(handle, saved.x, saved.y)
                type.getDeclaredMethod("fireSizeEvents").apply { isAccessible = true }.invoke(window)
                window.fullscreen = true
                glfwSetWindowMonitor(handle, 0, -900, 700, 800, 600, GLFW_DONT_CARE)
                type.getDeclaredMethod("pollDisplayState").apply { isAccessible = true }.invoke(window)
                assertEquals(false, window.fullscreen)
                val x = IntArray(1)
                val y = IntArray(1)
                glfwGetWindowPos(handle, x, y)
                assertEquals(expected, Vec2i(x[0], y[0]))
                glfwGetWindowSize(handle, x, y)
                assertEquals(Vec2i(640, 360), Vec2i(x[0], y[0]))
                then(window, handle) {
                    type.getDeclaredMethod("fireSizeEvents").apply { isAccessible = true }.invoke(window)
                    type.getDeclaredMethod("pollDisplayState").apply { isAccessible = true }.invoke(window)
                }
            } finally {
                window.destroy()
            }
        } finally {
            options.exclusiveFullscreen.set(previous.first)
            options.fullscreen.set(previous.second)
            glfwTerminate()
        }
    }

    @Test
    @Timeout(10)
    fun `a monitor removed in fullscreen gives back the windowed geometry`() {
        removeMonitor(saved = Vec2i(73, 58), expected = Vec2i(73, 58))
    }

    @Test
    @Timeout(10)
    fun `a window saved on the removed monitor comes back in the middle of another`() {
        removeMonitor(saved = Vec2i(5000, 100), expected = Vec2i((1920 - 640) / 2, (1080 - 360) / 2))
    }

    @Test
    @Timeout(10)
    fun `a window of which only an edge is left comes back in the middle`() {
        removeMonitor(saved = Vec2i(1900, 100), expected = Vec2i((1920 - 640) / 2, (1080 - 360) / 2))
    }

    @Test
    @Timeout(10)
    fun `fullscreen that comes back with the monitor ends with one press`() = removeMonitor(saved = Vec2i(73, 58), expected = Vec2i(73, 58)) { window, handle, poll ->
        val option = GameOptionsManager.options.fullscreen
        poll()
        assertEquals(false, window.fullscreen)
        glfwSetWindowPos(handle, 0, 0)
        glfwSetWindowSize(handle, 1920, 1080) // the window manager: GLFW has no monitor for the window
        poll()
        assertEquals(true, window.fullscreen)
        assertEquals(true, option.value)
        glfwSetWindowSize(handle, 854, 516) // the monitor is gone again
        poll()
        assertEquals(false, window.fullscreen)
        glfwSetWindowSize(handle, 1920, 1080)
        poll()
        assertEquals(true, window.fullscreen)

        assertEquals(true, DefaultKeyBindings.applyFullscreen(window, DefaultKeyBindings.toggleFullscreen(window, null)))
        val x = IntArray(1)
        val y = IntArray(1)
        glfwGetWindowSize(handle, x, y)
        assertEquals(Vec2i(640, 360), Vec2i(x[0], y[0]))
        assertEquals(false, option.value)
    }

    @Test
    @Timeout(10)
    fun `a key pressed in the poll that brings fullscreen back sees it`() = removeMonitor(saved = Vec2i(73, 58), expected = Vec2i(73, 58)) { window, handle, _ ->
        glfwSetWindowSize(handle, 1920, 1080)
        val type = GlfwWindow::class.java
        type.getDeclaredMethod("fireSizeEvents").apply { isAccessible = true }.invoke(window) // the callbacks before that of the key
        type.getDeclaredMethod("onKeyInput", Long::class.java, Int::class.java, Int::class.java, Int::class.java, Int::class.java).apply { isAccessible = true }.invoke(window, handle, GLFW_KEY_F11, 0, GLFW_PRESS, 0)
        assertEquals(true, window.fullscreen)
    }

    @Test
    @Timeout(10)
    fun `a window as large as the monitor stays windowed without a monitor that was lost`() = removeMonitor(saved = Vec2i(73, 58), expected = Vec2i(73, 58)) { window, handle, poll ->
        window.fullscreen = true
        window.fullscreen = false
        glfwSetWindowSize(handle, 1920, 1080)
        poll()
        assertEquals(false, window.fullscreen)
    }

    @Test
    fun `a scaled or turned monitor is covered`() {
        val mode = WindowStartup.VideoMode(1280, 720, 8, 8, 8, 60)
        assertEquals(listOf(true, true, true, false, false), listOf(1280 to 720, 1279 to 721, 720 to 1280, 1280 to 684, 854 to 480).map { (width, height) -> WindowStartup.covers(width, height, mode) })
    }
}
