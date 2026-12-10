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

package org.libreblock.util.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos

/** The game's approximate arctangent A(y, x) (block/entities, Approximate arctangent). */
object ApproxMath {
    private const val MAGIC = 6910469410427058090L
    private const val TWO_44 = 17592186044416.0
    private val SINE = DoubleArray(257) { asin(it / 256.0) }
    private val COSINE = DoubleArray(257) { cos(SINE[it]) }

    fun atan2(y: Double, x: Double): Double {
        val q = x * x + y * y
        if (q.isNaN()) return Double.NaN
        val negativeY = y < 0
        val negativeX = x < 0
        var x = abs(x)
        var y = abs(y)
        val swapped = y > x
        if (swapped) {
            val temp = x
            x = y
            y = temp
        }

        val h = q / 2.0
        val b = MAGIC - q.toRawBits().floorDiv(2)
        val r = java.lang.Double.longBitsToDouble(b)
        val approximation = r * (1.5 - (h * r) * r)
        x *= approximation
        y *= approximation

        val k = (y + TWO_44).toRawBits().toInt() and 0xFF
        val v = k / 256.0
        val phi = SINE[k]
        val c = COSINE[k]
        val e = y * c - x * v
        var theta = phi + ((6.0 + e * e) * e) * 0.16666666666666666
        if (swapped) theta = PI / 2.0 - theta
        if (negativeX) theta = PI - theta
        if (negativeY) theta = -theta
        return theta
    }
}
