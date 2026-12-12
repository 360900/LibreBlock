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

package org.libreblock.gui.rendering.gui.gui.screen.spec

/** List scrolling on relayout and the language list's opening scroll (spec ui/gaps A5, A5a and A7). */
object ScreenRelayout {
    const val FIRST_OFFSET = 2
    const val PADDING = 4
    const val MARGIN = 2
    const val LANGUAGE_ROW = 18
    const val LANGUAGE_HEADER = 36
    const val LANGUAGE_FOOTER = 53
    private const val LANGUAGE_CONSTRUCTION = 86

    fun maxScroll(content: Int, height: Int) = maxOf(0, content + PADDING - height)

    /** A5a: scrolls the entry whose top sits [before] pixels below the first entry into the list from [top] to [bottom]; the result is clamped to `0..max`. */
    fun scrollIntoView(scroll: Double, top: Int, bottom: Int, before: Int, height: Int, max: Int): Double {
        var result = scroll
        val above = top + FIRST_OFFSET - result.toInt() + before - top - MARGIN
        if (above < 0) result = (result + above).coerceIn(0.0, max.toDouble())
        val entry = top + FIRST_OFFSET - result.toInt() + before
        val below = bottom - entry - height - MARGIN
        if (below < 0) result = (result - below).coerceIn(0.0, max.toDouble())
        return result
    }

    /** A5: the scroll after a list of [heights] got [top] and [height], scrolling the [selected] entry into view, then clamping. */
    fun resize(scroll: Double, top: Int, height: Int, heights: List<Int>, selected: Int?): Double {
        val max = maxScroll(heights.sum(), height)
        var result = scroll
        if (selected != null && selected in heights.indices) result = scrollIntoView(result, top, top + height, heights.subList(0, selected).sum(), heights[selected], max)
        return result.coerceIn(0.0, max.toDouble())
    }

    /** A7: the centring scroll of the language list built on a GUI [guiHeight] high, the current language being entry [index] of [count]. */
    fun languageCentre(guiHeight: Int, index: Int, count: Int): Double {
        val height = guiHeight - LANGUAGE_CONSTRUCTION
        val centre = LANGUAGE_ROW * index + LANGUAGE_ROW / 2
        return (centre - height / 2.0).coerceIn(0.0, maxScroll(LANGUAGE_ROW * count, height).toDouble())
    }

    fun languageListHeight(guiHeight: Int) = guiHeight - LANGUAGE_HEADER - LANGUAGE_FOOTER

    /** A7: the language list's scroll once opened: the centring scroll after the first layout's resize step; [index] is null without a current language. */
    fun languageOpen(guiHeight: Int, index: Int?, count: Int): Double {
        val centre = if (index == null) 0.0 else languageCentre(guiHeight, index, count)
        return resize(centre, LANGUAGE_HEADER, languageListHeight(guiHeight), List(count) { LANGUAGE_ROW }, index)
    }
}
