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

package org.libreblock.gui.rendering.models.block.element

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Cuts a quad whose texture coordinates leave its sprite at the sprite's border.
 * A sprite repeats its edge texels outward, but the packed coordinates of a mesh only reach from 0 to 1.
 */
object FaceCutter {
    private const val TOLERANCE = 1.0f / 256.0f

    /** Where each corner of a part lies in the whole quad: [a] of the way from corner 0 to 3 and [b] of the way from corner 0 to 1. */
    class Cut(val corners: FloatArray, val a: FloatArray, val b: FloatArray) {

        fun interpolate(values: IntArray, corner: Int): Int {
            var value = 0
            for (shift in CHANNELS) value = value or (channel(values, corner, shift) shl shift)
            return value
        }

        private fun channel(values: IntArray, corner: Int, shift: Int): Int {
            fun value(index: Int) = ((values[index] shr shift) and 0xFFFF).toFloat()
            return bilinear(a[corner], b[corner], ::value).roundToInt()
        }
    }

    class Part(val positions: FloatArray, val uv: FloatArray, val cut: Cut?)

    private val CHANNELS = intArrayOf(0, 16)

    private inline fun bilinear(a: Float, b: Float, value: (Int) -> Float) = (1.0f - a) * ((1.0f - b) * value(0) + b * value(1)) + a * ((1.0f - b) * value(3) + b * value(2))

    private fun outside(value: Float) = value < -TOLERANCE || value > 1.0f + TOLERANCE

    private fun lines(uv: FloatArray, to: Int): FloatArray {
        val component = if (abs(uv[to * 2] - uv[0]) >= abs(uv[to * 2 + 1] - uv[1])) 0 else 1
        val start = uv[component]
        val delta = uv[to * 2 + component] - start
        if (delta == 0.0f) return floatArrayOf(0.0f, 1.0f)
        val borders = floatArrayOf(-start / delta, (1.0f - start) / delta).filter { it > 0.0f && it < 1.0f }.sorted()
        return floatArrayOf(0.0f, *borders.toFloatArray(), 1.0f)
    }

    /** @param positions the corners in the quad's own order, [uv] likewise */
    fun cut(positions: FloatArray, uv: FloatArray): List<Part> {
        if (uv.none { outside(it) }) return listOf(Part(positions, uv, null))
        val columns = lines(uv, 3)
        val rows = lines(uv, 1)
        val parts = ArrayList<Part>((columns.size - 1) * (rows.size - 1))
        for (column in 1 until columns.size) {
            for (row in 1 until rows.size) {
                val a = floatArrayOf(columns[column - 1], columns[column - 1], columns[column], columns[column])
                val b = floatArrayOf(rows[row - 1], rows[row], rows[row], rows[row - 1])
                parts += Part(
                    FloatArray(12) { index -> bilinear(a[index / 3], b[index / 3]) { positions[it * 3 + index % 3] } },
                    FloatArray(8) { index -> bilinear(a[index / 2], b[index / 2]) { uv[it * 2 + index % 2] }.coerceIn(0.0f, 1.0f) },
                    Cut(positions, a, b),
                )
            }
        }
        return parts
    }
}
