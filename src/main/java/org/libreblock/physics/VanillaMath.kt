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
import org.libreblock.util.math.SineTable

object VanillaMath {
    const val DEGREES_TO_RADIANS = 0.017453292f
    const val PI = 3.1415927f
    const val TWO_PI = (Math.PI * 2.0).toFloat()
    const val QUARTER_PI = (Math.PI / 4.0).toFloat()
    const val EIGHTH_PI = (Math.PI / 8.0).toFloat()

    fun sin(radians: Float): Float = SineTable.sin(radians.toDouble())

    fun cos(radians: Float): Float = SineTable.cos(radians.toDouble())

    /** [degrees] in -180 (inclusive) to 180 (exclusive). */
    fun wrapDegrees(degrees: Float): Float {
        var wrapped = degrees % 360.0f
        if (wrapped >= 180.0f) wrapped -= 360.0f
        if (wrapped < -180.0f) wrapped += 360.0f
        return wrapped
    }

    fun wrapDegrees(degrees: Double): Double {
        var wrapped = degrees % 360.0
        if (wrapped >= 180.0) wrapped -= 360.0
        if (wrapped < -180.0) wrapped += 360.0
        return wrapped
    }

    val Float.yawRad: Float get() = this * DEGREES_TO_RADIANS

    fun MVec3d.vanillaNormalizeAssign() {
        val length = this.length()
        x /= length
        y /= length
        z /= length
    }
}
