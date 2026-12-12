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
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.OpenGlGpuBuffer
import org.libreblock.util.collections.MemoryOptions
import org.lwjgl.opengl.GL11.glBindTexture
import org.lwjgl.opengl.GL11.glDeleteTextures
import org.lwjgl.opengl.GL11.glGenTextures
import org.lwjgl.opengl.GL13.GL_TEXTURE0
import org.lwjgl.opengl.GL13.glActiveTexture
import org.lwjgl.opengl.GL15.GL_STATIC_DRAW
import org.lwjgl.opengl.GL15.glBufferData
import org.lwjgl.opengl.GL15.glBufferSubData
import org.lwjgl.opengl.GL15C
import org.lwjgl.opengl.GL30.GL_RGBA32UI
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER
import org.lwjgl.opengl.GL31.glTexBuffer
import org.lwjgl.system.MemoryUtil.memAddress0
import java.nio.IntBuffer

/** A buffer texture of RGBA32UI texels, core since OpenGL 3.1 */
class OpenGlTexelBuffer(
    system: OpenGlRenderSystem,
    val data: IntBuffer,
) : OpenGlGpuBuffer(system), TexelBuffer {
    override val texels = data.limit() / TexelBuffer.INTS
    override val glType get() = GL_TEXTURE_BUFFER
    private var texture = -1

    override fun init() {
        super.init()
        texture = gl { glGenTextures() }
        gl { glActiveTexture(GL_TEXTURE0 + system.textureUnits.texelBuffer) }
        gl { glBindTexture(GL_TEXTURE_BUFFER, texture) }
        gl { glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32UI, id) }
        system.boundTexture = -1
    }

    override fun initialUpload() {
        if (data.isDirect) gl { GL15C.nglBufferData(glType, data.limit().toLong() * Int.SIZE_BYTES, memAddress0(data), GL_STATIC_DRAW) } else gl { glBufferData(glType, data.array().copyOf(data.limit()), GL_STATIC_DRAW) }
        unsafeDrop()
    }

    override fun update(offset: Int, data: IntArray) {
        bind()
        gl { glBufferSubData(glType, offset.toLong() * TexelBuffer.BYTES, data) }
    }

    override fun bind(unit: Int) {
        gl { glActiveTexture(GL_TEXTURE0 + unit) }
        gl { glBindTexture(GL_TEXTURE_BUFFER, texture) }
        system.boundTexture = -1
    }

    override fun unload() {
        super.unload()
        gl { glDeleteTextures(texture) }
        texture = -1
    }

    override fun unsafeDrop() {
        MemoryOptions.free(data)
        this::data.forceSet(null)
    }
}
