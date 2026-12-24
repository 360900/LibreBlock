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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Which of several overlapping widgets of a screen takes the pointer */
@Test(groups = ["gui"])
class SpecScreenHitTest {

    /** [first] covers (10, 10) to (110, 30), [second], added later, (60, 20) to (160, 40). */
    private class Overlapping(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
        val clicks: MutableList<String> = ArrayList()
        val first = button("first", 100, 20) { clicks += "first" }
        val second = button("second", 100, 20) { clicks += "second" }
        var firstVisible = true
        var firstClip: Rect? = null

        override fun layout(width: Int, height: Int) {
            move(first, 10, 10, firstVisible, firstClip)
            move(second, 60, 20)
        }

        fun press() = onMouseAction(OVERLAP, MouseButtons.LEFT, MouseActions.PRESS, 1)
    }

    private fun screen() = Overlapping(GuiRenderTestUtil.create(createSession())).apply { forceSilentApply() }

    fun `the widget added first takes the pointer where two overlap`() {
        val screen = screen()
        val (element, offset) = screen.getAt(OVERLAP)!!
        assertSame(element, screen.first)
        assertEquals(offset, Vec2f(60.0f, 15.0f))
        assertSame(screen.getAt(Vec2f(70.0f, 35.0f))!!.first, screen.second)
        assertTrue(screen.press())
        assertEquals(screen.clicks, listOf("first"))
        assertSame(screen.focusedElement, screen.first)
    }

    private class Field(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
        val field = add(TextInputElement(guiRenderer).apply { size = Vec2f(100, 20) })

        override fun layout(width: Int, height: Int) = move(field, 10, 10)
    }

    fun `a text field withdraws its pointer shape when another screen covers or replaces its own`() {
        val renderer = GuiRenderTestUtil.create(createSession())
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        for (leave in listOf(Field::onHide, Field::onOpen)) {
            val screen = Field(renderer).apply { forceSilentApply() }
            screen.focus(screen.field)
            renderer.updateCursor()
            assertSame(renderer.context.window.cursorShape, CursorShapes.IBEAM)
            leave(screen)
            screen.onMouseLeave()
            renderer.updateCursor()
            assertSame(renderer.context.window.cursorShape, CursorShapes.ARROW)
        }
    }

    fun `a disabled widget still shadows the later one`() {
        val screen = screen()
        screen.first.disabled = true
        assertFalse(screen.press())
        assertEquals(screen.clicks, emptyList<String>())
        assertNull(screen.focusedElement)
    }

    fun `a hidden or clipped widget lets the pointer through`() {
        val screen = screen()
        screen.firstVisible = false
        screen.forceSilentApply()
        assertSame(screen.getAt(OVERLAP)!!.first, screen.second)
        screen.firstVisible = true
        screen.firstClip = Rect(10, 10, 100, 10)
        screen.forceSilentApply()
        assertSame(screen.getAt(OVERLAP)!!.first, screen.second)
        assertSame(screen.getAt(Vec2f(70.0f, 15.0f))!!.first, screen.first)
        assertTrue(screen.press())
        assertEquals(screen.clicks, listOf("second"))
    }

    private companion object {
        /** Inside both buttons */
        val OVERLAP = Vec2f(70.0f, 25.0f)
    }
}
