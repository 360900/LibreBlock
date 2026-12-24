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

package org.libreblock.gui.rendering.gui.elements.input.button

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** A plain button is 20 high (ui/widgets statement 32), not as high as its label's line plus padding. */
@Test(groups = ["font", "gui"])
class ButtonElementTest {

    fun `default height`() {
        val button = ButtonElement(GuiRenderTestUtil.create(), "Done") {}
        assertEquals(button.size.y, 20.0f)
        assertEquals(button.size.x, button.textElement.size.x + 8.0f)
    }

    fun `height after a label change`() {
        val button = ButtonElement(GuiRenderTestUtil.create(), "Done") {}
        button.textElement.text = "Back to the Server List"
        assertEquals(button.size.y, 20.0f)
    }

    /** Records which background the last drawing asked for. */
    private class Recorded(gui: GUIRenderer) : AbstractButtonElement(gui, "") {
        var drawn = ""
        override val disabledAtlas: AtlasElement? get() = null.also { drawn = "disabled" }
        override val normalAtlas: AtlasElement? get() = null.also { drawn = "normal" }
        override val hoveredAtlas: AtlasElement? get() = null.also { drawn = "highlighted" }
        override fun submit() = Unit
    }

    /** The mouse rests on the button while Tab focuses another widget. */
    fun `a hovered button loses its highlight with the first Tab`() {
        val gui = GuiRenderTestUtil.create()
        val button = Recorded(gui)
        fun draw() = button.render(Vec2f(10, 10), GuiMeshCache(gui.context, gui.halfSize), null)

        gui.widgetInput.onMouseButton()
        button.onMouseEnter(Vec2f(1, 1), Vec2f(11, 11))
        draw()
        assertEquals(button.drawn, "highlighted")

        gui.widgetInput.onKeyEvent(WidgetKeys.fromKeyCode(KeyCodes.KEY_TAB), true, false)
        draw()
        assertEquals(button.drawn, "normal")

        gui.widgetInput.onMouseButton()
        draw()
        assertEquals(button.drawn, "highlighted")
    }
}
