/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.primitive

import de.bixilon.kutil.math.MathConstants.PIf
import de.bixilon.kutil.math.Trigonometry
import kotlin.math.abs

object FloatUtil {
    const val DEFAULT_MARGIN = 0.00001f

    fun Any?.toFloat() = when (this) {
            is Float -> this
            is Number -> this.toFloat()
            is String -> java.lang.Float.parseFloat(this)
            else -> throw IllegalArgumentException("Unknown float value: $this")
    }

    fun Float.matches(other: Float, margin: Float = DEFAULT_MARGIN): Boolean {
        val diff = other - this
        if (abs(diff) < margin) {
            // fine, is in expected range
            return true
        }
        return false
    }

    val Float.sin get() = Trigonometry.sin(this)
    val Float.cos get() = Trigonometry.cos(this)

    val Float.rad get() = this * (PIf / 180.0f)
    val Float.deg get() = this * (180.0f / PIf)
}
