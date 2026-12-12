/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.advancements

import kotlin.math.abs
import kotlin.math.floor

/** Hover box metrics and layout of an advancement widget (spec ui/advancements-stats statements 25 and 26). */
object AdvancementHover {
    const val TITLE_WRAP = 163
    private val MARGINS = intArrayOf(0, 10, -10, 25, -25)

    fun titleWidth(lines: List<Int>) = maxOf(lines.maxOrNull() ?: 0, 80)

    fun progressWidth(groups: Int, width: () -> Int) = if (groups <= 1) 0 else width() + 8

    fun preferredWidth(titleWidth: Int, progressWidth: Int) = 29 + titleWidth + progressWidth

    /** Wraps the description at the preferred width and the margins around it, keeping the split closest to [preferred]. */
    fun <T> splitDescription(preferred: Int, split: (Int) -> List<T>, width: (T) -> Float): List<T> {
        var best: List<T>? = null
        var bestDistance = Float.MAX_VALUE
        for (margin in MARGINS) {
            val lines = split(preferred - margin)
            val distance = abs((lines.maxOfOrNull(width) ?: 0.0f) - preferred)
            if (distance <= 10.0f) return lines
            if (distance < bestDistance) {
                best = lines
                bestDistance = distance
            }
        }
        return best ?: split(preferred)
    }

    fun boxWidth(preferred: Int, descriptionWidths: List<Int>) = maxOf(preferred, descriptionWidths.maxOrNull() ?: 0) + 8

    /** Title bar split: [first] pixels in the left half, which states the halves and the icon frame use. */
    data class Bar(val first: Int, val left: Boolean, val right: Boolean, val frame: Boolean)

    fun bar(amount: Float, boxWidth: Int): Bar {
        val raw = floor(amount * boxWidth).toInt()
        return when {
            amount >= 1.0f -> Bar(boxWidth / 2, left = true, right = true, frame = true)
            raw < 2 -> Bar(boxWidth / 2, left = false, right = false, frame = false)
            raw > boxWidth - 2 -> Bar(boxWidth / 2, left = true, right = true, frame = false)
            else -> Bar(raw, left = true, right = false, frame = false)
        }
    }

    /** Hover box of a widget at (x, y) in viewport coordinates scrolled by (sx, sy); [windowLeft] is the window's left edge. */
    class Box(guiWidth: Int, windowLeft: Int, val sx: Int, val sy: Int, val x: Int, val y: Int, val width: Int, titleLines: Int, descriptionLines: Int) {
        val barHeight = 9 * titleLines + 17
        val barTop = sy + y + (26 - barHeight) / 2
        val barBottom = barTop + barHeight
        val descriptionTextHeight = descriptionLines * 9
        val descriptionHeight = 6 + descriptionTextHeight
        val left = windowLeft + sx + x + width + 26 >= guiWidth
        val above = barBottom + descriptionHeight >= AdvancementTab.HEIGHT
        val boxLeft = if (left) sx + x - width + 32 else sx + x
        val titleBoxTop = if (above) barTop - descriptionHeight else barTop
        val titleBoxHeight = barHeight + descriptionHeight
        val textY = barTop + 9
        val titleX = if (left) boxLeft + 5 else sx + x + 32
        val descriptionX = boxLeft + 5
        val descriptionY = if (above) barTop - descriptionTextHeight + 1 else barBottom

        fun progressX(progressWidth: Int) = if (left) sx + x - progressWidth else sx + x + width - progressWidth - 5
    }
}
