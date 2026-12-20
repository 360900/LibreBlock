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

package org.libreblock.gui.rendering.gui.widgets

import org.junit.jupiter.api.Test
import kotlin.test.*

class MultiLineEditBoxTest {
    private val glyphs = GlyphWidths { 6f }

    private fun box(value: String, height: Int = 100, limit: Int? = null) = MultiLineEditModel(0, 0, 68, height, glyphs, characterLimit = limit).apply { setValue(value) }
    private fun MultiLineEditModel.key(layout: Int, mods: Int = 0) = onKey(WidgetKeyEvent(0, layout, mods))

    @Test
    fun wrapping() {
        assertEquals(listOf(TextLine(0, 5), TextLine(6, 11), TextLine(12, 17)), box("hello world again").lines)
        assertEquals(listOf(TextLine(0, 2), TextLine(3, 3)), box("ab\n").lines)
        assertEquals(listOf(TextLine(0, 0)), box("").lines)
        assertEquals(listOf(TextLine(0, 10), TextLine(10, 12)), box("abcdefghijkl").lines)
    }

    @Test
    fun `line moves keep the pixel column`() {
        val box = box("hello world again")
        assertEquals(17, box.cursor)
        box.key(WidgetKeys.KC_UP)
        assertEquals(11, box.cursor)
        box.key(WidgetKeys.KC_UP)
        assertEquals(5, box.cursor)
        box.key(WidgetKeys.KC_DOWN)
        assertEquals(11, box.cursor)
        assertTrue(box.key(WidgetKeys.KC_DOWN, WidgetKeys.MOD_CTRL))
        assertEquals(11, box.cursor)
    }

    @Test
    fun `home end and page keys`() {
        val box = box("hello world again")
        box.key(WidgetKeys.KC_UP)
        box.key(WidgetKeys.KC_HOME)
        assertEquals(6, box.cursor)
        box.key(WidgetKeys.KC_END)
        assertEquals(11, box.cursor)
        box.key(WidgetKeys.KC_HOME, WidgetKeys.MOD_CTRL)
        assertEquals(0, box.cursor)
        box.key(WidgetKeys.KC_PAGE_DOWN)
        assertEquals(17, box.cursor)
        box.key(WidgetKeys.KC_PAGE_UP)
        assertEquals(0, box.cursor)
        assertFalse(box.key(WidgetKeys.KC_TAB))
    }

    @Test
    fun `word delete and limits`() {
        val box = box("hello world again")
        box.key(WidgetKeys.KC_BACKSPACE, WidgetKeys.MOD_CTRL)
        assertEquals("hello world ", box.value)
        assertEquals(12, box.cursor)

        val limited = box("abcdefghij", limit = 10)
        limited.onClick(4.0 + 12, 4.0)
        limited.onClick(4.0 + 24, 4.0, shift = true)
        assertEquals(Pair(2, 4), Pair(limited.selectionStart, limited.selectionEnd))
        limited.onChar('X'.code)
        assertEquals("abefghij", limited.value)
        assertEquals(2, limited.cursor)

        val lines = MultiLineEditModel(0, 0, 68, 100, glyphs, lineLimit = 2).apply { setValue("a\nb") }
        lines.key(WidgetKeys.KC_ENTER)
        assertEquals("a\nb", lines.value)
        lines.key(WidgetKeys.KC_BACKSPACE)
        lines.key(WidgetKeys.KC_ENTER)
        assertEquals("a\n", lines.value)
    }

    @Test
    fun `keeping the cursor visible`() {
        val box = box(('a'..'j').joinToString("\n"), height = 40)
        assertEquals(19, box.value.length)
        assertEquals(19, box.cursor)
        assertEquals(58, box.scroll.maxScroll)
        assertEquals(58.0, box.scroll.amount)
        box.key(WidgetKeys.KC_HOME, WidgetKeys.MOD_CTRL)
        assertEquals(0, box.cursor)
        assertEquals(0.0, box.scroll.amount)
    }

    @Test
    fun `editing keys`() {
        val box = box("ab")
        box.key(WidgetKeys.KC_ENTER)
        box.onChar('c'.code)
        assertEquals("ab\nc", box.value)
        box.key(WidgetKeys.KC_A, WidgetKeys.MOD_CTRL)
        assertEquals(Pair(0, 4), Pair(box.anchor, box.cursor))
        var clipboard = ""
        box.setClipboard = { clipboard = it }
        box.key(WidgetKeys.KC_C, WidgetKeys.MOD_CTRL)
        assertEquals("ab\nc", clipboard)
        box.clipboard = { "x\ny§" }
        box.key(WidgetKeys.KC_V, WidgetKeys.MOD_CTRL)
        assertEquals("x\ny", box.value)
        box.key(WidgetKeys.KC_LEFT)
        box.key(WidgetKeys.KC_LEFT, WidgetKeys.MOD_SHIFT)
        assertEquals("\n", box.selected)
        box.key(WidgetKeys.KC_DELETE)
        assertEquals("xy", box.value)
    }

    @Test
    fun `a selection continuing on later lines runs to the box's right edge`() {
        val box = box("hello world again")
        val width = { begin: Int, end: Int -> glyphs.width(box.value.substring(begin, end)) }
        fun spans(start: Int, end: Int) = MultiLineEditModel.selectionSpans(box.lines, start, end, 4, 68, width)
        assertEquals(listOf(Triple(0, 16, 68), Triple(1, 4, 68), Triple(2, 4, 16)), spans(2, 14))
        assertEquals(listOf(Triple(0, 10, 22)), spans(1, 3))
        assertEquals(listOf(Triple(0, 4, 34)), spans(0, 5))
        assertEquals(listOf(Triple(0, 22, 68)), spans(3, 6))
        assertEquals(emptyList(), spans(4, 4))
    }

    @Test
    fun `double click selects the word`() {
        val box = box("foo bar baz")
        box.onClick(4.0 + 6 * 5, 4.0, doubleClick = true)
        assertEquals(Pair(4, 7), Pair(box.anchor, box.cursor))
        assertEquals(Pair(4 + 42, 4), box.cursorPosition())
    }
}
