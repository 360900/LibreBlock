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

package org.libreblock.gui.rendering.system.dummy.buffer

import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import java.nio.FloatBuffer
import java.nio.IntBuffer

class DummyVertexBuffer(
    private val system: DummyRenderSystem,
    override val struct: MeshStruct,
    vertexData: FloatBuffer? = null,
    indexData: IntBuffer? = null,
    override val primitive: PrimitiveTypes = PrimitiveTypes.QUAD,
) : VertexBuffer {
    /** A copy of the vertex data the buffer was created with. */
    val data = vertexData?.let { FloatArray(it.remaining()).also { array -> it.duplicate().get(array) } } ?: FloatArray(0)

    /** A copy of the index buffer the buffer was created with or last updated to. */
    var indices = indexData?.let { IntArray(it.remaining()).also { array -> it.duplicate().get(array) } } ?: IntArray(0)
        private set

    override var held: List<DynamicTexture> = emptyList()

    override val state: GpuBufferStates = GpuBufferStates.PREPARING

    override fun init() {
        // TODO: memFree buffer
        system.onUpload?.invoke(this)
    }

    override fun unload() {
        system.onUnload?.invoke(this)
    }

    override val vertices: Int = indexData?.remaining() ?: (vertexData?.remaining()?.div(struct.floats) ?: 0)

    override fun draw() = draw(0, vertices)

    override fun draw(first: Int, count: Int) {
        system.onDraw?.invoke(this)
    }

    /** The instances of each draw that had any. */
    val instanced = ArrayList<Int>()

    override fun drawInstanced(instances: Int) {
        instanced += instances
        system.onDraw?.invoke(this)
    }

    override fun updateIndices(indices: IntArray) {
        this.indices = indices.copyOf()
    }

    override fun read() = data

    override fun drop() = Unit
}
