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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point

/** Sign editing and book layouts (spec ui/screens statements 59 to 64). */
object BookSignSpec {
    const val SIGN_MAX_CHARS = 384
    val WOODS = listOf("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "pale_oak", "mangrove", "cherry", "bamboo", "crimson", "warped", "poplar")

    fun lineHeight(hanging: Boolean) = if (hanging) 9 else 10
    fun lineMax(hanging: Boolean) = if (hanging) 60 else 90
    fun boxWidth(textWidth: Int, hanging: Boolean, width: Int) = maxOf(textWidth, lineMax(hanging)).coerceAtMost(width)
    fun signTop(height: Int, hanging: Boolean) = height / 2 - 4 * lineHeight(hanging) / 2 - if (hanging) 22 else 26

    /** Wood type of a sign block id path, as oak for oak_wall_hanging_sign. */
    fun wood(path: String) = WOODS.sortedByDescending { it.length }.firstOrNull { path.startsWith(it + "_") } ?: "oak"

    fun signTexture(wood: String, hanging: Boolean) = if (hanging) "textures/gui/hanging_signs/$wood" else "textures/gui/signs/$wood"

    data class Image(val x: Float, val y: Float, val width: Float, val height: Float, val v: Float)

    /** The sign picture (statement 60): translated to the screen centre and scaled. */
    fun signImage(width: Int, height: Int, hanging: Boolean, wall: Boolean): Image {
        val cx = width / 2.0f
        val cy = height / 2.0f
        if (hanging) return Image(cx - 8 * 4.5f, cy - 16 * 4.5f, 16 * 4.5f, 16 * 4.5f, 1.0f)
        val h = if (wall) 12 else 26
        return Image(cx - 12 * 3.9f, cy - 13 * 3.9f, 24 * 3.9f, h * 3.9f, h / 26.0f)
    }

    const val BOOK_SIZE = 192
    const val TEXT_WIDTH = 114
    const val LINES = 14
    const val PAGE_CHARS = 1024
    const val PAGES = 100
    const val TITLE_CHARS = 15
    const val PAGE_BUTTON_WIDTH = 23
    const val PAGE_BUTTON_HEIGHT = 13

    fun bookLeft(width: Int) = (width - BOOK_SIZE) / 2
    fun indicatorRight(width: Int) = bookLeft(width) + 148
    const val INDICATOR_Y = 18
    fun textX(width: Int) = bookLeft(width) + 36
    fun lineY(line: Int) = 32 + 9 * line
    fun next(width: Int) = Point(bookLeft(width) + 116, 159)
    fun previous(width: Int) = Point(bookLeft(width) + 43, 159)
    fun readingDone(width: Int) = Point((width - 200) / 2, 196)
    fun editField(width: Int) = Point((width - TEXT_WIDTH) / 2 - 8, 28)
    fun sign(width: Int) = Point(width / 2 - 100, 196)
    fun editDone(width: Int) = Point(width / 2 + 2, 196)
    fun titleBox(width: Int) = Point((width - TEXT_WIDTH) / 2 - 3, 50)

    /** Visibility of the page buttons (statement 62): (previous, next). */
    fun pageButtons(page: Int, pages: Int) = Pair(page > 0, page < pages - 1)

    /** Whether Next shows while editing (statement 63). */
    fun editNext(page: Int) = page < PAGES - 1

    /** Pages after Done: trailing empty pages removed (statement 63). */
    fun trimPages(pages: List<String>) = pages.dropLastWhile { it.isEmpty() }
}
