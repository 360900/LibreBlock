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

package org.libreblock.gui.rendering.system.opengl.buffer.texel

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.lwjgl.opengl.GL11.GL_NO_ERROR
import org.lwjgl.opengl.GL11.glGetError
import org.lwjgl.opengl.GL15.GL_BUFFER_SIZE
import org.lwjgl.opengl.GL15.GL_BUFFER_USAGE
import org.lwjgl.opengl.GL15.GL_STATIC_DRAW
import org.lwjgl.opengl.GL15.glGetBufferParameteri
import org.lwjgl.opengl.GL15.glGetBufferSubData
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER
import java.nio.IntBuffer
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenGlTexelArenaTest {

    private fun arena(action: OpenGlTexelArena.() -> Unit) = OffscreenGl.use {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        context::thread.forceSet(Thread.currentThread())
        Rendering.runInContext(context) {
            val arena = OpenGlTexelArena(OpenGlRenderSystem(context, log = false).also { context::system.forceSet(it) })
            arena.action()
            assertEquals(GL_NO_ERROR, glGetError())
        }
    }

    /** Uploads [ints] to a new range of [size] texels, which binds the buffer; its start */
    private fun OpenGlTexelArena.put(size: Int, vararg ints: Int) = allocate(size).also { upload(it, IntBuffer.wrap(ints)) }

    private fun parameter(name: Int) = glGetBufferParameteri(GL_TEXTURE_BUFFER, name)

    @Test
    fun `the buffer stays in the memory of the card when it grows`() = arena {
        val first = put(4, 1, 2, 3, 4)
        assertEquals(GL_STATIC_DRAW, parameter(GL_BUFFER_USAGE)) // a dynamic one makes the upload after growing wait on NVIDIA

        val second = put(OpenGlTexelArena.INITIAL, 5, 6, 7, 8)
        assertEquals(GL_STATIC_DRAW, parameter(GL_BUFFER_USAGE))
        assertTrue(parameter(GL_BUFFER_SIZE) / TexelBuffer.BYTES > OpenGlTexelArena.INITIAL)
        for ((start, ints) in listOf(first to intArrayOf(1, 2, 3, 4), second to intArrayOf(5, 6, 7, 8))) {
            assertContentEquals(ints, IntArray(4).also { glGetBufferSubData(GL_TEXTURE_BUFFER, start.toLong() * TexelBuffer.BYTES, it) })
        }
    }
}
