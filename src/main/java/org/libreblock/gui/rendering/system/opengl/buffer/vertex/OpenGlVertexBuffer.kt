/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.FloatOpenGlBuffer
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.util.Cleanup
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL30.*
import org.lwjgl.opengl.GL31.glDrawArraysInstanced
import org.lwjgl.opengl.GL31.glDrawElementsInstanced

class OpenGlVertexBuffer(
    private val system: OpenGlRenderSystem,
    override val primitive: PrimitiveTypes,
    override val struct: MeshStruct,
    val data: FloatOpenGlBuffer,
    val index: OpenGlIndexBuffer?,
) : VertexBuffer {
    override var state = GpuBufferStates.PREPARING
        private set
    private val vao = OpenGlVao(system, struct)
    override var vertices = -1
        private set
    override var held: List<DynamicTexture> = emptyList()


    private fun prepareInit() {
        assert(state == GpuBufferStates.PREPARING)
        this.state = GpuBufferStates.INITIALIZING

        vertices = when {
            EMPTY_BUFFERS -> 0
            index != null -> index.data.limit()
            else -> data.data.limit() / struct.floats
        }

        if (vertices == 0) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Empty vertex buffer: $this" }
        }
    }

    override fun init() {
        prepareInit()

        data.init()
        data.bind()

        vao.init()

        index?.init()

        unbind()
        state = GpuBufferStates.INITIALIZED
    }

    private fun unbind() {
        data.unbind()
        vao.unbind()
        index?.unbind()
    }


    override fun draw() = draw(0, vertices)

    override fun draw(first: Int, count: Int) {
        check(state == GpuBufferStates.INITIALIZED) { "Vertex buffer is not uploaded: $state" }

        vao.bind()

        if (index == null) {
            gl { glDrawArrays(primitive.gl, first, count) }
        } else {
            index.bind()
            gl { glDrawElements(primitive.gl, count, GL_UNSIGNED_INT, first.toLong() * Int.SIZE_BYTES) }
            index.unbind()
        }

        vao.unbind()
    }

    override fun drawInstanced(instances: Int) {
        check(state == GpuBufferStates.INITIALIZED) { "Vertex buffer is not uploaded: $state" }

        vao.bind()
        if (index == null) {
            gl { glDrawArraysInstanced(primitive.gl, 0, vertices, instances) }
        } else {
            index.bind()
            gl { glDrawElementsInstanced(primitive.gl, vertices, GL_UNSIGNED_INT, 0L, instances) }
            index.unbind()
        }
        vao.unbind()
    }

    override fun updateIndices(indices: IntArray) {
        check(state == GpuBufferStates.INITIALIZED) { "Vertex buffer is not uploaded: $state" }
        val index = index ?: error("Vertex buffer has no index buffer")
        vao.bind()
        index.update(indices)
        vao.unbind()
    }

    override fun read(): FloatArray? {
        if (state != GpuBufferStates.INITIALIZED) return null
        return system.keepBuffer(GL_ARRAY_BUFFER) {
            data.bind()
            FloatArray(gl { glGetBufferParameteri(GL_ARRAY_BUFFER, GL_BUFFER_SIZE) } / Float.SIZE_BYTES).also { gl { glGetBufferSubData(GL_ARRAY_BUFFER, 0L, it) } }
        }
    }

    /** Frees whatever exists, also after a failed upload. */
    override fun drop() {
        if (state != GpuBufferStates.UNLOADED) release()
    }

    override fun unload() {
        check(state == GpuBufferStates.INITIALIZED) { "Vertex buffer is not uploaded: $state" }
        release()
    }

    private fun release() {
        state = GpuBufferStates.UNLOADED
        val cleanup = Cleanup()
        cleanup.step(data::drop)
        cleanup.step(vao::unload)
        index?.let { cleanup.step(it::drop) }
        cleanup.finish()
    }

    override fun toString() = "OpenGlVertexBuffer(vertices=$vertices, state=$state)"

    private companion object {

        val PrimitiveTypes.gl: Int
            get() = when (this) {
                PrimitiveTypes.POINT -> GL_POINTS
                PrimitiveTypes.LINE -> GL_LINES
                PrimitiveTypes.TRIANGLE -> GL_TRIANGLES
                PrimitiveTypes.QUAD -> GL_QUADS
                PrimitiveTypes.TRIANGLE_STRIP -> GL_TRIANGLE_STRIP
            }
    }
}
