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

package org.libreblock.gui.rendering.gui.elements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Button and checkbox sizes (ui/widgets statements 32 and 38). */
@Test(groups = ["gui"])
class WidgetSizeTest {

    fun `a button made with an empty label is as high as a labelled one`() {
        val gui = GuiRenderTestUtil.create()
        val labelled = ButtonElement(gui, "Muted") {}
        val empty = ButtonElement(gui, "") {}
        assertEquals(empty.size.y, labelled.size.y)
        empty.textElement.text = "Muted"
        assertEquals(empty.size.y, labelled.size.y)
    }

    fun `a checkbox is the 17 high box followed by its label 4 pixels right of it`() {
        val gui = GuiRenderTestUtil.create()
        val label = TextElement(gui, "I understand the risks", background = null)
        val checkbox = SwitchElement(gui, "I understand the risks", parent = null) {}
        assertEquals(checkbox.size, Vec2f(17.0f + 4.0f + label.size.x, 17.0f))
    }
}
