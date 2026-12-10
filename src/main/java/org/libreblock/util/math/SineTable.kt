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

import kotlin.math.floor
import kotlin.math.sin

/** The game's 65536-entry sine table (block/entities, Sine table). */
object SineTable {
    private const val SCALE = 10430.378350470453
    private const val MASK = 0xFFFF
    private const val NAN = Double.NaN

    private val TABLE = FloatArray(0x10000) { kotlin.math.sin(it / SCALE).toFloat() }
        .apply {
            this[0] = 0.0f
            this[16384] = 1.0f
            this[32768] = 0.0f
            this[49152] = -1.0f
        }

    private fun index(value: Double): Int = when {
        value.isNaN() -> 0
        value >= Long.MAX_VALUE.toDouble() -> MASK
        value <= Long.MIN_VALUE.toDouble() -> 0
        else -> (value.toLong() and MASK.toLong()).toInt()
    }

    fun sin(value: Double): Float {
        if (value.isNaN()) return -0.0f
        if (value < 0) return -sin(-value)
        return TABLE[index(floor(value * SCALE + 0.5))]
    }

    fun cos(value: Double): Float {
        if (value.isNaN()) return 0.0f
        return cosScaled(kotlin.math.abs(value) * SCALE)
    }

    fun cosScaled(scaledProduct: Double): Float {
        if (scaledProduct.isNaN()) return 0.0f
        val shifted = scaledProduct + 16384.0
        val index = index(floor(shifted + 0.5))
        return TABLE[index]
    }
}
