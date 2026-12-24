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

package org.libreblock.data.world.environment

import kotlin.math.floor

/** A single-precision color with channels in 0 to 1 (rendering/sky, rule 4). */
data class EnvColor(val r: Float, val g: Float, val b: Float, val a: Float = 1.0f) {

    fun lerp(t: Float, to: EnvColor) = EnvColor(r + t * (to.r - r), g + t * (to.g - g), b + t * (to.b - b), a + t * (to.a - a))

    fun lerpRgb(t: Float, to: EnvColor) = EnvColor(r + t * (to.r - r), g + t * (to.g - g), b + t * (to.b - b), a)

    operator fun times(other: EnvColor) = EnvColor(r * other.r, g * other.g, b * other.b, a * other.a)

    fun scale(red: Float, green: Float, blue: Float) = EnvColor(r * red, g * green, b * blue, a)

    fun blendToGray(brightness: Float, factor: Float): EnvColor {
        val gray = ((0.3f * r + 0.59f * g + 0.11f * b) * brightness).coerceIn(0.0f, 1.0f)
        return lerpRgb(factor, EnvColor(gray, gray, gray, a))
    }

    fun clamp() = EnvColor(r.coerceIn(0.0f, 1.0f), g.coerceIn(0.0f, 1.0f), b.coerceIn(0.0f, 1.0f), a.coerceIn(0.0f, 1.0f))

    fun max(other: EnvColor) = EnvColor(maxOf(r, other.r), maxOf(g, other.g), maxOf(b, other.b), maxOf(a, other.a))

    fun rgb(): Int = (byte(r) shl 16) or (byte(g) shl 8) or byte(b)

    fun argb(): Int = (byte(a) shl 24) or rgb()

    companion object {
        val BLACK = EnvColor(0.0f, 0.0f, 0.0f)
        val WHITE = EnvColor(1.0f, 1.0f, 1.0f)
        val TRANSPARENT = EnvColor(0.0f, 0.0f, 0.0f, 0.0f)

        private fun byte(value: Float) = Math.round(value.coerceIn(0.0f, 1.0f) * 255.0f) // a NaN weather level makes NaN colors: 0

        fun rgb(rgb: Int) = EnvColor(((rgb shr 16) and 0xFF) / 255.0f, ((rgb shr 8) and 0xFF) / 255.0f, (rgb and 0xFF) / 255.0f)

        fun argb(argb: Int) = rgb(argb).copy(a = ((argb ushr 24) and 0xFF) / 255.0f)

        /** Integer color lerp: the floor of alpha times the difference is added to the first color. */
        fun lerpInt(alpha: Float, from: Int, to: Int): Int {
            var result = 0
            for (shift in intArrayOf(24, 16, 8, 0)) {
                val a = (from ushr shift) and 0xFF
                val b = (to ushr shift) and 0xFF
                result = result or (((a + floor(alpha * (b - a)).toInt()) and 0xFF) shl shift)
            }
            return result
        }
    }
}
