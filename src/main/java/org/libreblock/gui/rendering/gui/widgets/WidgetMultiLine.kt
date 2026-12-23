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

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

class MultiLineEditModel(
    var x: Int,
    var y: Int,
    var width: Int,
    var height: Int,
    val glyphs: GlyphWidths,
    var characterLimit: Int? = null,
    var lineLimit: Int? = null,
) {
    var value = ""
        private set
    var cursor = 0
        private set
    var anchor = 0
        private set
    var lines: List<TextLine> = listOf(TextLine(0, 0))
        private set
    val scroll = ScrollArea(x, y, width, height, step = WHEEL_STEP.toDouble(), barX = x + width)
    var listener: (String) -> Unit = {}
    var clipboard: () -> String = { "" }
    var setClipboard: (String) -> Unit = {}
    private var extending = false
    var focused = false
        private set
    val preedit = CompositionHolder(System::currentTimeMillis)
    var compositions: CompositionSource? = null

    val wrapWidth get() = width - 2 * PADDING
    val selectionStart get() = min(cursor, anchor)
    val selectionEnd get() = max(cursor, anchor)
    val selected get() = value.substring(selectionStart, selectionEnd)
    val cursorLine get() = lines.indexOfFirst { cursor in it }.let { if (it < 0) lines.lastIndex else it }

    private fun line(index: Int) = lines[index.coerceIn(0, lines.lastIndex)]
    private fun lineText(line: TextLine) = value.substring(line.begin, line.end)

    private fun rewrap() {
        lines = TextWrap.wrap(value, wrapWidth, glyphs)
        scroll.contentHeight = LINE_HEIGHT * lines.size + 2 * PADDING
    }

    private fun overLineLimit(text: String) = lineLimit?.let { TextWrap.wrap(text, wrapWidth, glyphs).size > it } == true

    fun setValue(text: String, allowOverflow: Boolean = false) {
        val truncated = characterLimit?.let { if (text.length > it) text.substring(0, it) else text } ?: text
        if (!allowOverflow && overLineLimit(truncated)) return
        value = truncated
        cursor = value.length
        anchor = cursor
        changed()
    }

    private fun changed() {
        rewrap()
        listener(value)
        keepCursorVisible()
    }

    fun insert(text: String) {
        if (text.isEmpty() && selectionStart == selectionEnd) return
        var insert = EditText.filter(text, keepLineBreaks = true)
        characterLimit?.let { insert = EditText.cut(insert, max(0, it - value.length)) }
        val start = selectionStart
        val next = value.substring(0, start) + insert + value.substring(selectionEnd)
        if (overLineLimit(next)) return
        value = next
        cursor = start + insert.length
        anchor = cursor
        changed()
    }

    fun moveCursor(position: Int, extend: Boolean = extending) {
        cursor = position.coerceIn(0, value.length)
        if (!extend) anchor = cursor
        keepCursorVisible()
    }

    private fun previousWordStart(from: Int): Int {
        if (value.isEmpty()) return 0
        var i = from.coerceIn(0, value.length - 1)
        while (i > 0 && Character.isWhitespace(value[i - 1])) i--
        while (i > 0 && !Character.isWhitespace(value[i - 1])) i--
        return i
    }

    private fun nextWordStart(from: Int): Int {
        if (value.isEmpty()) return 0
        var i = from.coerceIn(0, value.length - 1)
        while (i < value.length && !Character.isWhitespace(value[i])) i++
        while (i < value.length && Character.isWhitespace(value[i])) i++
        return i
    }

    private fun delete(position: Int) {
        if (selectionStart != selectionEnd) return insert("")
        val target = position.coerceIn(0, value.length)
        anchor = target
        insert("")
    }

    private fun moveLine(delta: Int) {
        val current = cursorLine
        val column = glyphs.width(value.substring(line(current).begin, cursor)) + LINE_BIAS
        val target = line(current + delta)
        moveCursor(target.begin + glyphs.prefixLength(lineText(target), column))
    }

    fun onKey(event: WidgetKeyEvent): Boolean {
        extending = event.shift
        try {
            when {
                event.isSelectAll -> {
                    cursor = value.length
                    anchor = 0
                }
                event.isCopy -> if (selected.isNotEmpty()) setClipboard(selected)
                event.isPaste -> insert(clipboard())
                event.isCut -> {
                    if (selected.isNotEmpty()) setClipboard(selected)
                    insert("")
                }
                else -> when (event.layout) {
                    WidgetKeys.KC_BACKSPACE -> delete(if (event.control) previousWordStart(cursor) else cursor - 1)
                    WidgetKeys.KC_DELETE -> delete(if (event.control) nextWordStart(cursor) else cursor + 1)
                    WidgetKeys.KC_ENTER, WidgetKeys.KC_KP_ENTER -> insert("\n")
                    WidgetKeys.KC_HOME -> moveCursor(if (event.control) 0 else line(cursorLine).begin)
                    WidgetKeys.KC_END -> moveCursor(if (event.control) value.length else line(cursorLine).end)
                    WidgetKeys.KC_PAGE_UP -> moveCursor(0)
                    WidgetKeys.KC_PAGE_DOWN -> moveCursor(value.length)
                    WidgetKeys.KC_LEFT -> moveCursor(if (event.control) previousWordStart(cursor) else cursor - 1)
                    WidgetKeys.KC_RIGHT -> moveCursor(if (event.control) nextWordStart(cursor) else cursor + 1)
                    WidgetKeys.KC_UP -> if (!event.control) moveLine(-1)
                    WidgetKeys.KC_DOWN -> if (!event.control) moveLine(1)
                    else -> return false
                }
            }
        } finally {
            extending = false
        }
        return true
    }

    fun onChar(codePoint: Int): Boolean {
        if (!EditText.allowed(codePoint)) return false
        insert(String(Character.toChars(codePoint)))
        return true
    }

    fun indexAt(mouseX: Double, mouseY: Double): Int {
        val line = line(floor((mouseY - y - PADDING + scroll.amount) / LINE_HEIGHT).toInt())
        return line.begin + glyphs.prefixLength(lineText(line), floor(mouseX - x - PADDING).toInt())
    }

    fun onClick(mouseX: Double, mouseY: Double, shift: Boolean = false, doubleClick: Boolean = false) {
        moveCursor(indexAt(mouseX, mouseY), shift)
        if (!doubleClick) return
        var start = cursor
        while (start > 0 && !Character.isWhitespace(value[start - 1])) start--
        var end = start
        while (end < value.length && !Character.isWhitespace(value[end])) end++
        anchor = start
        moveCursor(end, true)
    }

    fun onDrag(mouseX: Double, mouseY: Double) = moveCursor(indexAt(mouseX, mouseY), true)

    fun keepCursorVisible() {
        val s = scroll.amount
        val line = cursorLine
        if (cursor <= line((s / LINE_HEIGHT).toInt()).begin) {
            scroll.amount = (LINE_HEIGHT * line).toDouble()
        } else if (cursor > line(((s + height) / LINE_HEIGHT).toInt() - 1).end) {
            scroll.amount = (LINE_HEIGHT * line - height + LINE_HEIGHT + 2 * PADDING).toDouble()
        }
    }

    /** Cursor position before the scroll offset */
    fun cursorPosition(): Pair<Int, Int> {
        val line = cursorLine
        return Pair(x + PADDING + glyphs.width(value.substring(line(line).begin, cursor)), y + PADDING + LINE_HEIGHT * line)
    }

    /** Gains text input on focus and loses it on unfocus while a screen is open (spec other/gaps-8 statement 12.3). */
    fun setFocused(focused: Boolean) {
        this.focused = focused
        val source = compositions ?: return
        source.textInputChanged(preedit)
        if (source.screenOpen) preedit.receive(if (focused) source.stored else null)
    }

    /** The popup anchor of statements 13 and 14: the unscrolled cursor, so it sits the scroll amount below the visible one. */
    fun compositionAnchor(): Pair<Int, Int>? = if (preedit.composition == null) null else cursorPosition()

    companion object {
        /** Highlights (line, left, right) of the selection [start] to [end]: from its start to its end on each line, or to [boxRight] while it continues on later lines (ui/widgets statement 66); [width] measures a range of the text. */
        fun selectionSpans(lines: List<TextLine>, start: Int, end: Int, textLeft: Int, boxRight: Int, width: (Int, Int) -> Int): List<Triple<Int, Int, Int>> {
            val spans: MutableList<Triple<Int, Int, Int>> = mutableListOf()
            if (start >= end) return spans
            for ((index, line) in lines.withIndex()) {
                if (end < line.begin) break
                if (start > line.end) continue
                val left = textLeft + width(line.begin, max(start, line.begin))
                val right = if (end > line.end) boxRight else textLeft + width(line.begin, end)
                if (right > left) spans += Triple(index, left, right)
            }
            return spans
        }

        const val PADDING = 4
        const val LINE_HEIGHT = 9
        const val WHEEL_STEP = 4
        const val LINE_BIAS = 2
        const val TEXT_COLOR = 0xFFE0E0E0.toInt()
        const val CURSOR_COLOR = 0xFFD0D0D0.toInt()
        const val PLACEHOLDER_COLOR = 0xCCE0E0E0.toInt()
        const val LIMIT_COLOR = 0xFFA0A0A0.toInt()
        const val CHARACTER_LIMIT = "gui.multiLineEditBox.character_limit"
    }
}
