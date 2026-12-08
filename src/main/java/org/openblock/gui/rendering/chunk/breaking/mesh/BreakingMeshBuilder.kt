/*
 * OpenBlock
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

package org.openblock.gui.rendering.chunk.breaking.mesh

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.openblock.data.text.formatting.color.RGBColor
import org.openblock.gui.rendering.RenderContext
import org.openblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.openblock.gui.rendering.models.block.element.FaceVertexData
import org.openblock.gui.rendering.system.base.MeshUtil.buffer
import org.openblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.openblock.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import org.openblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.openblock.gui.rendering.util.mesh.struct.MeshStruct
import org.openblock.gui.rendering.util.mesh.uv.PackedUV
import org.openblock.gui.rendering.util.mesh.uv.array.PackedUVArray

class BreakingMeshBuilder(context: RenderContext) : QuadMeshBuilder(context, Struct), BlockVertexConsumer {

    inline fun addVertex(x: Float, y: Float, z: Float, uv: PackedUV, light: Int) = data.add(
        x, y, z,
        uv.raw,
        light.buffer(),
    )


    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        ensureSize(1)

        iterate {
            val vertexOffset = it * Vec3f.LENGTH

            addVertex(
                offset.x + positions[vertexOffset], offset.y + positions[vertexOffset + 1], offset.z + positions[vertexOffset + 2],
                uv[it],
                light,
            )
        }
        addIndexQuad()
    }

    data class Struct(
        val position: Vec3f,
        val uv: PackedUV,
        val light: Int,
    ) {
        companion object : MeshStruct(Struct::class)
    }
}
