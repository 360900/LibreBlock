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

import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL32.*
import org.lwjgl.system.MemoryUtil.NULL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch

class GlfwSharedContextTest {
    /** The driver can keep a thread longer than the client waits for it at the end */
    @Test
    @Timeout(20)
    fun `the window stays while a thread still links with a context that shares its objects`() = OffscreenGl.use {
        val handle = glfwGetCurrentContext()
        val window = GlfwWindow(UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext)
        val field = GlfwWindow::class.java.getDeclaredField("window").apply { isAccessible = true }
        field.setLong(window, handle)
        val shared = window.createSharedContext()!!
        val bound = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val linked = CompletableFuture<Int>()
        val thread = Thread {
            shared.bind()
            try {
                GL.createCapabilities()
                bound.countDown()
                resume.await()
                val program = glCreateProgram()
                val shaders = listOf(GL_VERTEX_SHADER to "void main() { gl_Position = vec4(0.0); }", GL_FRAGMENT_SHADER to "out vec4 color; void main() { color = vec4(1.0); }")
                for ((type, code) in shaders) {
                    val shader = glCreateShader(type)
                    glShaderSource(shader, "#version 330 core\n$code")
                    glCompileShader(shader)
                    glAttachShader(program, shader)
                }
                glLinkProgram(program)
                glFinish()
                linked.complete(if (glGetProgrami(program, GL_LINK_STATUS) == GL_TRUE) program else -1)
            } catch (error: Throwable) {
                linked.completeExceptionally(error)
            } finally {
                shared.unbind()
            }
        }
        thread.start()
        bound.await()
        // without a display GLFW failed to start for the client, which then has no window to destroy
        val failure = GlfwWindow::class.java.getDeclaredField("initFailure").apply { isAccessible = true }
        val failed = failure.get(null)
        failure.set(null, null)
        try {
            window.destroy()
        } finally {
            failure.set(null, failed)
        }
        val left = field.getLong(window)
        resume.countDown()
        val program = linked.get()
        thread.join()
        shared.destroy()
        assertEquals(handle, left)
        assertTrue(glIsProgram(program))
    }
}
