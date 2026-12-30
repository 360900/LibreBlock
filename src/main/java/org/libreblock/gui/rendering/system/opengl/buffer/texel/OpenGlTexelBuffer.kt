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

import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.OpenGlGpuBuffer
import org.libreblock.util.Cleanup
import org.libreblock.util.collections.MemoryOptions
import org.lwjgl.opengl.GL11.glBindTexture
import org.lwjgl.opengl.GL11.glDeleteTextures
import org.lwjgl.opengl.GL15.GL_DYNAMIC_DRAW
import org.lwjgl.opengl.GL15.glBufferData
import org.lwjgl.opengl.GL15.glGetBufferSubData
import org.lwjgl.opengl.GL15C
import org.lwjgl.opengl.GL30.GL_RGBA32UI
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER
import org.lwjgl.opengl.GL31.glTexBuffer
import org.lwjgl.system.MemoryUtil.memAddress0
import java.nio.IntBuffer

/** A buffer texture of RGBA32UI texels, core since OpenGL 3.1 */
class OpenGlTexelBuffer(
    system: OpenGlRenderSystem,
    data: IntBuffer,
) : OpenGlGpuBuffer(system), TexelBuffer {
    private var data: IntBuffer? = data
    override val texels = data.limit() / TexelBuffer.INTS
    override val glType get() = GL_TEXTURE_BUFFER
    private var handle = -1

    override fun init() {
        super.init()
        handle = system.textureNames.next()
        system.activeTexture(system.textureUnits.texelBuffer)
        gl { glBindTexture(GL_TEXTURE_BUFFER, handle) }
        gl { glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32UI, id) }
        system.boundTexture = -1
    }

    override fun initialUpload() {
        val data = data!!
        if (data.isDirect) gl { GL15C.nglBufferData(glType, data.limit().toLong() * Int.SIZE_BYTES, memAddress0(data), GL_DYNAMIC_DRAW) } else gl { glBufferData(glType, data.array().copyOf(data.limit()), GL_DYNAMIC_DRAW) }
        unsafeDrop()
    }

    override fun update(offset: Int, data: IntArray, from: Int, to: Int) {
        bind()
        system.bufferSubData(glType, offset.toLong() * TexelBuffer.BYTES, IntBuffer.wrap(data, from, to - from))
    }

    override fun read(offset: Int, ints: Int): IntArray {
        bind()
        return IntArray(ints).also { gl { glGetBufferSubData(glType, offset.toLong() * TexelBuffer.BYTES, it) } }
    }

    override fun bind(unit: Int) {
        system.activeTexture(unit)
        gl { glBindTexture(GL_TEXTURE_BUFFER, handle) }
        system.boundTexture = -1
    }

    override fun release() {
        val handle = handle
        this.handle = -1
        val cleanup = Cleanup()
        cleanup.step { super.release() }
        if (handle >= 0) cleanup.step { gl { glDeleteTextures(handle) } }
        cleanup.finish()
    }

    override fun unsafeDrop() {
        val data = data ?: return
        this.data = null
        MemoryOptions.free(data)
    }
}
