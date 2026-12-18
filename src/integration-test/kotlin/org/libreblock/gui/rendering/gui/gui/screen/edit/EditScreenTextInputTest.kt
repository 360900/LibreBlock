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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Focus changes of an edit screen hand text input over through the boxes' focus requests, so single-line boxes follow their edit mode. */
@Test(groups = ["gui"])
class EditScreenTextInputTest {
    private val stored = Composition.convert("か", -1, 0)!!

    private class Boxes(renderer: GUIRenderer) : EditScreen(renderer) {
        val first = EditTextInput(guiRenderer, "", 32, TextRenderProperties(shadow = false))
        val second = EditTextInput(guiRenderer, "", 32, TextRenderProperties(shadow = false))
        val a = add(first, Rect(0, 0, 100, 10))
        val b = add(second, Rect(0, 20, 100, 10))

        override fun layout(width: Int, height: Int, resize: Boolean) = Unit
    }

    /** A renderer with a session, one open screen and [stored] as the last composition. */
    private fun renderer(): GUIRenderer {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = SessionTestUtil.createSession()
        val input = InputManager::class.java.allocate()
        InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set())
        renderer.context::input.forceSet(input)
        val gui = GUIManager::class.java.allocate()
        gui.elementOrder = mutableListOf(LayoutedGUIElement::class.java.allocate())
        renderer::gui.forceSet(gui)
        val preedit = PreeditLayer(renderer)
        preedit::stored.forceSet(stored)
        renderer::preedit.forceSet(preedit)
        return renderer
    }

    fun `a single-line box focused by arrow navigation gets no text input until a selection key`() {
        val renderer = renderer()
        val screen = Boxes(renderer)
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.focus(screen.a)
        assertTrue(screen.first.editMode)
        assertSame(screen.first.preedit.composition, stored)
        assertTrue(screen.capturesTextInput)

        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        screen.focus(screen.b)
        assertNull(screen.first.preedit.composition)
        assertFalse(screen.second.editMode)
        assertNull(screen.second.preedit.composition)
        assertFalse(screen.capturesTextInput)
        screen.onCharPress('x'.code)
        assertEquals(screen.second.value, "")

        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertTrue(screen.second.editMode)
        assertSame(screen.second.preedit.composition, stored)
        assertTrue(screen.capturesTextInput)
        screen.onCharPress('x'.code)
        assertEquals(screen.second.value, "x")
    }

    fun `a box focused again leaves edit mode reset for next time`() {
        val renderer = renderer()
        val screen = Boxes(renderer)
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        screen.focus(screen.a)
        assertFalse(screen.first.editMode)
        screen.focus(null)
        assertTrue(screen.first.editMode)
        assertNull(screen.first.preedit.composition)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.focus(screen.a)
        assertTrue(screen.first.editMode)
        assertSame(screen.first.preedit.composition, stored)
    }

    fun `sign lines stay in edit mode after arrow navigation`() {
        val renderer = renderer()
        val session = renderer.context.requireSession()
        val position = BlockPosition(3, 64, 3)
        val entity = SignBlockEntity(session, position, IT.REGISTRIES.block["minecraft:oak_sign"]!!.states.default)
        val screen = SignEditScreen(renderer, position, SignSides.FRONT, entity)
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.forceSilentApply()
        val first = screen.focused!!.element as EditTextInput
        assertSame(first.preedit.composition, stored)

        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        val second = screen.focused!!.element as EditTextInput
        assertFalse(second === first)
        assertNull(first.preedit.composition)
        assertTrue(second.editMode)
        assertSame(second.preedit.composition, stored)
        screen.onCharPress('a'.code)
        assertEquals(second.value, "a")
        assertEquals(entity[SignSides.FRONT].text[1].message, "a")
    }

    fun `a sign line edit writes the color and glow captured when the editor opened`() {
        val renderer = renderer()
        val session = renderer.context.requireSession()
        val position = BlockPosition(3, 64, 3)
        val entity = SignBlockEntity(session, position, IT.REGISTRIES.block["minecraft:oak_sign"]!!.states.default)
        entity[SignSides.FRONT].update("red", true)
        val screen = SignEditScreen(renderer, position, SignSides.FRONT, entity)
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.forceSilentApply()
        entity[SignSides.FRONT].update("blue", false)
        screen.onCharPress('a'.code)
        val side = entity[SignSides.FRONT]
        assertEquals(side.dye, DyeColors.RED)
        assertEquals(side.color, ChatColors.RED)
        assertTrue(side.glowing)
    }
}
