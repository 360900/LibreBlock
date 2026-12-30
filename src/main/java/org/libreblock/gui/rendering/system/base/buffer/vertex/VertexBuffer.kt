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

package org.libreblock.gui.rendering.system.base.buffer.vertex

import org.libreblock.gui.rendering.system.base.buffer.GpuBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

interface VertexBuffer : GpuBuffer {
    val vertices: Int
    val primitive: PrimitiveTypes
    val struct: MeshStruct

    /** What the vertices refer to: these textures keep their layers as long as this buffer is there */
    var held: List<DynamicTexture>

    fun draw()

    /** Draws [count] vertices, or indices when indexed, from [first] on */
    fun draw(first: Int, count: Int)

    /** Draws everything [instances] times, the shader tells them apart by gl_InstanceID. */
    fun drawInstanced(instances: Int)

    /** Replaces the index buffer of an indexed buffer, keeping the vertex data. */
    fun updateIndices(indices: IntArray)

    /** The floats of all vertices, read back from the GPU; null if this can not */
    fun read(): FloatArray? = null

    fun drop()
}
