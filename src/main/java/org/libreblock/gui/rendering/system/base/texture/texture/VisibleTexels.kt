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

package org.libreblock.gui.rendering.system.base.texture.texture

import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import java.util.BitSet
import kotlin.math.ceil
import kotlin.math.floor

/** Which texels of a texture are not fully transparent, and which are fully [opaque]. */
class VisibleTexels private constructor(private val width: Int, private val height: Int, private val visible: BitSet, private val opaque: BitSet) {

    /** Whether the part from ([u0], [v0]) to ([u1], [v1]) (0 to 1) shows nothing; false for a part that leaves the texture. */
    fun blank(u0: Float, v0: Float, u1: Float, v1: Float) = rows(u0, v0, u1, v1) { start, end -> visible.nextSetBit(start).let { it < 0 || it >= end } }

    /** Whether nothing shows through the part from ([u0], [v0]) to ([u1], [v1]) (0 to 1); false for a part that leaves the texture. */
    fun opaque(u0: Float, v0: Float, u1: Float, v1: Float) = rows(u0, v0, u1, v1) { start, end -> opaque.nextClearBit(start) >= end }

    /** Whether every row of the part, given by its first texel and the one after its last, passes [check]. */
    private inline fun rows(u0: Float, v0: Float, u1: Float, v1: Float, check: (Int, Int) -> Boolean): Boolean {
        if (!(minOf(u0, v0, u1, v1) >= 0.0f && maxOf(u0, v0, u1, v1) <= 1.0f)) return false
        val x0 = start(minOf(u0, u1), width)
        val x1 = end(maxOf(u0, u1), width)
        val y0 = start(minOf(v0, v1), height)
        val y1 = end(maxOf(v0, v1), height)
        if (x0 >= x1 || y0 >= y1) return false
        for (y in y0 until y1) if (!check(y * width + x0, y * width + x1)) return false
        return true
    }

    companion object {
        /** Larger textures are not looked at. */
        private const val MAX_TEXELS = 512 * 512

        /** Packed coordinates lie up to this far beside the texel edge they mean. */
        private const val PRECISION = 1.0f / 2048.0f

        private fun start(value: Float, size: Int) = floor((value + PRECISION) * size).toInt()
        private fun end(value: Float, size: Int) = ceil((value - PRECISION) * size).toInt()

        /** Null for a large texture. */
        fun of(buffer: TextureBuffer): VisibleTexels? {
            val width = buffer.size.x
            val height = buffer.size.y
            if (width * height > MAX_TEXELS) return null
            val visible = BitSet(width * height)
            val opaque = BitSet(width * height)
            for (y in 0 until height) for (x in 0 until width) {
                val alpha = buffer.getA(x, y)
                if (alpha != 0) visible.set(y * width + x)
                if (alpha == 0xFF) opaque.set(y * width + x)
            }
            return VisibleTexels(width, height, visible, opaque)
        }
    }
}
