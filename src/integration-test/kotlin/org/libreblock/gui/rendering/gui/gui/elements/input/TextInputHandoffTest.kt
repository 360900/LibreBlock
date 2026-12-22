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

package org.libreblock.gui.rendering.gui.gui.elements.input

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.dummy.CaretFontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditTextInput
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DIALOG_TEXT
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogEditBox
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Text input gain and loss of the edit boxes and the per-frame popup registration. */
@Test(groups = ["font", "gui"])
class TextInputHandoffTest {
    private val stored = Composition.convert("か", -1, 0)!!
    private val other = Composition.convert("に", -1, 0)!!

    /** A renderer with one open screen and [stored] as the last composition, its font drawing the `_` caret as a glyph of its own. */
    private fun renderer(): GUIRenderer {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.font = FontManager(CaretFontType)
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

    private fun PreeditLayer.field(name: String): Any? = PreeditLayer::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this)

    private fun anchor(registration: Any) = listOf("x", "y").map { registration.javaClass.getDeclaredField(it).apply { isAccessible = true }.getInt(registration) }

    private fun EditTextInput.scrollArea() = EditTextInput::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(this) as ScrollArea

    fun `a box focused by arrow navigation gets no composition until a selection key enters edit mode`() {
        val renderer = renderer()
        val box = TextInputElement(renderer)
        box.preedit.receive(other)
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        box.onFocusChange(true)
        assertNull(box.preedit.composition)
        box.preedit.receive(other)
        box.editable = true
        assertNull(box.preedit.composition)
        box.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertSame(box.preedit.composition, stored)
    }

    fun `a box that cannot lose focus keeps its composition on an unfocus request`() {
        val renderer = renderer()
        val box = TextInputElement(renderer)
        renderer.widgetInput.setType(InputType.MOUSE)
        box.onFocusChange(true)
        assertSame(box.preedit.composition, stored)
        box.canLoseFocus = false
        box.onFocusChange(false)
        assertSame(box.preedit.composition, stored)
    }

    fun `the editable flag hands text input over only while focused`() {
        val renderer = renderer()
        val box = TextInputElement(renderer)
        box.preedit.receive(other)
        box.editable = false
        assertSame(box.preedit.composition, other)
        renderer.widgetInput.setType(InputType.MOUSE)
        box.onFocusChange(true)
        assertSame(box.preedit.composition, other)
        box.editable = true
        assertSame(box.preedit.composition, stored)
        box.editable = false
        assertNull(box.preedit.composition)
    }

    fun `a dialog edit box gains the stored composition on focus and loses it on unfocus`() {
        val renderer = renderer()
        renderer.widgetInput.setType(InputType.MOUSE)
        val box = DialogEditBox(renderer, 200, 20, DialogLogic.UNLIMITED, "", false, null, TextComponent(""), TextComponent(""), { TextComponent("") })
        val input = DialogEditBox::class.java.getDeclaredField("input").apply { isAccessible = true }.get(box) as TextInputElement
        box.focused = true
        assertSame(input.preedit.composition, stored)
        box.focused = false
        assertNull(input.preedit.composition)
    }

    fun `a dialog edit box captures text input only while its input is focused and in edit mode`() {
        val renderer = renderer()
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        val box = DialogEditBox(renderer, 200, 20, DialogLogic.UNLIMITED, "", false, null, TextComponent(""), TextComponent(""), { TextComponent("") })
        val input = DialogEditBox::class.java.getDeclaredField("input").apply { isAccessible = true }.get(box) as TextInputElement
        assertFalse(box.capturesTextInput)
        box.focused = true
        assertFalse(box.capturesTextInput)
        input.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertTrue(box.capturesTextInput)
        box.focused = false
        assertFalse(box.capturesTextInput)
    }

    fun `a multi-line dialog box that cannot lose focus keeps its composition on an unfocus request`() {
        val renderer = renderer()
        renderer.widgetInput.setType(InputType.MOUSE)
        val box = DialogEditBox(renderer, 200, 20, DialogLogic.UNLIMITED, "", true, null, TextComponent(""), TextComponent(""), { TextComponent("") })
        val input = DialogEditBox::class.java.getDeclaredField("input").apply { isAccessible = true }.get(box) as TextInputElement
        box.focused = true
        assertSame(input.preedit.composition, stored)
        input.canLoseFocus = false
        input.onFocusChange(false)
        assertTrue(input.focused)
        assertSame(input.preedit.composition, stored)
    }

    fun `a scrolled multi-line box registers its popup at the unscrolled cursor`() {
        val renderer = renderer()
        val page = EditTextInput(renderer, "a\nb\nc\nd\ne", 100, TextRenderProperties(shadow = false), multiline = true, visibleLines = 2)
        page.prefMaxSize = Vec2f(100.0f, -1.0f)
        page.forceSilentApply()
        page.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertEquals(page.scrollArea().amount, 33.0)
        page.onComposition(stored)
        page.forceRender(Vec2f(10.0f, 20.0f), GuiMeshCache(renderer.context, renderer.halfSize), null)
        val properties = TextRenderProperties(shadow = false)
        val width = TextElement(renderer, TextComponent("e"), background = null, properties = properties).size.x
        assertEquals(anchor(renderer.preedit.field("pending")!!), listOf((10 + width).toInt(), (20 + 4 * properties.lineHeight).toInt()))
    }

    fun `a scrolled multi-line dialog box registers its popup at the unscrolled cursor`() {
        val renderer = renderer()
        renderer.widgetInput.setType(InputType.MOUSE)
        val box = DialogEditBox(renderer, 200, 20, DialogLogic.UNLIMITED, "a\nb\nc\nd\ne", true, null, TextComponent(""), TextComponent(""), { TextComponent("") })
        val input = DialogEditBox::class.java.getDeclaredField("input").apply { isAccessible = true }.get(box) as TextInputElement
        val scrollbar = DialogEditBox::class.java.getDeclaredField("scrollbar").apply { isAccessible = true }.get(box) as ScrollArea
        box.focused = true
        assertSame(input.preedit.composition, stored)
        input.forceSilentApply()
        assertTrue(scrollbar.amount > 0.0)
        box.forceRender(Vec2f(10.0f, 20.0f), GuiMeshCache(renderer.context, renderer.halfSize), null)
        val width = TextElement(renderer, TextComponent("e"), background = null, properties = DIALOG_TEXT).size.x
        assertEquals(anchor(renderer.preedit.field("pending")!!), listOf((10 + 4 + width).toInt(), (20 + 4 + 4 * DIALOG_TEXT.lineHeight).toInt()))
    }

    fun `a registration lasts for its frame only`() {
        val renderer = renderer()
        val box = TextInputElement(renderer)
        box.onComposition(stored)
        box.forceRender(Vec2f.EMPTY, GuiMeshCache(renderer.context, renderer.halfSize), null)
        box.onComposition(null)
        renderer.preedit.drawAsync()
        assertEquals(anchor(renderer.preedit.field("registration")!!), listOf(0, 0))
        renderer.preedit.drawAsync()
        assertNull(renderer.preedit.field("registration"))
    }
}
