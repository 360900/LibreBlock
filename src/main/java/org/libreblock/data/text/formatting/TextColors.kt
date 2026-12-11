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
package org.libreblock.data.text.formatting

import org.libreblock.data.text.formatting.color.RGBAColor

/** Effective text and shadow colors of a style, as 32-bit ARGB. */
object TextColors {
    private const val SHADOW_SCALE = 0.25f

    /** The draw color's alpha with the style's RGB, or the draw color when the style has no color. */
    fun text(draw: Int, color: Int?): Int = if (color == null) draw else (draw and 0xFF000000.toInt()) or (color and 0xFFFFFF)

    /** The shadow color, 0 meaning no shadow. */
    fun shadow(text: Int, shadowColor: Int?, dropShadow: Boolean): Int {
        val alpha = text ushr 24
        if (shadowColor != null) {
            if (alpha == 0xFF) return shadowColor
            val shadowAlpha = kotlin.math.floor((alpha / 255.0f) * ((shadowColor ushr 24) / 255.0f) * 255.0f).toInt()
            return (shadowAlpha shl 24) or (shadowColor and 0xFFFFFF)
        }
        if (!dropShadow) return 0
        return (alpha shl 24) or (scale(text ushr 16) shl 16) or (scale(text ushr 8) shl 8) or scale(text)
    }

    private fun scale(channel: Int) = ((channel and 0xFF) * SHADOW_SCALE).toInt()

    fun Int.argbToRGBA() = RGBAColor((this shl 8) or (this ushr 24))
}
