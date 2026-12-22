/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

private fun renderer() = GuiRenderTestUtil.create().apply {
    val input = InputManager::class.java.allocate()
    InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set())
    context::input.forceSet(input)
    context::window.forceSet(DummyWindow())
}

private fun hold(renderer: GUIRenderer, vararg keys: KeyCodes) {
    @Suppress("UNCHECKED_CAST")
    val pressed = InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.get(renderer.context.input) as MutableSet<KeyCodes>
    pressed.clear()
    pressed += keys
}

@Test(groups = ["font", "gui"])
class EditTextInputTest {

    private class Box(value: String, maxLength: Int, filter: (String) -> String = EditScreenSpec::filterLine, accept: (String, String) -> Boolean = { _, _ -> true }) :
        EditTextInput(renderer(), value, maxLength, TextRenderProperties(shadow = false), filter = filter, accept = accept) {
        val marked get() = textElement.marked
        val marks get() = Pair(textElement.markStartPosition, textElement.markEndPosition)
        fun paste(text: String) = insert(text)
        fun type(text: String) = text.forEach { onCharPress(it.code) }
    }

    private class Page(value: String) : EditTextInput(renderer(), value, EditScreenSpec.PAGE_LENGTH, TextRenderProperties(shadow = false), multiline = true) {
        val lines get() = textElement.info.lines.map { it.text.message }
        val caret get() = cursorOffset

        fun moveTo(pointer: Int) {
            _pointer = pointer
            forceSilentApply()
        }

        fun press(x: Float, y: Float, count: Int = 1) = onMouseAction(Vec2f(x, y), MouseButtons.LEFT, MouseActions.PRESS, count)
    }

    fun `book page wraps at spaces and places the cursor on the wrapped line`() {
        val page = Page("kk kk kk kk")
        page.prefMaxSize = Vec2f(12.0f, -1.0f)
        page.forceSilentApply()
        assertEquals(page.lines, listOf("kk", "kk", "kk", "kk"))
        val line = TextRenderProperties(shadow = false).lineHeight
        page.moveTo(4)
        assertEquals(page.caret.y, line)
        page.moveTo(3)
        assertEquals(page.caret, Vec2f(0.0f, line))
    }

    fun `a book double click selects the whitespace separated word on the clicked line and a click collapses it`() {
        val page = Page("kk kk\nkkk kk")
        page.prefMaxSize = Vec2f(100.0f, -1.0f)
        page.forceSilentApply()
        val line = TextRenderProperties(shadow = false).lineHeight
        page.press(0.0f, line + 1.0f, count = 2)
        assertEquals(Pair(page.selectionStart, page.selectionEnd), Pair(6, 9))
        assertEquals(page._pointer, 9)
        page.press(0.0f, 1.0f)
        assertEquals(Pair(page.selectionStart, page.selectionEnd), Pair(0, 0))
        page.press(0.0f, line * 5)
        assertEquals(page._pointer, 6)
    }

    fun `book title is cut to fifteen units`() {
        val box = Box("", EditScreenSpec.TITLE_LENGTH)
        box.type("1234567890123456")
        assertEquals(box.value, "123456789012345")
    }

    fun `sign paste strips formatting codes, then section signs`() {
        val box = Box("", EditScreenSpec.SIGN_LINE_LENGTH, EditScreenSpec::filterSignInsert)
        box.paste("§aabcde§xgh")
        assertEquals(box.value, "abcdexgh")
    }

    fun `sign line rejects edits that widen an over wide line`() {
        val width = { text: String -> text.length * 6 }
        val box = Box("a".repeat(20), EditScreenSpec.SIGN_LINE_LENGTH, EditScreenSpec::filterSignInsert) { old, new -> EditScreenSpec.acceptSignLine(old, new, 90, width) }
        box.type("b")
        assertEquals(box.value, "a".repeat(20))
    }

    fun `single-line boxes move and delete by code point`() {
        val box = Box("a\uD83D\uDE00b", 32)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 3)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 1)
        box.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 3)
        box._pointer = 4
        box.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS)
        assertEquals(box.value, "a\uD83D\uDE00")
        box.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS)
        assertEquals(box.value, "a")
        box.value = "a\uD83D\uDE00b"
        box._pointer = 1
        box.onKey(KeyCodes.KEY_DELETE, KeyChangeTypes.PRESS)
        assertEquals(box.value, "ab")
    }

    fun `single-line word moves split only at spaces`() {
        val box = Box("foo\tbar baz", 32)
        hold(box.guiRenderer, KeyCodes.KEY_LEFT_CONTROL)
        box._pointer = 11
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 8)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 0)
        box._pointer = 0
        box.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 8)
        box._pointer = 11
        box.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS)
        assertEquals(box.value, "foo\tbar ")
        assertEquals(box._pointer, 8)
    }

    fun `single-line insertion cuts a trailing high surrogate`() {
        val box = Box("ab", 4)
        box.paste("c\uD83D\uDE00d")
        assertEquals(box.value, "abc")
    }

    fun `left and right collapse a selection at the moved cursor`() {
        val box = Box("kkkk", 32)
        box._pointer = 4
        hold(box.guiRenderer, KeyCodes.KEY_LEFT_SHIFT)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 2)
        hold(box.guiRenderer)
        box.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 3)
        assertFalse(box.marked)

        hold(box.guiRenderer, KeyCodes.KEY_LEFT_CONTROL)
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        hold(box.guiRenderer)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 3)
        assertFalse(box.marked)
    }

    fun `select all anchors a following shift selection at zero`() {
        val box = Box("abc", 32)
        hold(box.guiRenderer, KeyCodes.KEY_LEFT_CONTROL)
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        hold(box.guiRenderer, KeyCodes.KEY_LEFT_SHIFT)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 2)
        assertEquals(box.marks, Pair(0, 2))
    }

    fun `a line whose bottom rows are still visible above the text area is drawn`() {
        val page = Page(List(20) { "b" }.joinToString("\n"))
        page.prefMaxSize = Vec2f(100.0f, -1.0f)
        page.forceSilentApply()
        page.onScroll(Vec2f.EMPTY, Vec2f(0.0f, -2.25f))
        val drawn = RecordingGuiConsumer().also { page.forceRender(Vec2f.EMPTY, it, null) }
        assertTrue(drawn.chars.any { it.start.y < 0.0f && it.end.y > -3.0f }, drawn.chars.toString())
    }

    fun `book page up and down stay on edge lines and ignore control`() {
        val page = Page("kk\nkk")
        page.prefMaxSize = Vec2f(100.0f, -1.0f)
        page.forceSilentApply()
        page.moveTo(1)
        page.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertEquals(page._pointer, 1)
        hold(page.guiRenderer, KeyCodes.KEY_LEFT_CONTROL)
        page.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertEquals(page._pointer, 1)
        hold(page.guiRenderer)
        page.moveTo(4)
        page.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertEquals(page._pointer, 4)
        hold(page.guiRenderer, KeyCodes.KEY_LEFT_CONTROL)
        page.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertEquals(page._pointer, 4)
    }
}
