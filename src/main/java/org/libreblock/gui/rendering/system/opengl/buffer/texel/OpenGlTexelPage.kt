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
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER
import org.lwjgl.opengl.GL31.glCopyBufferSubData
import org.lwjgl.opengl.GL31.glTexBuffer
import java.nio.IntBuffer

/** [buffer] of [capacity] texels as one RGBA32UI buffer texture, shared by many [OpenGlArenaTexelBuffer]s */
class OpenGlTexelPage(private val system: OpenGlRenderSystem, buffer: Int, capacity: Int) {
    val allocator = TexelAllocator(capacity)
    var buffer = buffer
        private set
    private val texture = system.textureNames.next()

    init {
        attach()
    }

    private fun attach() {
        system.activeTexture(system.textureUnits.texelBuffer)
        gl { glBindTexture(GL_TEXTURE_BUFFER, texture) }
        gl { glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32UI, buffer) }
        system.boundTexture = -1
    }

    /** Goes on with the larger [buffer], which holds the same texels */
    fun replace(buffer: Int, capacity: Int) {
        delete(system, this.buffer)
        this.buffer = buffer
        attach()
        allocator.grow(capacity)
    }

    fun upload(start: Int, data: IntBuffer) {
        system.bindBuffer(GL_TEXTURE_BUFFER, buffer)
        system.bufferSubData(GL_TEXTURE_BUFFER, start.toLong() * TexelBuffer.BYTES, data)
    }

    fun read(start: Int, ints: Int): IntArray {
        system.bindBuffer(GL_TEXTURE_BUFFER, buffer)
        return IntArray(ints).also { gl { glGetBufferSubData(GL_TEXTURE_BUFFER, start.toLong() * TexelBuffer.BYTES, it) } }
    }

    fun bind(unit: Int) {
        system.activeTexture(unit)
        gl { glBindTexture(GL_TEXTURE_BUFFER, texture) }
        system.boundTexture = -1
    }

    fun delete() {
        delete(system, buffer)
        gl { glDeleteTextures(texture) }
    }

    companion object {
        fun delete(system: OpenGlRenderSystem, buffer: Int) {
            gl { glDeleteBuffers(buffer) }
            if (system.boundBuffer[GL_TEXTURE_BUFFER] == buffer) system.boundBuffer.remove(GL_TEXTURE_BUFFER)
        }

        /** Copies [size] texels between two buffers on the GPU */
        fun copy(source: Int, from: Int, target: Int, to: Int, size: Int) {
            gl { glBindBuffer(GL_COPY_READ_BUFFER, source) }
            gl { glBindBuffer(GL_COPY_WRITE_BUFFER, target) }
            gl { glCopyBufferSubData(GL_COPY_READ_BUFFER, GL_COPY_WRITE_BUFFER, from.toLong() * TexelBuffer.BYTES, to.toLong() * TexelBuffer.BYTES, size.toLong() * TexelBuffer.BYTES) }
        }
    }
}
