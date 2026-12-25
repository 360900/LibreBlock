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
import org.lwjgl.opengl.GL15.glBindBuffer
import org.lwjgl.opengl.GL15.glGetBufferParameteri
import org.lwjgl.opengl.GL15.glGetBufferSubData
import org.lwjgl.opengl.GL30.glGetTexLevelParameteri
import org.lwjgl.opengl.GL31.GL_COPY_READ_BUFFER
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER_DATA_STORE_BINDING
import org.lwjgl.system.MemoryUtil.memAllocInt
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OpenGlTexelArenaTest {

    private fun arena(action: OpenGlTexelArena.(OpenGlRenderSystem) -> Unit) = OffscreenGl.use {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        context::thread.forceSet(Thread.currentThread())
        Rendering.runInContext(context) {
            val system = OpenGlRenderSystem(context, log = false).also { context::system.forceSet(it) }
            OpenGlTexelArena(system).action(system)
            assertEquals(GL_NO_ERROR, glGetError())
        }
    }

    /** Uploads [ints] to a new range of [size] texels */
    private fun OpenGlTexelArena.put(system: OpenGlRenderSystem, size: Int, vararg ints: Int): OpenGlArenaTexelBuffer {
        val data = memAllocInt(size * TexelBuffer.INTS)
        for ((index, int) in ints.withIndex()) data.put(index, int)
        return OpenGlArenaTexelBuffer(system, this, data).apply { init() }
    }

    /** Binds the buffer that [buffer] is drawn from */
    private fun bind(system: OpenGlRenderSystem, buffer: OpenGlArenaTexelBuffer) {
        buffer.bind(system.textureUnits.texelBuffer)
        glBindBuffer(GL_COPY_READ_BUFFER, glGetTexLevelParameteri(GL_TEXTURE_BUFFER, 0, GL_TEXTURE_BUFFER_DATA_STORE_BINDING))
    }

    private fun parameter(name: Int) = glGetBufferParameteri(GL_COPY_READ_BUFFER, name)

    @Test
    fun `the buffer stays in the memory of the card when it grows`() = arena { system ->
        val first = put(system, 4, 1, 2, 3, 4)
        bind(system, first)
        assertEquals(GL_STATIC_DRAW, parameter(GL_BUFFER_USAGE)) // a dynamic one makes the upload after growing wait on NVIDIA

        val second = put(system, OpenGlTexelArena.INITIAL, 5, 6, 7, 8)
        bind(system, second)
        assertEquals(GL_STATIC_DRAW, parameter(GL_BUFFER_USAGE))
        repeat(10) { advance() }
        assertSame(first.texture, second.texture)
        for ((buffer, ints) in listOf(first to intArrayOf(1, 2, 3, 4), second to intArrayOf(5, 6, 7, 8))) {
            bind(system, buffer)
            assertEquals(GL_STATIC_DRAW, parameter(GL_BUFFER_USAGE))
            assertTrue(parameter(GL_BUFFER_SIZE) / TexelBuffer.BYTES > OpenGlTexelArena.INITIAL)
            assertContentEquals(ints, IntArray(4).also { glGetBufferSubData(GL_COPY_READ_BUFFER, buffer.start.toLong() * TexelBuffer.BYTES, it) })
        }
    }
}
