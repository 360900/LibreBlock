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
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.dummy.CaretFontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditTextInput
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogEditBox
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class EditBoxStateTest {

    /** A renderer whose font draws the `_` caret as a glyph of its own. */
    private fun renderer(): GUIRenderer {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.font = FontManager(CaretFontType)
        val input = InputManager::class.java.allocate()
        InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set())
        renderer.context::input.forceSet(input)
        renderer::gui.forceSet(GUIManager(renderer))
        renderer::preedit.forceSet(PreeditLayer(renderer))
        return renderer
    }

    private fun dialog(renderer: GUIRenderer, multiline: Boolean, initial: String = "") = DialogEditBox(renderer, 60, if (multiline) 40 else 20, 100, initial, multiline, null, TextComponent("w"), TextComponent("n")) { TextComponent("$it") }

    private fun DialogEditBox.input() = DialogEditBox::class.java.getDeclaredField("input").apply { isAccessible = true }.get(this) as TextInputElement

    private fun RecordingGuiConsumer.underscores() = chars.filter { it.end.y - it.start.y == CaretFontType.UNDERSCORE_HEIGHT && it.end.x - it.start.x == 4.0f }

    /** The glyphs inside a box [height] high other than the `_`; the character counter below it is left out. */
    private fun RecordingGuiConsumer.text(height: Float = 20.0f) = chars.filter { it.end.y - it.start.y != CaretFontType.UNDERSCORE_HEIGHT && it.end.y <= height }

    /** A single-line dialog input follows the cursor past its inner width */
    fun `a long single-line dialog value scrolls its view`() {
        val box = dialog(renderer(), false)
        box.focused = true
        repeat(40) { box.onCharPress('m'.code) }
        assertEquals(box.value.length, 40)
        assertTrue(box.input().viewStart > 0)
    }

    /** A prefilled single-line dialog value is laid out in its inner width before the first frame, so that frame draws it inside the box */
    fun `a prefilled dialog value is drawn inside the box on the first frame`() {
        val box = dialog(renderer(), false, "m".repeat(40))
        val drawn = RecordingGuiConsumer().also { box.forceRender(Vec2f.EMPTY, it, null) }.text()
        assertTrue(drawn.isNotEmpty())
        assertTrue(drawn.all { it.start.x >= 4.0f && it.end.x <= 60.0f - 4.0f }, drawn.toString())
    }

    /** After the warning turns the text red, a multi-line dialog caret stays 0xFFD0D0D0 while a single-line caret follows the red text */
    fun `dialog carets keep their colours over warning text`() {
        val red = RGBAColor(0xFF, 0x00, 0x00)
        for ((multiline, caret) in listOf(true to RGBAColor(0xD0, 0xD0, 0xD0), false to red)) {
            val box = dialog(renderer(), multiline)
            box.focused = true
            "ab@cd.ef".forEach { box.onCharPress(it.code) }
            assertTrue(box.pii)
            val drawn = RecordingGuiConsumer().also { box.forceRender(Vec2f.EMPTY, it, null) }
            val shadow = RGBAColor(0x3F, 0x00, 0x00)
            val text = drawn.text(if (multiline) 40.0f else 20.0f)
            assertTrue(text.any { it.tint == red } && text.all { it.tint == red || it.tint == shadow }, "$multiline ${drawn.chars}")
            assertTrue(drawn.underscores().any { it.tint == caret }, "$multiline ${drawn.chars}")
            if (multiline) assertTrue(drawn.underscores().none { it.tint == red }, drawn.chars.toString())
        }
    }

    /** Both page paths, short and scrolled, draw a black caret only while it is shown and blinking on: the `_` at the end, the 1 by 11 bar from a pixel above the line before it; moving focus away hides it */
    fun `book carets follow the hidden state and the blink`() {
        val black = RGBAColor(0, 0, 0)
        for (text in listOf("kk\nkk", "kk\nkk\nkk\nkk\nkk")) {
            val page = EditTextInput(renderer(), text, 100, TextRenderProperties(shadow = false, fallbackColor = black), multiline = true, visibleLines = 3)
            page.prefMaxSize = Vec2f(100.0f, -1.0f)
            page.forceSilentApply()
            page.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            var now = 10_000L
            page.clock = { now }
            fun drawn() = RecordingGuiConsumer().also { page.forceRender(Vec2f.EMPTY, it, null) }
            page.showCursor()
            assertTrue(drawn().underscores().let { it.isNotEmpty() && it.all { char -> char.tint == black } }, text)
            now += 300
            page.tick()
            assertEquals(drawn().underscores(), emptyList<Any>(), text)
            now += 300
            page.tick()
            assertTrue(drawn().underscores().isNotEmpty(), text)
            page.hideCursor()
            assertEquals(drawn().underscores(), emptyList<Any>(), text)

            page.showCursor()
            page._pointer = text.length - 1
            page.forceSilentApply()
            val bars = drawn().quads.filter { it.end.x - it.start.x == 1.0f && it.end.y - it.start.y == 11.0f }
            assertEquals(bars.size, 1, text)
            assertEquals(bars.single().tint, black)
            assertEquals((bars.single().start.y + 1.0f) % TextRenderProperties(shadow = false).lineHeight, 0.0f, text)
            page.hideCursor()
            assertTrue(drawn().quads.none { it.end.x - it.start.x == 1.0f && it.end.y - it.start.y == 11.0f }, text)
        }
    }

    /** An inactive edit box takes neither focus nor clicks */
    fun `an inactive edit box ignores focus and clicks`() {
        val renderer = renderer()
        val box = TextBoxElement(renderer, "abc").apply { size = Vec2f(100.0f, 20.0f) }
        box.active = false
        assertFalse(box.canFocus)
        val before = RecordingGuiConsumer().also { box.forceRender(Vec2f.EMPTY, it, null) }.chars.size
        box.onMouseAction(Vec2f(50.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        box.tick()
        assertEquals(RecordingGuiConsumer().also { box.forceRender(Vec2f.EMPTY, it, null) }.chars.size, before)
    }
}
