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

package org.libreblock.gui.rendering.particle

import kotlin.math.floor

/** The game table sine of spec `rendering/particles`, Data and identifiers, Trigonometry. */
object ParticleMath {
    private const val SCALE = 10430.378350470453
    private val TABLE = FloatArray(65536) { kotlin.math.sin(it / SCALE).toFloat() }.apply {
        this[0] = 0.0f
        this[16384] = 1.0f
        this[32768] = 0.0f
        this[49152] = -1.0f
    }

    private fun lookup(x: Double, offset: Int): Float = TABLE[((floor(x * SCALE + 0.5).toLong() + offset) and 0xFFFF).toInt()]

    fun sin(x: Float): Float = if (x < 0.0f) -lookup(-x.toDouble(), 0) else lookup(x.toDouble(), 0)

    fun cos(x: Float): Float = lookup(kotlin.math.abs(x.toDouble()), 16384)
}
