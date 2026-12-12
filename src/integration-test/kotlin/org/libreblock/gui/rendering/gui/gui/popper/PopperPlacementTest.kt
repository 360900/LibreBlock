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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["gui"])
class PopperPlacementTest {
    private val gui = GuiRenderTestUtil.create(Vec2f(400, 300))

    private fun TextPopper.width() = size.x.toInt()
    private fun TextPopper.height() = size.y.toInt()

    fun `beside the cursor at the top right edge`() {
        val popper = TextPopper(gui, Vec2f(390, 5), "Tooltip")
        assertEquals(popper.layoutOffset, Vec2f(390 - 12 - popper.width(), -7))
    }

    fun `beside the cursor at the bottom edge`() {
        val popper = TextPopper(gui, Vec2f(100, 295), "Tool\ntip")
        assertEquals(popper.layoutOffset, Vec2f(112, 300 - popper.height() - 3))
    }

    fun `widget tooltip at the top edge goes below the widget`() {
        val popper = TextPopper(gui, Vec2f(120, 10), "Tooltip", widget = Rect(100, 0, 60, 24))
        val y0 = 13
        val k = Math.round(21.0f + (13.0f / 24.0f) * (5.0f - 21.0f))
        assertEquals(popper.layoutOffset, Vec2f(132, y0 + k))
    }

    fun `widget tooltip at the bottom edge goes above the widget`() {
        val popper = TextPopper(gui, Vec2f(120, 285), "Tooltip", widget = Rect(100, 280, 150, 20))
        val padded = popper.height() + 6
        val k = Math.round(17.0f + (12.0f / 20.0f) * (5.0f - 17.0f))
        assertEquals(popper.layoutOffset, Vec2f(132, 288 - padded - k))
    }

    /** ui/widgets statements 97 and 98: each line is 10 high and the content 2 lower than their sum; the language icon of the title screen at GUI scale 2. */
    fun `tooltip content is ten per line less two`() {
        assertEquals(TextPopper(gui, Vec2f(100, 100), "Tooltip").size.y, 8.0f)
        assertEquals(TextPopper(gui, Vec2f(100, 100), "Tool\ntip").size.y, 18.0f)
        val icon = TextPopper(GuiRenderTestUtil.create(Vec2f(427, 240)), Vec2f(213, 189), "Tool\ntip", widget = Rect(204, 180, 20, 20))
        assertEquals(icon.size.y, 18.0f)
        assertEquals(icon.layoutOffset, Vec2f(225, 156))
    }

    fun `follows the mouse`() {
        val popper = TextPopper(gui, Vec2f(100, 100), "Tooltip")
        popper.position = Vec2f(390, 5)
        assertEquals(popper.layoutOffset, Vec2f(390 - 12 - popper.width(), -7))
    }
}
