/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.opengl.buffer.vertex

import org.libreblock.config.DebugOptions.EMPTY_BUFFERS
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.OpenGlGpuBuffer
import org.lwjgl.opengl.GL15C
import org.lwjgl.opengl.GL30.*
import org.lwjgl.system.MemoryUtil.memAddress0
import org.lwjgl.system.MemoryUtil.memFree
import java.nio.IntBuffer

class OpenGlIndexBuffer(
    system: OpenGlRenderSystem,
    data: IntBuffer,
    val free: Boolean,
) : OpenGlGpuBuffer(system) {
    private var _data: IntBuffer? = data
    val data: IntBuffer get() = _data!!
    override val glType get() = GL_ELEMENT_ARRAY_BUFFER


    override fun initialUpload() {
        gl { nglBufferData(glType, data, if (EMPTY_BUFFERS) 0 else data.limit(), GL_STATIC_DRAW) }
        unsafeDrop()
    }

    fun update(indices: IntArray) {
        check(state == GpuBufferStates.INITIALIZED) { "Index buffer is not uploaded: $state" }
        unsafeBind()
        system.bufferSubData(glType, 0, IntBuffer.wrap(indices))
        unsafeUnbind()
    }

    override fun unsafeDrop() {
        val data = _data ?: return
        _data = null
        if (free && data.isDirect) memFree(data)
    }

    private fun nglBufferData(target: Int, buffer: IntBuffer, length: Int, usage: Int) {
        if (buffer.isDirect) {
            gl { GL15C.nglBufferData(target, Integer.toUnsignedLong(length) * Int.SIZE_BYTES, memAddress0(buffer), usage) }
        } else {
            val array = if (length == 0) IntArray(0) else buffer.array() // TODO: support length
            gl { glBufferData(target, array, usage) }
        }
    }
}
