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

class EditBoxTest {
    private var now = 0L

    private fun box(value: String? = null): EditBoxModel {
        val box = EditBoxModel(0, 0, 68, 20, GlyphWidths { 6f }) { now }
        box.setFocused(true, InputType.KEYBOARD_TAB)
        value?.let { box.setValue(it) }
        return box
    }

    private fun EditBoxModel.key(layout: Int, mods: Int = 0) = onKey(WidgetKeyEvent(0, layout, mods))
    private fun EditBoxModel.type(text: String) = text.codePoints().forEach { onChar(it) }

    @Test
    fun geometry() {
        val box = box()
        assertEquals(60, box.innerWidth)
        assertEquals(4, box.textLeft())
        assertEquals(6, box.textTop)
        box.bordered = false
        assertEquals(68, box.innerWidth)
        assertEquals(0, box.textLeft())
        assertEquals(0, box.textTop)
    }

    @Test
    fun `value set before the size shows after resize`() {
        val short = EditBoxModel(0, 0, 0, 20, GlyphWidths { 6f }) { now }
        short.setValue("127.0.0.1")
        assertEquals("", short.visibleText)
        short.resize(68, 20)
        assertEquals(Pair(9, 0), Pair(short.cursor, short.viewStart))
        assertEquals("127.0.0.1", short.visibleText)

        val long = EditBoxModel(0, 0, 0, 20, GlyphWidths { 6f }) { now }
        long.setValue("a".repeat(15))
        long.resize(68, 20)
        assertEquals(5, long.viewStart)
        assertEquals("a".repeat(10), long.visibleText)
    }

    @Test
    fun `E1 E2 typing and deleting`() {
        val box = box()
        box.type("a".repeat(10))
        assertEquals(Pair(10, 0), Pair(box.cursor, box.viewStart))
        box.type("a")
        assertEquals(Pair(11, 1), Pair(box.cursor, box.viewStart))
        box.key(WidgetKeys.KC_BACKSPACE)
        assertEquals("a".repeat(10), box.value)
        assertEquals(Pair(10, 1), Pair(box.cursor, box.viewStart))
        now = 0
        val layout = box.layout()
        assertEquals(listOf(Pair(4, "a".repeat(9))), layout.pieces)
        assertFalse(layout.insertMode)
        assertEquals(59, layout.cursorX)
        assertTrue(layout.cursorShown)
    }

    @Test
    fun `E3 cursor moves and view scrolling`() {
        val box = box("a".repeat(25))
        assertEquals(Triple(25, 25, 15), Triple(box.cursor, box.anchor, box.viewStart))
        repeat(9) { box.key(WidgetKeys.KC_LEFT) }
        assertEquals(Pair(16, 15), Pair(box.cursor, box.viewStart))
        box.key(WidgetKeys.KC_LEFT)
        assertEquals(Pair(15, 5), Pair(box.cursor, box.viewStart))
        box.key(WidgetKeys.KC_HOME)
        assertEquals(Pair(0, 0), Pair(box.cursor, box.viewStart))
        box.key(WidgetKeys.KC_END)
        assertEquals(Pair(25, 15), Pair(box.cursor, box.viewStart))

        val shift = box("a".repeat(25))
        repeat(10) { shift.key(WidgetKeys.KC_LEFT, WidgetKeys.MOD_SHIFT) }
        assertEquals(Triple(15, 25, 5), Triple(shift.cursor, shift.anchor, shift.viewStart))
    }

    @Test
    fun `E6 select all`() {
        val box = box("a".repeat(25))
        assertTrue(box.key(WidgetKeys.KC_A, WidgetKeys.MOD_CTRL))
        assertEquals(Triple(25, 0, 0), Triple(box.cursor, box.anchor, box.viewStart))
        val layout = box.layout()
        assertFalse(layout.cursorOnScreen)
        assertFalse(layout.cursorShown)
        assertEquals(72, layout.cursorX)
        assertEquals(Rect(3, 5, 65, 11), layout.selection)
        assertEquals(listOf(Pair(4, "a".repeat(10))), layout.pieces)
    }

    @Test
    fun `drawing with insert and append cursor`() {
        val box = box("abcdef")
        repeat(3) { box.key(WidgetKeys.KC_LEFT) }
        val layout = box.layout()
        assertEquals(listOf(Pair(4, "abc"), Pair(22, "def")), layout.pieces)
        assertTrue(layout.insertMode)
        assertEquals(22, layout.cursorX)
        assertEquals(Rect(22, 5, 1, 11), Rect(layout.cursorX, box.textTop - 1, 1, 11))

        val append = box("abc").layout()
        assertFalse(append.insertMode)
        assertEquals(23, append.cursorX)
    }

    @Test
    fun `no selection drawn when the anchor clamps onto the cursor`() {
        val box = box("a".repeat(15))
        box.cursor = 5
        box.anchor = 2
        box.viewStart = 5
        val layout = box.layout()
        assertTrue(layout.cursorOnScreen)
        assertNull(layout.selection)
        box.anchor = 9
        assertEquals(Rect(4, 5, 23, 11), box.layout().selection)
    }

    @Test
    fun `scrolling a styled field from its view start`() {
        val glyphs = GlyphWidths { 6f }
        val value = "a".repeat(25)
        assertEquals(15, EditText.scroll(value, 0, 25, 60, glyphs))
        assertEquals(15, EditText.scroll(value, 15, 16, 60, glyphs))
        assertEquals(5, EditText.scroll(value, EditText.scroll(value, 15, 15, 60, glyphs), 15, 60, glyphs))
        assertEquals(0, EditText.scroll(value, 15, 0, 60, glyphs))
        assertEquals(10, EditText.visibleLength(value, 15, 60, glyphs))

        val end = EditText.view(value, 15, 25, 25, 60, 32, glyphs)
        assertEquals(FieldView(15, 25, 61, true, null), end)
        val all = EditText.view(value, 0, 25, 0, 60, 32, glyphs)
        assertEquals(FieldView(0, 10, 60, false, -1..60), all)
        assertEquals(FieldView(5, 15, 60, true, null), EditText.view(value, 5, 15, 25, 60, 32, glyphs))
        assertNull(EditText.view("a".repeat(15), 5, 5, 2, 60, 32, glyphs).selection)
        assertEquals(0..23, EditText.view("a".repeat(15), 5, 5, 9, 60, 32, glyphs).selection)
        assertEquals(18, EditText.view("abcdef", 0, 3, 3, 60, 32, glyphs).cursorX)

        assertEquals(30, EditText.screenX(value, 15, 20, glyphs))
        assertEquals(0, EditText.screenX(value, 15, 3, glyphs))
    }

    @Test
    fun `word moves and deletes`() {
        val box = box("foo  bar baz")
        box.key(WidgetKeys.KC_HOME)
        val right = (0 until 3).map { box.key(WidgetKeys.KC_RIGHT, WidgetKeys.MOD_CTRL); box.cursor }
        assertEquals(listOf(5, 9, 12), right)
        val left = (0 until 3).map { box.key(WidgetKeys.KC_LEFT, WidgetKeys.MOD_CTRL); box.cursor }
        assertEquals(listOf(9, 5, 0), left)

        val delete = box("foo  bar baz")
        delete.key(WidgetKeys.KC_BACKSPACE, WidgetKeys.MOD_CTRL)
        assertEquals("foo  bar ", delete.value)
        assertEquals(9, delete.cursor)
    }

    @Test
    fun `mouse clicks`() {
        val box = EditBoxModel(0, 0, 200, 20, GlyphWidths { 6f }) { now }
        box.setFocused(true)
        box.setValue("foo  bar baz")
        assertEquals(Pair(12, 0), Pair(box.cursor, box.viewStart))
        assertEquals(6, box.indexAt(40.0))
        box.onClick(40.0, doubleClick = true)
        assertEquals(Pair(5, 9), Pair(box.anchor, box.cursor))

        val abc = box("abc")
        abc.onClick(9.9)
        assertEquals(0, abc.cursor)
        abc.onClick(10.0)
        assertEquals(1, abc.cursor)
        abc.onClick(30.0, shift = true)
        assertEquals(Pair(1, 3), Pair(abc.anchor, abc.cursor))
        abc.onDrag(16.0)
        assertEquals(Pair(1, 2), Pair(abc.anchor, abc.cursor))
    }

    @Test
    fun `maximum length and filtering`() {
        val all = box("abcde")
        all.maxLength = 5
        all.key(WidgetKeys.KC_A, WidgetKeys.MOD_CTRL)
        all.type("x")
        assertEquals("x", all.value)

        val full = box("abcde")
        full.maxLength = 5
        full.type("x")
        assertEquals("abcde", full.value)

        val paste = box("ab")
        paste.maxLength = 4
        paste.clipboard = { it("c😀d") }
        paste.key(WidgetKeys.KC_V, WidgetKeys.MOD_CTRL)
        assertEquals("abc", paste.value)

        val filtered = box()
        filtered.clipboard = { it("a\nb§c\uD800d\u007F") }
        filtered.key(WidgetKeys.KC_V, WidgetKeys.MOD_CTRL)
        assertEquals("abcd", filtered.value)
        assertFalse(filtered.onChar(0xA7))
        assertFalse(filtered.onChar(0x1F))
    }

    @Test
    fun `programmatic set reports the argument`() {
        val reported = mutableListOf<String>()
        val box = box()
        box.maxLength = 4
        box.listener = { reported += it }
        box.setValue("abcdef")
        assertEquals("abcd", box.value)
        assertEquals(listOf("abcdef"), reported)
        box.maxLength = 2
        assertEquals("ab", box.value)
        assertEquals(4, box.cursor)
        assertEquals("ab", reported.last())
    }

    @Test
    fun `clipboard and edit mode`() {
        var clipboard = "unchanged"
        val box = box("hello")
        box.setClipboard = { clipboard = it }
        box.key(WidgetKeys.KC_C, WidgetKeys.MOD_CTRL)
        assertEquals("unchanged", clipboard)
        box.key(WidgetKeys.KC_A, WidgetKeys.MOD_CTRL)
        box.key(WidgetKeys.KC_X, WidgetKeys.MOD_CTRL)
        assertEquals("hello", clipboard)
        assertEquals("", box.value)
        assertFalse(box.key(WidgetKeys.KC_TAB))
        assertFalse(box.key(WidgetKeys.KC_UP))
        assertFalse(box.onKey(WidgetKeyEvent(WidgetKeys.SC_ENTER, WidgetKeys.KC_ENTER)))

        val arrow = EditBoxModel(0, 0, 68, 20, GlyphWidths { 6f }) { now }
        arrow.setValue("ab")
        arrow.setFocused(true, InputType.KEYBOARD_ARROW)
        assertFalse(arrow.editMode)
        assertFalse(arrow.onChar('x'.code))
        assertEquals("ab", arrow.value)
        assertFalse(arrow.onKey(WidgetKeyEvent(WidgetKeys.SC_LEFT, WidgetKeys.KC_LEFT)))
        assertTrue(arrow.onKey(WidgetKeyEvent(WidgetKeys.SC_ENTER, WidgetKeys.KC_ENTER)))
        assertTrue(arrow.editMode)
        assertTrue(arrow.onChar('x'.code))
        assertEquals("abx", arrow.value)
        arrow.setFocused(false)
        assertTrue(arrow.editMode)
    }

    @Test
    fun `sprites and colours`() {
        val box = box()
        assertEquals(EditBoxModel.TEXT_FIELD_HIGHLIGHTED, box.sprite(highlighted = false))
        assertFalse(box.layout().hint)
        box.setFocused(false)
        assertEquals(EditBoxModel.TEXT_FIELD, box.sprite(highlighted = false))
        assertTrue(box.layout().hint)
        assertFalse(box.layout().cursorShown)
        box.setFocused(true, InputType.KEYBOARD_ARROW)
        assertEquals(EditBoxModel.TEXT_FIELD, box.sprite(highlighted = false))
        assertEquals(EditBoxModel.TEXT_FIELD_HIGHLIGHTED, box.sprite(highlighted = true))
        assertEquals(0xFFE0E0E0.toInt(), box.textColor)
        box.editable = false
        assertEquals(0xFF707070.toInt(), box.textColor)
        assertTrue(box.layout().hint)
    }

    @Test
    fun blink() {
        now = 1000
        val box = box("abc")
        now = 1299
        assertTrue(box.blink())
        now = 1300
        assertFalse(box.blink())
        now = 1599
        assertFalse(box.blink())
        now = 1600
        assertTrue(box.blink())
        box.type("d")
        now = 1900
        assertFalse(box.blink())
    }

    @Test
    fun `fractional advances are summed before rounding`() {
        val glyphs = GlyphWidths { 1.5f }
        assertEquals(5, glyphs.width("iii"))
        assertEquals(2, glyphs.prefixLength("iii", 4))
        assertEquals(2, glyphs.suffixLength("iii", 4))
        assertEquals(listOf("ddddd", "dd"), TextWrap.wrap("ddddddd", 8, glyphs).map { "ddddddd".substring(it.begin, it.end) })
        assertEquals(2, EditText.visibleLength("iii", 0, 4, glyphs))
        val box = EditBoxModel(0, 0, 6, 20, glyphs).apply {
            bordered = false
            setValue("dddddd")
        }
        assertEquals("dddd", box.visibleText)
        assertEquals(2, box.viewStart)
    }

    @Test
    fun `composition popup placement`() {
        val text = CompositionPopup.place(100, 50, 30, 400, 300)
        assertEquals(listOf(100, 64, 130, 73), text.toList())
        assertEquals(Rect(95, 59, 40, 19), CompositionPopup.background(text))

        val flipped = CompositionPopup.place(380, 285, 30, 400, 300)
        assertEquals(listOf(370, 263, 400, 272), flipped.toList())
        assertEquals(Pair(365, 258), CompositionPopup.background(flipped).let { Pair(it.x, it.y) })
        assertEquals(Rect(112, 63, 1, 11), CompositionPopup.caret(text, 12))
    }
}
