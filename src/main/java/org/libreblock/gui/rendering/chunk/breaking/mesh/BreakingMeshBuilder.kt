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

package org.libreblock.gui.rendering.chunk.breaking.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.breaking.BreakingStages
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceBaker
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Breaking overlay mesh, texture coordinates are projected from the corner positions (relative to the block, plus [blockOffset]) */
class BreakingMeshBuilder(context: RenderContext) : QuadMeshBuilder(context, Struct), BlockVertexConsumer {
    var blockOffset = Vec3f.EMPTY
    private val corners = FloatArray(12)
    private val decal = FloatArray(8)

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        for (index in 0 until 4) {
            val corner = BakedFace.corner(index)
            positions.copyInto(corners, corner * 3, index * 3, index * 3 + 3)
        }
        val direction = FaceBaker.direction(corners) ?: Directions.UP

        for (index in 0 until 4) {
            val vertex = index * Vec3f.LENGTH
            BreakingStages.decal(direction, positions[vertex] + blockOffset.x, positions[vertex + 1] + blockOffset.y, positions[vertex + 2] + blockOffset.z, decal, index * 2)
        }
        addDecal(offset, positions, decal)
    }

    fun addDecal(offset: Vec3f, positions: FaceVertexData, uv: FloatArray) {
        ensureSize(1)
        for (index in 0 until 4) {
            val vertex = index * Vec3f.LENGTH
            data.add(offset.x + positions[vertex], offset.y + positions[vertex + 1], offset.z + positions[vertex + 2], uv[index * 2], uv[index * 2 + 1])
        }
        addIndexQuad()
    }

    data class Struct(
        val position: Vec3f,
        val uv: Vec2f,
    ) {
        companion object : MeshStruct(Struct::class)
    }
}
