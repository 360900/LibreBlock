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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.libreblock.gui.rendering.system.window.WindowCreationException
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_CREATION_API
import org.lwjgl.glfw.GLFW.GLFW_EGL_CONTEXT_API
import org.lwjgl.glfw.GLFW.glfwGetCurrentContext
import org.lwjgl.glfw.GLFW.glfwGetWindowAttrib
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.system.MemoryUtil.NULL
import java.util.concurrent.CountDownLatch

class GlfwBindingTest {
    /** Another thread has the context, so the driver refuses it here. */
    @Test
    @Timeout(20)
    fun `a graphics context that can not be used is no window, and the driver says why`() = OffscreenGl.use {
        val window = glfwGetCurrentContext()
        assumeTrue(glfwGetWindowAttrib(window, GLFW_CONTEXT_CREATION_API) == GLFW_EGL_CONTEXT_API, "X11 would end the process")
        glfwMakeContextCurrent(NULL)
        val bound = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val thread = Thread {
            glfwMakeContextCurrent(window)
            bound.countDown()
            resume.await()
            glfwMakeContextCurrent(NULL)
        }
        thread.start()
        bound.await()
        try {
            val error = assertThrows(WindowCreationException::class.java) { GlfwWindow.bind(window) }
            assertTrue(error.message.startsWith("Can not open a window: "), error.message)
            assertTrue("EGL" in error.reason!!, error.reason)
            assertEquals("${error.reason}\n${error.message}", ClientCrashes.warnWindowFailure(IllegalStateException(error)))
        } finally {
            resume.countDown()
            thread.join()
        }
        GlfwWindow.bind(window)
        assertEquals(window, glfwGetCurrentContext())
    }
}
