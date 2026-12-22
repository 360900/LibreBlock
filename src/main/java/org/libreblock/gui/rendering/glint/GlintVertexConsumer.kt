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

package org.libreblock.gui.rendering.glint

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.glint.GlintTexture.Companion.glint
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Marks every quad passed to [consumer] with the glint [mode]. */
class GlintVertexConsumer(val consumer: BlockVertexConsumer, val mode: Int) : BlockVertexConsumer {

    override fun ensureSize(primitives: Int) = consumer.ensureSize(primitives)

    override fun addEndCube(matrix: Mat4f, effect: EndCubeEffect) = consumer.addEndCube(matrix, effect)

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        consumer.addQuad(offset, positions, uv, texture.glint(mode), light, tint, ao)
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray, emission: Int, glintUV: FloatArray?) {
        consumer.addQuad(offset, positions, uv, texture.glint(mode), light, tint, ao, emission, glintUV)
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?) {
        consumer.addQuad(offset, positions, uv, texture.glint(mode), light, tint, ao, emission, glintUV)
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?, translucent: Boolean) {
        consumer.addQuad(offset, positions, uv, texture.glint(mode), light, tint, ao, emission, glintUV, translucent)
    }

    companion object {

        fun BlockVertexConsumer.glint(mode: Int): BlockVertexConsumer = if (mode == 0) this else GlintVertexConsumer(this, mode)
    }
}
