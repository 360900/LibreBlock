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

package org.libreblock.gui.rendering.entities.feature.block

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** With [emission], the light emission of each quad is kept in the top bits of its tint (rendering/first-person-light 10.2). */
class BlockMeshBuilder(context: RenderContext, private val emission: Boolean = false) : QuadMeshBuilder(context, BlockMeshStruct), BlockVertexConsumer {

    inline fun addVertex(x: Float, y: Float, z: Float, uv: PackedUV, texture: ShaderTexture, tint: RGBColor) = data.add(
        x, y, z,
        uv.raw,
        texture.shaderId.buffer(),
        tint.rgb.buffer(),
    )


    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        ensureSize(1)

        iterate {
            val vertexOffset = it * Vec3f.LENGTH

            addVertex(
                offset.x + positions[vertexOffset], offset.y + positions[vertexOffset + 1], offset.z + positions[vertexOffset + 2],
                uv[it],
                texture,
                tint,
            )
        }
        addIndexQuad()
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray, emission: Int) {
        addQuad(offset, positions, uv, texture, light, if (this.emission) emissive(tint, emission) else tint, ao)
    }

    data class BlockMeshStruct(
        val position: Vec3f,
        val uv: PackedUV,
        val texture: ShaderTexture,
        val tint: RGBColor,
    ) {
        companion object : MeshStruct(BlockMeshStruct::class)
    }

    companion object {

        /** [tint] with [emission] in bits 24 to 27, as the held item shader reads it. */
        fun emissive(tint: RGBColor, emission: Int) = RGBColor((tint.rgb and 0xFFFFFF) or ((emission and 0x0F) shl 24))
    }
}
