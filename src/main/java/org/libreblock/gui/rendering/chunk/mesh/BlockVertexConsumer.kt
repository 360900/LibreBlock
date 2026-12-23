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

package org.libreblock.gui.rendering.chunk.mesh

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.builder.VertexConsumer
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

interface BlockVertexConsumer : VertexConsumer {
    /** Whether block faces bake the shade of their direction into the tint. */
    val shaded: Boolean get() = true

    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray)

    /** A quad with the light emission of its model element and optional special foil UVs. */
    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray, emission: Int, glintUV: FloatArray? = null) = addQuad(offset, positions, uv, texture, light, tint, ao)

    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray? = null) =
        addQuad(offset, positions, uv, texture, light, tint.rgb(), ao, emission, glintUV)

    /** A quad that also tells item mesh builders whether it belongs to a translucent layer. */
    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?, translucent: Boolean) =
        addQuad(offset, positions, uv, texture, light, tint, ao, emission, glintUV)

    /** Adds an end cube item pass for its render type; false when this consumer only draws block quads. */
    fun addEndCube(matrix: Mat4f, effect: EndCubeEffect): Boolean = false

    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, transparency: TextureTransparencies, light: IntArray, color: IntArray) {
        addQuad(offset, positions, uv, texture, LightLevel((light[0] and 0xFF) shr 4, (light[0] shr 20) and 0x0F).index, RGBColor(color[0]), AmbientOcclusionUtil.EMPTY)
    }

    /** A terrain quad: a tint and, per corner in emission order, the [light] of rendering/terrain rule 57 and a [brightness] byte (rules 46 and 56) */
    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, transparency: TextureTransparencies, light: IntArray, tint: Int, brightness: IntArray) {
        val color = COLOR.get()
        for (index in 0 until 4) color[index] = BakedFace.color(tint, brightness[index])
        addQuad(offset, positions, uv, texture, transparency, light, color)
    }

    private companion object {
        val COLOR: ThreadLocal<IntArray> = ThreadLocal.withInitial { IntArray(4) }
    }
}

