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

package org.libreblock.gui.rendering.gui.gui.elements.input

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.TextComponent
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.elements.text.mark.MarkTextElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.font.types.dummy.CaretFontType
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.gui.widgets.EditBoxModel
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["font", "gui"])
class TextInputSelectionTest {

    private class Parent(guiRenderer: GUIRenderer) : Element(guiRenderer) {
        var changes = 0
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit
        override fun forceSilentApply() = Unit
        override fun onChildChange(child: Element) {
            changes++
        }
    }

    private class Box(guiRenderer: GUIRenderer, value: String, parent: Element, maxLength: Int = Int.MAX_VALUE) : TextInputElement(guiRenderer, value, maxLength, parent = parent) {
        val mark get() = Pair(textElement.markStartPosition, textElement.markEndPosition)
        val glyph get() = TextElement(guiRenderer, "k", background = null, properties = textElement.properties).info.lines.first().width
        val cursorX get() = cursorOffset.x
        val textProperties get() = textElement.properties

        fun press(x: Float, count: Int = 1) = onMouseAction(Vec2f(x, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, count)
    }

    /** 60 wide: ten 6-pixel `m` glyphs of the dummy font, as the edit box vectors of ui/widgets. */
    private class Field(guiRenderer: GUIRenderer, parent: Element, maxLength: Int = EditBoxModel.DEFAULT_MAX_LENGTH) : TextInputElement(guiRenderer, maxLength = maxLength, parent = parent, scrolls = true) {
        init {
            prefMaxSize = Vec2f(60.0f, 12.0f)
        }

        val mark get() = Pair(textElement.markStartPosition, textElement.markEndPosition)
        val state get() = Pair(_pointer, viewStart)
        val cursorX get() = cursorOffset.x
        val textProperties get() = textElement.properties
    }

    private fun renderer(vararg pressed: KeyCodes): GUIRenderer {
        val renderer = GuiRenderTestUtil.create()
        val input = InputManager::class.java.allocate()
        InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set().apply { addAll(pressed) })
        renderer.context::input.forceSet(input)
        renderer.context::window.forceSet(DummyWindow())
        return renderer
    }

    fun `control a selects everything, puts the cursor at the end and redraws`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val parent = Parent(renderer)
        val box = Box(renderer, "hello world", parent)
        box._pointer = 3
        assertTrue(box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS))
        assertEquals(box.mark, Pair(0, 11))
        assertEquals(box._pointer, 11)
        assertEquals(parent.changes, 1)
    }

    fun `control arrows move by space separated words`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val box = Box(renderer, "hello world foo", Parent(renderer))
        box._pointer = 0
        box.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 6)
        box._pointer = 12
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 6)
        val punctuation = Box(renderer, "a.b-c d", Parent(renderer))
        punctuation._pointer = 0
        punctuation.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(punctuation._pointer, 6)
        punctuation.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS)
        assertEquals(punctuation.value, "d")
    }

    fun `arrows without shift collapse the selection at the moved cursor`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_SHIFT)
        val box = Box(renderer, "hello", Parent(renderer))
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(3, 5))
        box.onKey(KeyCodes.KEY_HOME, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(0, 5))
        val plain = renderer()
        val other = Box(plain, "hello", Parent(plain))
        other._pointer = 3
        other.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        other.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(other._pointer, 2)
        assertEquals(other.mark, Pair(-1, -1))
    }

    fun `section signs and control characters are refused, code points stay whole`() {
        val renderer = renderer()
        val box = Box(renderer, "", Parent(renderer))
        box.onCharPress('§'.code)
        box.insert("a§b\tc\n")
        assertEquals(box.value, "abc")
        box.onCharPress(0x1F600)
        assertEquals(box.value, "abc😀")
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 3)
        box.onKey(KeyCodes.KEY_DELETE, KeyChangeTypes.PRESS)
        assertEquals(box.value, "abc")
    }

    fun `a press lands before the glyph under it and collapses the selection`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val box = Box(renderer, "kkkk", Parent(renderer))
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        box.press(box.glyph * 2.5f)
        assertEquals(box._pointer, 2)
        assertEquals(box.mark, Pair(-1, -1))
        box.press(box.glyph * 2.0f)
        assertEquals(box._pointer, 2)
        box.press(-3.0f)
        assertEquals(box._pointer, 0)
        box.press(box.glyph * 9.0f)
        assertEquals(box._pointer, 4)
    }

    fun `a shift press extends the selection from the cursor`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_SHIFT)
        val box = Box(renderer, "kkkk", Parent(renderer))
        box.press(box.glyph * 1.5f)
        assertEquals(box._pointer, 1)
        assertEquals(box.mark, Pair(1, 4))
    }

    fun `a double click selects from the previous to the next word boundary`() {
        val renderer = renderer()
        val box = Box(renderer, "kk kk  kk", Parent(renderer))
        box.press(0.0f, count = 2)
        assertEquals(box.mark, Pair(0, 3))
        assertEquals(box._pointer, 3)
    }

    fun `a drag extends the selection while the left button is held`() {
        val renderer = renderer(KeyCodes.MOUSE_BUTTON_LEFT)
        val box = Box(renderer, "kkkkk", Parent(renderer))
        box.press(0.0f)
        assertTrue(box.isCapturingMouse)
        box.onMouseMove(Vec2f(box.glyph * 3.5f, 30.0f), Vec2f.EMPTY)
        assertEquals(box.mark, Pair(0, 3))
        assertEquals(box._pointer, 3)
        assertTrue(box.onMouseActionOutside(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.RELEASE))
        box.onMouseMove(Vec2f(box.glyph, 1.0f), Vec2f.EMPTY)
        assertEquals(box._pointer, 3)

        val released = renderer()
        val other = Box(released, "kkkkk", Parent(released))
        other.press(0.0f)
        other.onMouseMove(Vec2f(other.glyph * 3.5f, 1.0f), Vec2f.EMPTY)
        assertEquals(other._pointer, 0)
    }

    fun `typing over a selection at the maximum length replaces it`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val box = Box(renderer, "kkkk", Parent(renderer), maxLength = 4)
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        box.onCharPress('a'.code)
        assertEquals(box.value, "a")
    }

    fun `a selection is highlighted on each wrapped line it covers`() {
        assertEquals(MarkTextElement.spans("kk kk kk", listOf("kk", "kk", "kk"), 4, 7), listOf(Triple(1, 1, 2), Triple(2, 0, 1)))
        assertEquals(MarkTextElement.spans("ab\ncd", listOf("ab", "cd"), 1, 4), listOf(Triple(0, 1, 2), Triple(1, 0, 1)))
        assertEquals(MarkTextElement.spans("kkkk", listOf("kk", "kk"), 0, 4), listOf(Triple(0, 0, 2), Triple(1, 0, 2)))
    }

    fun `a long line scrolls from its view start`() {
        val renderer = renderer()
        val field = Field(renderer, Parent(renderer))
        repeat(10) { field.onCharPress('m'.code) }
        assertEquals(field.state, Pair(10, 0))
        field.onCharPress('m'.code)
        assertEquals(field.state, Pair(11, 1))
        field.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS)
        assertEquals(field.state, Pair(10, 1))
        field.value = "m".repeat(25)
        assertEquals(field.state, Pair(25, 15))
        repeat(9) { field.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS) }
        assertEquals(field.state, Pair(16, 15))
        field.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(field.state, Pair(15, 5))
        field.onKey(KeyCodes.KEY_HOME, KeyChangeTypes.PRESS)
        assertEquals(field.state, Pair(0, 0))
        field.onKey(KeyCodes.KEY_END, KeyChangeTypes.PRESS)
        assertEquals(field.state, Pair(25, 15))
        assertEquals(field.screenX(20), 30)
        assertEquals(field.screenX(3), 0)
    }

    fun `shift, select all and the mouse select in a scrolled line`() {
        val shift = renderer(KeyCodes.KEY_LEFT_SHIFT)
        val field = Field(shift, Parent(shift))
        field.value = "m".repeat(25)
        repeat(10) { field.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS) }
        assertEquals(field.state, Pair(15, 5))
        assertEquals(field.mark, Pair(15, 25))
        field.onMouseAction(Vec2f(9.9f, 2.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(field.mark, Pair(6, 25))

        val control = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val all = Field(control, Parent(control))
        all.value = "m".repeat(25)
        all.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        assertEquals(all.state, Pair(25, 0))
        assertEquals(all.mark, Pair(0, 25))

        val mouse = renderer(KeyCodes.MOUSE_BUTTON_LEFT)
        val drag = Field(mouse, Parent(mouse))
        drag.value = "m".repeat(25)
        drag.onMouseAction(Vec2f(9.9f, 2.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(drag.state, Pair(16, 15))
        assertTrue(drag.isCapturingMouse)
        drag.onMouseMove(Vec2f(30.0f, 2.0f), Vec2f.EMPTY)
        assertEquals(drag.mark, Pair(16, 20))
    }

    fun `a without control selects nothing`() {
        val renderer = renderer()
        val box = Box(renderer, "hello", Parent(renderer))
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(-1, -1))
    }

    fun `cursor position measures plain strings literally`() {
        val renderer = renderer()
        val parent = Parent(renderer)
        for (text in listOf("\"\"", "[1]", "{}", "\"Bob\"")) {
            val box = Box(renderer, text + "x", parent)
            box._pointer = text.length
            box.forceSilentApply()
            val expected = TextElement(renderer, TextComponent(text), background = null, properties = box.textProperties).size.x
            assertEquals(box.cursorX, expected, text)
        }
    }

    fun `fractional advances scroll at their summed width`() {
        val renderer = renderer()
        val field = Field(renderer, Parent(renderer), maxLength = 100)
        field.value = "d".repeat(50)
        assertEquals(field.state, Pair(50, 10))
        assertEquals(field.screenX(13), 5)
    }

    private fun chars(element: Element, x: Float = 0.0f) = RecordingGuiConsumer().also { element.render(Vec2f(x, 0.0f), it, null) }.chars.map { Pair(it.start, it.end) }

    /** A renderer whose font has a `_` glyph unlike any letter. */
    private fun caretRenderer() = renderer().apply {
        context.font = FontManager(CaretFontType)
        this::gui.forceSet(GUIManager(this))
        this::preedit.forceSet(PreeditLayer(this))
    }

    private fun RecordingGuiConsumer.underscores() = chars.filter { it.end.y - it.start.y == CaretFontType.UNDERSCORE_HEIGHT }

    /** The 1 by 11 insert bar with its top a pixel above the text top at y. */
    private fun RecordingGuiConsumer.bars(x: Float, y: Float) = quads.filter { it.start == Vec2f(x, y - 1.0f) && it.end == Vec2f(x + 1.0f, y + 10.0f) }

    /** With the cursor at the end and room left the cursor is the `_` glyph drawn at text width + 1; before the end it is the 1 by 11 bar from a pixel above the text top */
    fun `the cursor at the end with room left is an underscore`() {
        val renderer = caretRenderer()
        val field = Field(renderer, Parent(renderer))
        field.value = "mmm"
        val drawn = RecordingGuiConsumer().also { field.forceRender(Vec2f.EMPTY, it, null) }
        assertEquals(field.cursorX, 19.0f)
        val text = chars(TextElement(renderer, "mmm", background = null, properties = field.textProperties))
        val underscore = chars(TextElement(renderer, "_", background = null, properties = field.textProperties), 19.0f)
        assertTrue(underscore.isNotEmpty() && underscore.none { it in text })
        assertEquals(drawn.chars.map { Pair(it.start, it.end) }, text + underscore)
        assertEquals(drawn.underscores().size, underscore.size)
        assertTrue(drawn.quads.none { it.end.x - it.start.x == 1.0f })

        field._pointer = 1
        field.forceSilentApply()
        val bar = RecordingGuiConsumer().also { field.forceRender(Vec2f.EMPTY, it, null) }
        assertEquals(field.cursorX, 6.0f)
        assertEquals(bar.chars.map { Pair(it.start, it.end) }, text)
        assertEquals(bar.bars(6.0f, 0.0f).size, 1, bar.quads.toString())

        field.value = ""
        repeat(11) { field.onCharPress('m'.code) }
        field.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS)
        assertEquals(field.state, Pair(10, 1))
        assertEquals(field.cursorX, 55.0f)
    }

    /** At the maximum length the cursor at the end is the insert bar, not the `_` */
    fun `a full box draws the bar at the end`() {
        val renderer = caretRenderer()
        val field = Field(renderer, Parent(renderer), maxLength = 3)
        field.value = "mmm"
        val drawn = RecordingGuiConsumer().also { field.forceRender(Vec2f.EMPTY, it, null) }
        assertEquals(drawn.underscores(), emptyList<Any>())
        assertEquals(drawn.bars(field.cursorX, 0.0f).size, 1, drawn.quads.toString())
    }

    /** A single-line box focused by arrow navigation is outside edit mode and draws no cursor until it enters edit mode */
    fun `the cursor shows only in edit mode`() {
        val renderer = caretRenderer()
        val field = Field(renderer, Parent(renderer))
        field.value = "mmm"
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        field.onFocusChange(true)
        val hidden = RecordingGuiConsumer().also { field.forceRender(Vec2f.EMPTY, it, null) }
        assertEquals(hidden.underscores(), emptyList<Any>())
        field.enterEditMode()
        val shown = RecordingGuiConsumer().also { field.forceRender(Vec2f.EMPTY, it, null) }
        assertTrue(shown.underscores().isNotEmpty())
    }

    fun `the select all shortcut follows the keyboard layout`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        (renderer.context.window as DummyWindow).layout = mapOf(KeyCodes.KEY_Q to "a", KeyCodes.KEY_A to "q")
        val box = Box(renderer, "hello", Parent(renderer))
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(-1, -1))
        box.onKey(KeyCodes.KEY_Q, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(0, 5))
        assertTrue(WidgetKeys.fromKeyCode(KeyCodes.KEY_Q, WidgetKeys.MOD_CTRL, layoutKey = renderer.context.window.layoutKey(KeyCodes.KEY_Q)).isSelectAll)
        assertFalse(WidgetKeys.fromKeyCode(KeyCodes.KEY_A, WidgetKeys.MOD_CTRL, layoutKey = renderer.context.window.layoutKey(KeyCodes.KEY_A)).isSelectAll)
    }

    /** The text before the cursor and the text after it are two pieces, each ordered on its own, so the cursor stands between the letters it separates. */
    fun `right to left text is drawn in two pieces around the cursor`() {
        val renderer = caretRenderer()
        val letters = "\u05D0\u05D1\u05D2"
        val glyphs = letters.mapIndexed { index, char -> char.code to DummyCodePointRenderer(advance = 6.0f, height = index + 3.0f) }.toMap()
        renderer.context.font = FontManager(object : FontType {
            override fun get(codePoint: Int): CodePointRenderer? = glyphs[codePoint] ?: CaretFontType[codePoint]
        })
        renderer.context.font.language = {
            object : Translator {
                override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null
            }
        }
        val field = Field(renderer, Parent(renderer))
        field.value = letters
        /** The drawn letters from left to right. */
        fun drawn() = RecordingGuiConsumer().also { field.forceRender(Vec2f.EMPTY, it, null) }.chars.filter { it.end.y - it.start.y >= 3.0f }.distinctBy { it.start.x.toInt() / 6 }.sortedBy { it.start.x }.map { letters[(it.end.y - it.start.y).toInt() - 3] }.joinToString("")
        assertEquals(drawn(), letters.reversed())
        field._pointer = 1
        field.forceSilentApply()
        assertEquals(field.cursorX, 6.0f)
        assertEquals(drawn(), "\u05D0\u05D2\u05D1")
        field._pointer = 2
        field.forceSilentApply()
        assertEquals(drawn(), "\u05D1\u05D0\u05D2")
    }
}
