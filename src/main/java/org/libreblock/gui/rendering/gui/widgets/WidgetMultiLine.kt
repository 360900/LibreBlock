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

package org.libreblock.gui.rendering.gui.widgets

import kotlin.math.max

object MultiLineEditModel {
    const val PADDING = 4
    const val WHEEL_STEP = 4
    const val LINE_BIAS = 2
    const val CURSOR_COLOR = 0xFFD0D0D0.toInt()

    /** Highlights (line, left, right) of the selection [start] to [end]: from its start to its end on each line, or to [boxRight] while it continues on later lines; [width] measures a range of the text. */
    fun selectionSpans(lines: List<TextLine>, start: Int, end: Int, textLeft: Int, boxRight: Int, width: (Int, Int) -> Int): List<Triple<Int, Int, Int>> {
        val spans: MutableList<Triple<Int, Int, Int>> = mutableListOf()
        if (start >= end) return spans
        for ((index, line) in lines.withIndex()) {
            if (end < line.begin) break
            if (start > line.end) continue
            val left = textLeft + width(line.begin, max(start, line.begin))
            val right = if (end > line.end) boxRight else textLeft + width(line.begin, end)
            if (right > left) spans += Triple(index, left, right)
        }
        return spans
    }
}
