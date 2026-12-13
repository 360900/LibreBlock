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
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

private fun renderer() = GuiRenderTestUtil.create().apply {
    val input = InputManager::class.java.allocate()
    InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set())
    context::input.forceSet(input)
}

@Test(groups = ["font", "gui"])
class EditTextInputTest {

    private class Box(value: String, maxLength: Int, filter: (String) -> String = EditScreenSpec::filterLine, accept: (String, String) -> Boolean = { _, _ -> true }) :
        EditTextInput(GuiRenderTestUtil.create(), value, maxLength, TextRenderProperties(shadow = false), filter = filter, accept = accept) {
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
}
