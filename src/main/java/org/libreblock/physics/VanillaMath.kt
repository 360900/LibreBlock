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

package org.libreblock.physics

import de.bixilon.kmath.vec.vec3.d.MVec3d
import kotlin.math.abs
import kotlin.math.floor

object VanillaMath {
    const val DEGREES_TO_RADIANS = 0.017453292f
    const val PI = 3.1415927f
    const val TWO_PI = (Math.PI * 2.0).toFloat()
    const val QUARTER_PI = (Math.PI / 4.0).toFloat()
    const val EIGHTH_PI = (Math.PI / 8.0).toFloat()
    private const val SCALE = 10430.378350470453
    private val SIN = FloatArray(65536) { kotlin.math.sin(it / SCALE).toFloat() }

    private fun index(value: Double) = (floor(value).toLong() and 0xFFFF).toInt()

    fun sin(radians: Float): Float = if (radians >= 0.0f) SIN[index(radians * SCALE + 0.5)] else -SIN[index(-radians * SCALE + 0.5)]

    fun cos(radians: Float): Float = SIN[index(abs(radians) * SCALE + 16384 + 0.5)]

    val Float.yawRad: Float get() = this * DEGREES_TO_RADIANS

    fun MVec3d.vanillaNormalizeAssign() {
        val length = this.length()
        x /= length
        y /= length
        z /= length
    }
}
