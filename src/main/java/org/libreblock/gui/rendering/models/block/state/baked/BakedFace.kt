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

package org.libreblock.gui.rendering.models.block.state.baked

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.SolidSectionMesher.Companion.SELF_LIGHT_INDEX
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.baked.Shades.Companion.shade
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.tint.TintUtil
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray

class BakedFace(
    val positions: FaceVertexData,
    val uv: UnpackedUVArray,
    val shade: Shades,
    val tintIndex: Int,
    cull: Directions?,
    val texture: Texture,
    val properties: FaceProperties? = null,
) {
    val packedUV = uv.pack()
    private val lightIndex = cull?.ordinal ?: SELF_LIGHT_INDEX


    constructor(positions: FaceVertexData, uv: UnpackedUVArray, shade: Boolean, tintIndex: Int, texture: Texture, direction: Directions, properties: FaceProperties?) : this(positions, uv, if (shade) direction.shade else Shades.NONE, tintIndex, if (properties == null) null else direction, texture, properties)

    private fun color(tint: RGBColor): RGBColor {
        if (tint.rgb <= 0) return shade.color
        return TintUtil.calculateTint(tint, shade)
    }

    fun render(offset: Vec3f, consumer: BlockVertexConsumer, tints: RGBArray?, light: ByteArray?, ao: IntArray?) {
        val tint = color(tints.getOr0(tintIndex))
        val light = light?.get(lightIndex)?.toInt() ?: LightLevel.MAX_LEVEL

        consumer.addQuad(offset, this.positions, packedUV, texture, light, tint, ao ?: AmbientOcclusionUtil.EMPTY)
    }


    fun RGBArray?.getOr0(index: Int): RGBColor {
        if (this == null) return RGBColor(0)
        return if (index >= 0 && index < size) get(index) else RGBColor(0)
    }
}
