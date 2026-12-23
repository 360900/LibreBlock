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

    private class Box(val value: String, val lines: List<TextLine>)
    private fun box(value: String) = Box(value, TextWrap.wrap(value, 60, glyphs))

    @Test
    fun wrapping() {
        assertEquals(listOf(TextLine(0, 5), TextLine(6, 11), TextLine(12, 17)), box("hello world again").lines)
        assertEquals(listOf(TextLine(0, 2), TextLine(3, 3)), box("ab\n").lines)
        assertEquals(listOf(TextLine(0, 0)), box("").lines)
        assertEquals(listOf(TextLine(0, 10), TextLine(10, 12)), box("abcdefghijkl").lines)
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
}
