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

package org.libreblock.gui.rendering.gui.gui.popper

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.container.Draw
import kotlin.test.assertEquals

/** ui/widgets statement 99: a popup tooltip draws the background, then the frame, 12 pixels around its content. */
class PopperTooltipTest {

    @Test
    fun `background then frame around the content`() {
        assertEquals(
            listOf(Draw.Sprite("tooltip/background", -12, -12, 104, 42), Draw.Sprite("tooltip/frame", -12, -12, 104, 42)),
            Popper.tooltip(Popper.DEFAULT_SPRITES, 80, 18) { true },
        )
    }

    @Test
    fun `a style without loaded sprites falls back to the default ones`() {
        val style = Pair("tooltip/test_background", "tooltip/test_frame")
        assertEquals(listOf("tooltip/test_background", "tooltip/test_frame"), Popper.tooltip(style, 8, 8) { true }.map { it.path })
        assertEquals(listOf("tooltip/background", "tooltip/frame"), Popper.tooltip(style, 8, 8) { it.startsWith("tooltip/frame") || it == "tooltip/background" }.map { it.path })
    }
}
