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
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.SolidSectionMesher.Companion.SELF_LIGHT_INDEX
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLighting
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.element.FaceCutter
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.tint.TintUtil
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray

/**
 * A baked quad. [positions] and [uv] are in emission order (corners 0, 3, 2, 1 of the quad's own winding), see [corner].
 */
class BakedFace(
    val positions: FaceVertexData,
    val uv: UnpackedUVArray,
    val shade: Shades,
    val tintIndex: Int,
    val cull: Directions?,
    val texture: Texture,
    val properties: FaceProperties? = null,
    val direction: Directions = Directions.UP,
    val shadeDirection: Directions? = direction,
    val lightEmission: Int = 0,
    val transparency: TextureTransparencies = texture.transparency,
    /** Set for a part of a larger quad, which is lit as a whole */
    private val cut: FaceCutter.Cut? = null,
    share: (FloatArray) -> FloatArray = BakedFaceArrays::intern,
) {
    val packedUV = PackedUVArray(share(uv.pack().raw))
    private val lightIndex = (cull ?: direction.takeIf { properties != null })?.ordinal ?: SELF_LIGHT_INDEX

    /** The corners in the quad's own order */
    val corners = share(FloatArray(12).apply { for (index in 0 until 4) positions.copyInto(this, index * 3, corner(index) * 3, corner(index) * 3 + 3) })

    fun render(offset: Vec3f, consumer: BlockVertexConsumer, tints: RGBArray?, light: ByteArray?, ao: IntArray?) {
        if (!consumer.shaded) return renderUnshaded(offset, consumer, tints)
        val tint = if (tints != null && tintIndex in 0 until tints.size) TintUtil.calculateTint(tints[tintIndex], shade) else shade.color
        val light = light?.get(lightIndex)?.toInt() ?: LightLevel.MAX_LEVEL

        consumer.addQuad(offset, this.positions, packedUV, texture, light, tint, ao ?: AmbientOcclusionUtil.EMPTY, lightEmission)
    }

    /** Whether the model gives this face another shade than the one of its direction */
    val shadeOverridden get() = shadeDirection != direction

    /** The tinted quad in its own winding without a shade, for a consumer that shades it by its normal. */
    fun renderUnshaded(offset: Vec3f, consumer: BlockVertexConsumer, tints: RGBArray?) {
        val tint = if (tints != null && tintIndex in 0 until tints.size) tints[tintIndex] else ChatColors.WHITE.rgb()
        val uv = PackedUVArray(FloatArray(4) { packedUV.raw[corner(it)] })
        consumer.addQuad(offset, corners, uv, texture, LightLevel.MAX_LEVEL, tint, AmbientOcclusionUtil.EMPTY, lightEmission)
    }

    fun render(offset: Vec3f, consumer: BlockVertexConsumer, tints: RGBArray?, lighting: TerrainLighting, transparency: TextureTransparencies, light: IntArray, brightness: IntArray) {
        lighting.light(cut?.corners ?: corners, direction, cull, shadeDirection, lightEmission)
        val tint = if (tints != null && tintIndex in 0 until tints.size) tints[tintIndex].rgb else 0xFFFFFF
        for (index in 0 until 4) {
            val corner = corner(index)
            light[index] = cut?.interpolate(lighting.light, corner) ?: lighting.light[corner]
            brightness[index] = cut?.interpolate(lighting.brightness, corner) ?: lighting.brightness[corner]
        }
        consumer.addQuad(offset, positions, packedUV, texture, transparency, light, tint, brightness)
    }

    companion object {

        /** Maps an emission index to the corner of the quad's own order (and back) */
        fun corner(index: Int) = (4 - index) and 0x03

        fun color(tint: Int, brightness: Int): Int {
            val red = ((tint shr 16) and 0xFF) * brightness / 255
            val green = ((tint shr 8) and 0xFF) * brightness / 255
            val blue = (tint and 0xFF) * brightness / 255
            return (red shl 16) or (green shl 8) or blue
        }
    }
}
