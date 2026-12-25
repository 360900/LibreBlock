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

import org.libreblock.gui.rendering.system.base.buffer.texel.TexelAllocator
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.lwjgl.opengl.GL30.*
import org.lwjgl.opengl.GL31.GL_COPY_READ_BUFFER
import org.lwjgl.opengl.GL31.GL_COPY_WRITE_BUFFER
import org.lwjgl.opengl.GL31.GL_MAX_TEXTURE_BUFFER_SIZE
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER
import org.lwjgl.opengl.GL31.glCopyBufferSubData
import org.lwjgl.opengl.GL31.glTexBuffer
import java.nio.IntBuffer

/** One RGBA32UI buffer texture holding the texels of many [OpenGlArenaTexelBuffer]s, so terrain draws need no texture bind in between; it grows by copying on the GPU. */
class OpenGlTexelArena(private val system: OpenGlRenderSystem) {
    private var allocator: TexelAllocator? = null
    private var buffer = -1
    private var texture = -1
    private var limit = 0

    /** The start of [size] texels, -1 when they do not fit into the largest buffer texture */
    fun allocate(size: Int): Int {
        val allocator = allocator ?: create()
        allocator.allocate(size).let { if (it >= 0) return it }
        val capacity = maxOf(allocator.capacity + allocator.capacity / 2, allocator.capacity + size).coerceAtMost(limit)
        if (capacity - allocator.capacity < size) return -1
        grow(allocator, capacity)
        return allocator.allocate(size)
    }

    fun free(start: Int, size: Int) {
        val allocator = allocator ?: return
        allocator.free(start, size)
        if (allocator.used == 0) release()
    }

    fun upload(start: Int, data: IntBuffer) {
        system.bindBuffer(GL_TEXTURE_BUFFER, buffer)
        system.bufferSubData(GL_TEXTURE_BUFFER, start.toLong() * TexelBuffer.BYTES, data)
    }

    fun bind(unit: Int) {
        system.activeTexture(unit)
        gl { glBindTexture(GL_TEXTURE_BUFFER, texture) }
        system.boundTexture = -1
    }

    private fun create(): TexelAllocator {
        limit = gl { glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE) }.let { if (it <= 0) Int.MAX_VALUE else it }.coerceAtMost(Int.MAX_VALUE / TexelBuffer.BYTES)
        val capacity = INITIAL.coerceAtMost(limit)
        buffer = system.bufferNames.next()
        system.bindBuffer(GL_TEXTURE_BUFFER, buffer)
        gl { glBufferData(GL_TEXTURE_BUFFER, capacity.toLong() * TexelBuffer.BYTES, USAGE) }
        texture = system.textureNames.next()
        system.activeTexture(system.textureUnits.texelBuffer)
        gl { glBindTexture(GL_TEXTURE_BUFFER, texture) }
        gl { glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32UI, buffer) }
        system.boundTexture = -1
        return TexelAllocator(capacity).also { allocator = it }
    }

    private fun grow(allocator: TexelAllocator, capacity: Int) {
        val previous = buffer
        buffer = system.bufferNames.next()
        gl { glBindBuffer(GL_COPY_WRITE_BUFFER, buffer) }
        gl { glBufferData(GL_COPY_WRITE_BUFFER, capacity.toLong() * TexelBuffer.BYTES, USAGE) }
        gl { glBindBuffer(GL_COPY_READ_BUFFER, previous) }
        gl { glCopyBufferSubData(GL_COPY_READ_BUFFER, GL_COPY_WRITE_BUFFER, 0L, 0L, allocator.capacity.toLong() * TexelBuffer.BYTES) }
        delete(previous)
        system.activeTexture(system.textureUnits.texelBuffer)
        gl { glBindTexture(GL_TEXTURE_BUFFER, texture) }
        gl { glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32UI, buffer) }
        system.boundTexture = -1
        allocator.grow(capacity)
    }

    private fun delete(buffer: Int) {
        gl { glDeleteBuffers(buffer) }
        if (system.boundBuffer[GL_TEXTURE_BUFFER] == buffer) system.boundBuffer.remove(GL_TEXTURE_BUFFER)
    }

    /** Frees the buffer and the texture once no texels are left */
    fun release() {
        if (allocator == null) return
        delete(buffer)
        gl { glDeleteTextures(texture) }
        buffer = -1
        texture = -1
        allocator = null
    }

    companion object {
        /** 32 MiB */
        const val INITIAL = 1 shl 21

        /** NVIDIA keeps dynamic buffers in system memory: the first upload after growing waits until the copy came back (1 ms per MiB) */
        const val USAGE = GL_STATIC_DRAW
    }
}
