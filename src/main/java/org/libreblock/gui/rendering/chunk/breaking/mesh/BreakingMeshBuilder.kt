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
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.breaking.BreakingOverlayLogic
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Breaking overlay quads: model texture coordinates are replaced by the sheeted decal projection of the block-space positions. */
class BreakingMeshBuilder(context: RenderContext, private val sorted: Boolean = false) : QuadMeshBuilder(context, Struct), BlockVertexConsumer {
    private class Quad(val positions: FloatArray, val uv: FloatArray)
    private val quads = ArrayList<Quad>()

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        val decal = BreakingOverlayLogic.quad(positions)
        val world = FloatArray(12)
        for (vertex in 0 until 4) {
            val index = vertex * 3
            world[index] = offset.x + positions[index]
            world[index + 1] = offset.y + positions[index + 1]
            world[index + 2] = offset.z + positions[index + 2]
        }
        quads += Quad(world, decal)
    }

    /** The baked mesh, or null without any quad. */
    fun bakeOrNull(): Mesh? {
        if (quads.isNotEmpty()) return bake()
        drop()
        return null
    }

    override fun bake(): Mesh {
        ensureSize(quads.size)
        val centres = FloatArray(quads.size * 3)
        for ((index, quad) in quads.withIndex()) {
            for (axis in 0 until 3) {
                centres[index * 3 + axis] = (quad.positions[axis] + quad.positions[3 + axis] + quad.positions[6 + axis] + quad.positions[9 + axis]) * 0.25f
            }
        }
        val order = BreakingOverlayLogic.order(centres, sorted)
        for (index in order) {
            val quad = quads[index]
            for (vertex in 0 until 4) {
                val offset = vertex * 3
                data.add(quad.positions[offset], quad.positions[offset + 1], quad.positions[offset + 2], Colors.WHITE_RGBA.rgba.buffer(), quad.uv[vertex * 2], quad.uv[vertex * 2 + 1])
            }
            addIndexQuad()
        }
        return super.bake()
    }

    data class Struct(
        val position: Vec3f,
        val color: RGBAColor,
        val uv: Vec2f,
    ) {
        companion object : MeshStruct(Struct::class)
    }
}
