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

package org.libreblock.gui.rendering.gui.gui.screen.menu.session

import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.widgets.CheckboxLayout

/** The centred column of the safety warning and the code of conduct: title, scrolling text box, checkbox and a row of two buttons. */
object WarningColumn {
    /** What the text box leaves free of the screen's width and height. */
    const val SPACE = 100
    private const val GAP = 8
    private const val PADDING = 12
    private const val BUTTONS = 2 * ScreenSpec.BUTTON_WIDTH + GAP

    /** The column's height without the text box. */
    private const val HEIGHT = ScreenSpec.FONT_HEIGHT + 2 * PADDING + CheckboxLayout.BOX + ScreenSpec.BUTTON_HEIGHT + 3 * GAP

    fun place(width: Int, height: Int, message: Element, check: Element) = place(width, height, message.size.y.toInt(), check.size.x.toInt())

    /** The corners of the rows for a text box [box] high and a checkbox [check] wide. */
    fun place(width: Int, height: Int, box: Int, check: Int): List<ScreenSpec.Point> {
        val top = (height - box - HEIGHT) / 2
        val message = top + ScreenSpec.FONT_HEIGHT + GAP + PADDING
        val row = message + box + PADDING + GAP
        return listOf(
            ScreenSpec.Point(0, top),
            ScreenSpec.Point(SPACE / 2, message),
            ScreenSpec.Point((width - check) / 2, row),
            ScreenSpec.Point((width - BUTTONS) / 2, row + CheckboxLayout.BOX + GAP),
        )
    }
}
