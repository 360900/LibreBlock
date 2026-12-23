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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.gui.rendering.RenderContext
import org.lwjgl.glfw.GLFW.*

class GlfwWindowFullscreenTest {
    @Test
    @Timeout(10)
    fun `changing fullscreen mode preserves windowed geometry with delayed resize events`() {
        glfwInitHint(GLFW_PLATFORM, GLFW_PLATFORM_NULL)
        val exclusive = GameOptionsManager.options.exclusiveFullscreen
        val previous = exclusive.value
        try {
            assertTrue(glfwInit())
            val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
            val window = GlfwWindow(context)
            val type = GlfwWindow::class.java
            (type.getDeclaredField("initLatch").apply { isAccessible = true }.get(null) as SimpleLatch).await()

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
            glfwInitHint(GLFW_PLATFORM, GLFW_ANY_PLATFORM)
        }
    }
}
