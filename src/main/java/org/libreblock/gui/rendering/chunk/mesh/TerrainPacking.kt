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

package org.libreblock.gui.rendering.chunk.mesh

import kotlin.math.roundToInt

/**
 * The terrain texel buffer of rendering/shaders-core (Packed texel buffer layouts): a 2 texel record per face, then the baked-quad table of 8 texels per quad, 2 per corner.
 * LibreBlock samples texture arrays instead of one block atlas: each corner keeps its shader texture id (array and layer) in word 5 (bytes 20..23), which the spec leaves unused.
 * With places in the block atlas, for the shaders of resource packs, it keeps its coordinates in the layer in words 6 and 7: [unpack] puts them back.
 */
object TerrainPacking {
    const val FACE_TEXELS = 2
    const val FACE_INTS = 8
    const val QUAD_TEXELS = 8
    const val QUAD_INTS = 32
    const val CORNER_INTS = 8

    /** A block-local position channel, multiples of 1/15 block from -7/15 to 248/15 */
    fun pack(value: Float) = ((value * 15.0f).roundToInt() + 7) and 0xFF

    fun unpack(packed: Int) = ((packed and 0xFF) - 7) / 15.0f

    /** Keeps [u] and [v] of [corner] in the layer, whose coordinates are those in the block atlas */
    fun layer(data: IntArray, corner: Int, u: Float, v: Float) {
        data[corner * CORNER_INTS + 6] = u.toRawBits()
        data[corner * CORNER_INTS + 7] = v.toRawBits()
    }

    /** Gives all corners in [quads] their coordinates in the [layer] again */
    fun unpack(quads: IntArray) {
        for (corner in quads.indices step CORNER_INTS) for (axis in 0 until 2) quads[corner + 3 + axis] = quads[corner + 6 + axis]
    }

    /** A corner light, block × 16 in the low byte and sky × 16 in the third byte (rendering/terrain rule 57), as block byte | sky byte << 8 */
    fun light(light: Int) = (light and 0xFF) or ((light shr 8) and 0xFF00)

    /** Tint red, green and blue in bytes 5, 6 and 7 of the record, byte 4 unused */
    fun color(tint: Int) = (((tint shr 16) and 0xFF) shl 8) or (((tint shr 8) and 0xFF) shl 16) or ((tint and 0xFF) shl 24)

    /** Writes the record of a face at [offset] of [data]; [brightness] and [light] are per corner */
    fun face(data: IntArray, offset: Int, x: Int, y: Int, z: Int, tint: Int, brightness: IntArray, light: IntArray, quad: Int) {
        data[offset + 0] = (z shl 16) or (y shl 8) or x
        data[offset + 1] = color(tint)
        data[offset + 2] = (brightness[0] and 0xFF) or ((brightness[1] and 0xFF) shl 8) or ((brightness[2] and 0xFF) shl 16) or ((brightness[3] and 0xFF) shl 24)
        data[offset + 3] = light(light[0]) or (light(light[1]) shl 16)
        data[offset + 4] = light(light[2]) or (light(light[3]) shl 16)
        data[offset + 5] = quad
        data[offset + 6] = 0
        data[offset + 7] = 0
    }

    /** Writes [corner] of a baked quad entry at [offset] of [data] */
    fun corner(data: IntArray, offset: Int, corner: Int, x: Float, y: Float, z: Float, u: Float, v: Float, texture: Int) {
        val start = offset + corner * CORNER_INTS
        data[start + 0] = x.toRawBits()
        data[start + 1] = y.toRawBits()
        data[start + 2] = z.toRawBits()
        data[start + 3] = u.toRawBits()
        data[start + 4] = v.toRawBits()
        data[start + 5] = texture
        data[start + 6] = 0
        data[start + 7] = 0
    }
}
