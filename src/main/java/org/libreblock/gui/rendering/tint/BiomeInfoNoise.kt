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

package org.libreblock.gui.rendering.tint

import kotlin.math.floor
import kotlin.math.sqrt

/** Fixed 2D Simplex noise generator used by the swamp grass color modifier (rendering/item-glint-dye, rule 15). */
object BiomeInfoNoise {
    const val SEED = 2345L
    const val FREQUENCY = 0.0225
    const val SWAMP_THRESHOLD = -0.1
    const val SWAMP_COLD_COLOR = 0xFF4C763C.toInt() // -11766212
    const val SWAMP_WARM_COLOR = 0xFF6A7039.toInt() // -9801671

    private const val LCG_MULTIPLIER = 25214903917L
    private const val LCG_ADDEND = 11L
    private const val LCG_MASK = (1L shl 48) - 1L

    private val F2 = 0.5 * (sqrt(3.0) - 1.0)
    private val G2 = (3.0 - sqrt(3.0)) / 6.0

    private val GX = intArrayOf(1, -1, 1, -1, 1, -1, 1, -1, 0, 0, 0, 0)
    private val GY = intArrayOf(1, 1, -1, -1, 0, 0, 0, 0, 1, -1, 1, -1)

    /** Permutation table `perm[0..255]` (unsigned byte values `0..255`). */
    val perm: IntArray = buildPermutation()

    private fun buildPermutation(): IntArray {
        var state = (SEED xor LCG_MULTIPLIER) and LCG_MASK

        fun drawBits(bits: Int): Int {
            state = (state * LCG_MULTIPLIER + LCG_ADDEND) and LCG_MASK
            return (state ushr (48 - bits)).toInt()
        }

        fun drawInt(bound: Int): Int {
            if ((bound and (bound - 1)) == 0) {
                return ((bound.toLong() * drawBits(31).toLong()) ushr 31).toInt()
            }
            while (true) {
                val sample = drawBits(31)
                val rem = sample % bound
                if (sample - rem + (bound - 1) >= 0) return rem
            }
        }

        // Three discarded 53-bit uniform draws (6 LCG steps total; offsets stay 0.0)
        repeat(3) {
            drawBits(26)
            drawBits(27)
        }

        val table = IntArray(256) { it }
        for (i in 0 until 256) {
            val offset = drawInt(256 - i)
            val tmp = table[i]
            table[i] = table[i + offset]
            table[i + offset] = tmp
        }
        return table
    }

    fun getValue(x: Double, y: Double): Float {
        val s = (x + y) * F2
        val i = floor(x + s).toInt()
        val j = floor(y + s).toInt()
        val t = (i + j) * G2
        val x0 = x - (i - t)
        val y0 = y - (j - t)

        val i1: Int
        val j1: Int
        if (x0 > y0) {
            i1 = 1
            j1 = 0
        } else {
            i1 = 0
            j1 = 1
        }

        val x1 = x0 - i1 + G2
        val y1 = y0 - j1 + G2
        val x2 = x0 - 1.0 + 2.0 * G2
        val y2 = y0 - 1.0 + 2.0 * G2

        val gi0 = perm[(i + perm[j and 255]) and 255] % 12
        val gi1 = perm[(i + i1 + perm[(j + j1) and 255]) and 255] % 12
        val gi2 = perm[(i + 1 + perm[(j + 1) and 255]) and 255] % 12

        val n0 = corner(gi0, x0, y0)
        val n1 = corner(gi1, x1, y1)
        val n2 = corner(gi2, x2, y2)

        return (70.0 * (n0 + n1 + n2)).toFloat()
    }

    private fun corner(gi: Int, dx: Double, dy: Double): Double {
        val a = 0.5 - dx * dx - dy * dy
        if (a < 0.0) return 0.0
        val a2 = a * a
        return a2 * a2 * (GX[gi] * dx + GY[gi] * dy)
    }

    fun swampGrassColor(x: Int, z: Int): Int {
        val noise = getValue(x * FREQUENCY, z * FREQUENCY)
        return if (noise.toDouble() < SWAMP_THRESHOLD) SWAMP_COLD_COLOR else SWAMP_WARM_COLOR
    }
}
