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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.ints.IntList
import de.bixilon.kutil.exception.Broken
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.IndexUtil
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

class GuiMeshBuilder(
    context: RenderContext,
    override val halfSize: Vec2f,
    data: FloatList,
    index: IntList,
) : QuadMeshBuilder(context, GUIMeshStruct, 0, data = data, index = index), CachedGuiVertexConsumer {
    override val white = context.textures.whiteTexture.texture

    init {
        this.data.clear()
    }

    override val reused get() = true

    override fun addIndexQuad(front: Boolean, reverse: Boolean) = Broken("Who dares?")

    override fun bake(): Mesh {
        val stride = PrimitiveTypes.QUAD.vertices * struct.floats
        val native = data.toUnsafeNativeBuffer()
        val array = if (native == null) data.toArray() else null
        val runs = GuiMesh.runs(data.size / stride, if (remap) 2 * PrimitiveTypes.TRIANGLE.vertices else PrimitiveTypes.QUAD.vertices) {
            val index = it * stride + TEXTURE_OFFSET
            (native?.get(index) ?: array!![index]).toRawBits()
        }
        val buffer = createVertexBuffer()
        return if (runs == null) Mesh(buffer) else GuiMesh(buffer, context.system, runs)
    }

    fun fixIndex() {
        val vertices = data.size / struct.floats

        val multiplier = (if (remap) (2 * PrimitiveTypes.TRIANGLE.vertices) else PrimitiveTypes.QUAD.vertices)
        this.index.ensureSize(vertices * multiplier)

        var start = index.size / multiplier
        val native = index.toUnsafeNativeBuffer()
        if (native == null) {
            if (start > vertices) {
                index.clear() // TODO: Optimize (just fake size down)
                start = 0
            }
        } else {
            native.limit(vertices * multiplier)
        }

        for (offset in start until vertices) {
            if (remap) {
                IndexUtil.addTriangleQuad(index, offset * PrimitiveTypes.QUAD.vertices, true, false)
            } else {
                // That could be left out (=> no index buffer)
                IndexUtil.addNativeQuad(index, offset * PrimitiveTypes.QUAD.vertices, true, false)
            }
        }
    }

    private companion object {
        const val TEXTURE_OFFSET = 4
    }

    data class GUIMeshStruct(
        val position: Vec2f,
        val uv: Vec2f,
        val texture: ShaderTexture,
        val tint: RGBAColor,
    ) {
        companion object : MeshStruct(GUIMeshStruct::class)
    }
}
