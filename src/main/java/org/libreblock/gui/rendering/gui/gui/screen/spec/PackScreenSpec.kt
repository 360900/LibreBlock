/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import kotlin.math.max

/** Layout, hover controls and timing of the pack selection screen (spec ui/pack-selection). */
object PackScreenSpec {
    const val HEADER = 49
    const val FOOTER = 33
    const val TITLE_TOP = 4
    const val HINT_TOP = 17
    const val SEARCH_TOP = 30
    const val SEARCH_WIDTH = 200
    const val SEARCH_HEIGHT = 15
    const val SEARCH_LENGTH = 32
    const val FOOTER_ROW = 308
    const val DONE_OFFSET = 158
    const val BUTTON_BOTTOM = 26
    const val LIST_TOP = HEADER
    const val LIST_WIDTH = 200
    const val LIST_MARGIN = HEADER + FOOTER
    const val ROW_INSET = 2
    const val ROW_WIDTH = 196
    const val ROW_WIDTH_SCROLLING = 190
    const val TITLE_ROW = 13
    const val PACK_ROW = 36
    const val ICON = 32
    const val TEXT_LEFT = 34
    const val NAME_TOP = 1
    const val DESCRIPTION_TOP = 12
    const val DESCRIPTION_LINES = 2
    const val TEXT_WIDTH = 157
    const val TEXT_WIDTH_SCROLLING = 151
    const val BAR_LEFT = 194
    const val WHEEL_STEP = 18
    const val INCOMPATIBLE_FILL = 0xFF770000.toInt()
    const val CONTROLS_DIM = 0xA0909090.toInt()
    const val DESCRIPTION_COLOR = 0xFF808080.toInt()
    const val COUNTDOWN = 20
    const val HIGHLIGHTED = "_highlighted"
    const val ALERT_TITLE = 70
    const val ALERT_MESSAGE = 90
    const val WARNING_GAP = 10
    const val WARNING_BUTTON = 120
    const val WARNING_BUTTON_GAP = 5
    const val WARNING_ROW = 3 * WARNING_BUTTON + 2 * WARNING_BUTTON_GAP

    private fun half(value: Int) = (value * 0.5f).toInt()

    class Header(val title: Point, val hint: Point, val search: Point)

    /** Statement 4: the header stack is never placed at a negative x. */
    fun header(width: Int, titleWidth: Int, hintWidth: Int): Header {
        val stack = maxOf(titleWidth, hintWidth, SEARCH_WIDTH)
        val left = half(max(width, stack) - stack)
        return Header(Point(left + half(stack - titleWidth), TITLE_TOP), Point(left + half(stack - hintWidth), HINT_TOP), Point(left + half(stack - SEARCH_WIDTH), SEARCH_TOP))
    }

    fun folder(width: Int, height: Int) = Point(half(max(width, FOOTER_ROW) - FOOTER_ROW), height - BUTTON_BOTTOM)

    fun done(width: Int, height: Int) = Point(folder(width, height).x + DONE_OFFSET, height - BUTTON_BOTTOM)

    fun availableLeft(width: Int) = width / 2 - 215

    fun selectedLeft(width: Int) = width / 2 + 15

    fun listHeight(height: Int) = height - LIST_MARGIN

    fun content(packs: Int) = 17 + PACK_ROW * packs

    fun maxScroll(packs: Int, height: Int) = max(0, content(packs) - listHeight(height))

    /** Statement 23: the maximum scroll of the content up to and including pack row [index]. */
    fun partialMax(index: Int, height: Int) = maxScroll(index + 1, height)

    fun wheel(scroll: Double, amount: Double, max: Int) = (scroll - amount * WHEEL_STEP).coerceIn(0.0, max.toDouble())

    /** Statement 32: the Back button of the rejected files alert. */
    fun alertButton(width: Int, height: Int, lines: Int) = Point((width - ScreenSpec.BUTTON_WIDTH) / 2, (ALERT_MESSAGE + ScreenSpec.FONT_HEIGHT * lines + 12).coerceAtLeast(height / 6 + 96).coerceAtMost(height - 24))

    class Warning(val column: Point, val title: Point, val message: Point, val buttons: List<Point>)

    /** Statement 34: the column of the symlink warning screen. */
    fun warning(width: Int, height: Int, titleWidth: Int, messageWidth: Int, lines: Int): Warning {
        val columnWidth = maxOf(titleWidth, messageWidth, WARNING_ROW)
        val columnHeight = ScreenSpec.FONT_HEIGHT + WARNING_GAP + ScreenSpec.FONT_HEIGHT * lines + WARNING_GAP + ScreenSpec.BUTTON_HEIGHT
        val left = half(width - columnWidth)
        val top = half(height - columnHeight)
        val message = top + ScreenSpec.FONT_HEIGHT + WARNING_GAP
        val row = left + half(columnWidth - WARNING_ROW)
        val buttons = message + ScreenSpec.FONT_HEIGHT * lines + WARNING_GAP
        return Warning(Point(left, top), Point(left + half(columnWidth - titleWidth), top), Point(left + half(columnWidth - messageWidth), message), List(3) { Point(row + it * (WARNING_BUTTON + WARNING_BUTTON_GAP), buttons) })
    }

    /** The hover controls and their zones over the icon (statement 16); (px, py) is the truncated pointer relative to the icon. */
    enum class Controls {
        SELECT,
        UNSELECT,
        MOVE_UP,
        MOVE_DOWN,
        ;

        fun inZone(px: Int, py: Int) = when (this) {
            SELECT -> px in 0 until ICON && py in 0 until ICON
            UNSELECT -> px in 0 until ICON / 2 && py in 0 until ICON
            MOVE_UP -> px in ICON / 2 until ICON && py in 0 until ICON / 2
            MOVE_DOWN -> px in ICON / 2 until ICON && py in ICON / 2 until ICON
        }

        val path = "transferable_list/" + name.lowercase()

        fun sprite(px: Int, py: Int) = path + if (inZone(px, py)) HIGHLIGHTED else ""
    }

    /** The controls a row shows, in draw order (statements 16 and 17). */
    fun controls(selected: Boolean, required: Boolean, up: Boolean, down: Boolean): List<Controls> {
        if (!selected) return listOf(Controls.SELECT)
        return listOfNotNull(Controls.UNSELECT.takeIf { !required }, Controls.MOVE_UP.takeIf { up }, Controls.MOVE_DOWN.takeIf { down })
    }

    /** Statement 36: the refresh countdown, ticked while the pack screen is current. */
    class Countdown {
        var value = 0

        /** True when a refresh is due on this tick. */
        fun tick(event: Boolean): Boolean {
            if (event) value = COUNTDOWN
            if (value <= 0) return false
            return --value == 0
        }
    }
}
