/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.recipes.book

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sin

/** Recipe book geometry (rule 16 and inventory/containers Recipe book rules 2 to 8), in GUI pixels. */
object RecipeBookLayout {
    const val WIDTH = 147
    const val HEIGHT = 166
    const val WIDE_THRESHOLD = 379
    const val WIDE_OFFSET = 86
    const val TAB_PITCH = 27
    const val PER_PAGE = 20
    const val BUTTON = 25
    const val SQUEEZE = 15.0f

    fun wide(screenWidth: Int) = screenWidth >= WIDE_THRESHOLD

    fun panelX(screenWidth: Int) = (screenWidth - WIDTH) / 2 - if (wide(screenWidth)) WIDE_OFFSET else 0
    fun panelY(screenHeight: Int) = (screenHeight - HEIGHT) / 2

    /** The container image's left edge (inventory/containers Common screen geometry rule 3). */
    fun imageLeft(screenWidth: Int, imageWidth: Int, shifted: Boolean) = if (shifted) 177 + (screenWidth - imageWidth - 200) / 2 else (screenWidth - imageWidth) / 2

    fun tabX(panelX: Int) = panelX - 30
    fun tabY(panelY: Int, index: Int) = panelY + 3 + TAB_PITCH * index

    fun gridX(panelX: Int) = panelX + 11
    fun gridY(panelY: Int) = panelY + 31

    fun pages(collections: Int) = (collections + PER_PAGE - 1) / PER_PAGE

    fun pageNumberX(gridX: Int, textWidth: Int) = gridX + (125 - textWidth) / 2

    /** Scale of a squeezing tab or button at remaining time [t]. */
    fun squeeze(t: Float) = 1.0f + 0.1f * sin(t / SQUEEZE * Math.PI.toFloat())

    /** Overlay placement for [count] entries opened from the button at ([x], [y]): x, y, columns, rows. */
    fun overlay(x: Int, y: Int, gridX: Int, gridY: Int, count: Int): IntArray {
        val columns = if (count <= 16) 4 else 5
        val rows = ceil(count / columns.toFloat()).toInt()
        val centerX = gridX + 62
        val centerY = gridY + 63
        val width = minOf(count, columns) * BUTTON
        var x = x
        var y = y
        if (x + width > centerX + 50) x -= BUTTON * ((x + width - centerX - 50) / BUTTON.toFloat()).toInt()
        if (y + rows * BUTTON > centerY + 50) y -= BUTTON * ceil((y + rows * BUTTON - centerY - 50) / BUTTON.toFloat()).toInt()
        if (y < centerY - 100) y += BUTTON * floor((centerY - 100 - y) / BUTTON.toFloat()).toInt()
        return intArrayOf(x, y, columns, rows)
    }

    /** Centre of miniature cell [cell] (3 columns) relative to its overlay button (rule 28). */
    fun miniature(cell: Int) = Pair(2 + 3 + 7 * (cell % 3), 2 + 3 + 7 * (cell / 3))

    /** Toast pair index for visible time [time] ms, [count] pairs and notification time [multiplier] (rule 31). */
    fun toastPair(time: Long, count: Int, multiplier: Double): Int {
        if (count <= 0) return 0
        return (floor(time / maxOf(1.0, 5000.0 * multiplier / count)) % count).toInt()
    }
}
