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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.util.system.SystemUtil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

object EditText {

    fun allowed(codePoint: Int) = codePoint != 0xA7 && codePoint >= 0x20 && codePoint != 0x7F

    fun filter(text: String, keepLineBreaks: Boolean = false) = buildString {
        for (char in text) if (allowed(char.code) || (keepLineBreaks && char == '\n')) append(char)
    }

    fun stripUnpairedSurrogates(text: String) = buildString {
        var i = 0
        while (i < text.length) {
            val char = text[i]
            if (Character.isHighSurrogate(char) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1])) {
                append(char).append(text[i + 1])
                i += 2
                continue
            }
            if (!Character.isSurrogate(char)) append(char)
            i++
        }
    }

    fun cut(text: String, room: Int): String {
        if (text.length <= room) return text
        val end = if (room > 0 && Character.isHighSurrogate(text[room - 1])) room - 1 else room
        return text.substring(0, end)
    }

    fun nextWord(text: String, from: Int): Int {
        val index = text.indexOf(' ', from)
        if (index < 0) return text.length
        var i = index
        while (i < text.length && text[i] == ' ') i++
        return i
    }

    fun previousWord(text: String, from: Int): Int {
        var i = from
        while (i > 0 && text[i - 1] == ' ') i--
        while (i > 0 && text[i - 1] != ' ') i--
        return i
    }

    fun offsetByCodePoints(text: String, from: Int, count: Int): Int {
        var i = from
        repeat(kotlin.math.abs(count)) {
            if (count > 0) {
                if (i >= text.length) return i
                i += Character.charCount(Character.codePointAt(text, i))
            } else {
                if (i <= 0) return i
                i -= Character.charCount(Character.codePointBefore(text, i))
            }
        }
        return i
    }

    /** Length of the visible text of [value] from [viewStart] in a box [width] wide (ui/widgets statement 48). */
    fun visibleLength(value: String, viewStart: Int, width: Int, glyphs: GlyphWidths) = glyphs.prefixLength(value.substring(viewStart.coerceIn(0, value.length)), width)

    /** The view start after scrolling to [position] (ui/widgets statement 49). */
    fun scroll(value: String, viewStart: Int, position: Int, width: Int, glyphs: GlyphWidths): Int {
        var start = min(viewStart, value.length)
        val end = start + visibleLength(value, start, width, glyphs)
        if (position == start) start -= glyphs.suffixLength(value, width)
        if (position > end) start += position - end else if (position <= start) start = position
        return start.coerceIn(0, value.length)
    }

    /** X of the character at [index] from the text left, an index before the view start at the text left (suggestion list and usage of ui/screens statements 57 and 58). */
    fun screenX(value: String, viewStart: Int, index: Int, glyphs: GlyphWidths): Int {
        val start = viewStart.coerceIn(0, value.length)
        return glyphs.width(value.substring(start, index.coerceIn(start, value.length)))
    }

    /** The view of a borderless box [width] wide, x from its text left (ui/widgets statement 57 steps 3 to 6 and 10). */
    fun view(value: String, viewStart: Int, cursor: Int, anchor: Int, width: Int, maxLength: Int, glyphs: GlyphWidths): FieldView {
        val start = viewStart.coerceIn(0, value.length)
        val visible = value.substring(start, start + visibleLength(value, start, width, glyphs))
        val r = cursor - start
        val onScreen = r in 0..visible.length
        val insertMode = cursor < value.length || value.length >= maxLength
        val d = if (visible.isEmpty()) 0 else glyphs.width(if (onScreen) visible.substring(0, r) else visible) + 1
        val cursorX = when {
            !onScreen -> if (r > 0) width else 0
            insertMode -> d - 1
            else -> d
        }
        val a = (anchor - start).coerceIn(0, visible.length)
        val selection = if (a == r) null else {
            val x0 = min(cursorX, width)
            val x1 = min(glyphs.width(visible.substring(0, a)) - 1, width)
            IntRange(min(x0, x1), max(x0, x1))
        }
        return FieldView(start, start + visible.length, cursorX, onScreen, selection)
    }

    fun blink(sinceFocusMs: Long) = (sinceFocusMs / BLINK_MS) % 2 == 0L

    const val BLINK_MS = 300L
}

class EditBoxModel(
    var x: Int,
    var y: Int,
    var width: Int,
    var height: Int,
    val glyphs: GlyphWidths,
    var clock: () -> Long = System::currentTimeMillis,
) {
    var value = ""
        private set
    var cursor = 0
        internal set
    var anchor = 0
        internal set
    var viewStart = 0
        internal set
    var maxLength = DEFAULT_MAX_LENGTH
        set(value) {
            field = value
            if (this.value.length > value) {
                this.value = this.value.substring(0, value)
                listener(this.value)
            }
        }
    var bordered = true

    /** Setting the flag while focused hands text input over (spec other/gaps-8 statement 12.2.4). */
    var editable = true
        set(value) {
            field = value
            if (focused) textInput(value && editMode)
        }
    var centred = false
    var shadow = true
    var invert = true

    /** Switching edit mode while focused and editable gains or loses text input (statement 12.2.3). */
    var editMode = true
        set(value) {
            val changed = field != value
            field = value
            if (changed && focused && editable) textInput(value)
        }
    var focused = false
        private set

    /** A box may refuse to lose focus (ui/widgets statement 46). */
    var canLoseFocus = true
    val preedit = CompositionHolder { clock() }
    var compositions: CompositionSource? = null
    var active = true
    var maxPixelWidth: Int? = null
    var suggestion: String? = null
    var listener: (String) -> Unit = {}
    /** Hands over the text to paste, at once or later. */
    var clipboard: ((String) -> Unit) -> Unit = SystemUtil::paste
    var setClipboard: (String) -> Unit = { if (it.isNotEmpty()) SystemUtil.api?.setClipboard(it) }
    private var focusTime = 0L
    private var extending = false

    val innerWidth get() = if (bordered) width - 2 * BORDER else width
    val textTop get() = if (bordered) y + (height - 8) / 2 else y
    val visibleText get() = value.substring(viewStart.coerceAtMost(value.length)).let { it.substring(0, glyphs.prefixLength(it, innerWidth)) }
    val selectionStart get() = min(cursor, anchor).coerceAtMost(value.length)
    val selectionEnd get() = max(cursor, anchor).coerceAtMost(value.length)
    val selected get() = value.substring(selectionStart, selectionEnd)
    val editing get() = focused && editMode
    val capturesText get() = active && editable && editing

    fun textLeft(visible: String = visibleText) = when {
        centred -> x + (width - glyphs.width(visible)) / 2
        bordered -> x + BORDER
        else -> x
    }

    /** A focus or unfocus request (ui/widgets statement 46, spec other/gaps-8 statements 12.2.1 and 12.2.2). */
    fun setFocused(focused: Boolean, inputType: InputType = InputType.MOUSE) {
        if (!focused) {
            if (!canLoseFocus) return
            this.focused = false
            editMode = true
            if (editable) textInput(false)
            return
        }
        if (!this.focused) {
            focusTime = clock()
            editMode = inputType != InputType.KEYBOARD_ARROW
        }
        this.focused = true
        if (editable) textInput(editMode)
    }

    /** Text input gained delivers the stored last composition, lost delivers none, only while a screen is open (statement 12.1). */
    private fun textInput(gains: Boolean) {
        val source = compositions ?: return
        source.textInputChanged(preedit, gains)
        if (source.screenOpen) preedit.receive(if (gains) source.stored else null)
    }

    fun setValue(text: String) {
        value = if (text.length > maxLength) text.substring(0, maxLength) else text
        moveCursor(value.length, false)
        listener(text)
    }

    /** Sets the size and scrolls the view from the start to the cursor (statement 49), so a value set before the box had its size shows. */
    fun resize(width: Int, height: Int) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        viewStart = 0
        scrollTo(cursor)
    }

    private fun scrollTo(position: Int) {
        viewStart = EditText.scroll(value, viewStart, position, innerWidth, glyphs)
    }

    fun setAnchor(position: Int) {
        anchor = position.coerceIn(0, value.length)
        scrollTo(anchor)
    }

    fun moveCursor(position: Int, extend: Boolean = extending) {
        cursor = position.coerceIn(0, value.length)
        scrollTo(cursor)
        if (!extend) setAnchor(cursor)
    }

    fun insert(text: String) {
        val room = maxLength - value.length + (selectionEnd - selectionStart)
        if (room <= 0) return
        val insert = EditText.cut(EditText.filter(text), room)
        val start = selectionStart
        val next = value.substring(0, start) + insert + value.substring(selectionEnd)
        maxPixelWidth?.let { if (glyphs.width(next) > it && glyphs.width(next) > glyphs.width(value)) return }
        value = next
        moveCursor(start + insert.length, false)
        listener(value)
    }

    private fun deleteTo(position: Int) {
        if (!editable || value.isEmpty()) return
        if (selectionStart != selectionEnd) return insert("")
        val target = position.coerceIn(0, value.length)
        val start = min(target, cursor)
        val end = max(target, cursor)
        if (start == end) return
        value = value.removeRange(start, end)
        moveCursor(start, false)
        listener(value)
    }

    fun onKey(event: WidgetKeyEvent): Boolean {
        if (!active) return false
        if (!editMode) {
            if (!event.isSelection) return false
            editMode = true
            return true
        }
        extending = event.shift
        try {
            when {
                event.isSelectAll -> {
                    moveCursor(value.length, false)
                    setAnchor(0)
                }
                event.isCopy -> if (selected.isNotEmpty()) setClipboard(selected)
                event.isPaste -> if (editable) clipboard { if (editable) insert(EditText.stripUnpairedSurrogates(it)) }
                event.isCut -> {
                    if (selected.isNotEmpty()) setClipboard(selected)
                    if (editable) insert("")
                }
                else -> when (event.layout) {
                    WidgetKeys.KC_BACKSPACE -> deleteTo(if (event.control) EditText.previousWord(value, cursor) else EditText.offsetByCodePoints(value, cursor, -1))
                    WidgetKeys.KC_DELETE -> deleteTo(if (event.control) EditText.nextWord(value, cursor) else EditText.offsetByCodePoints(value, cursor, 1))
                    WidgetKeys.KC_HOME -> moveCursor(0)
                    WidgetKeys.KC_END -> moveCursor(value.length)
                    WidgetKeys.KC_LEFT -> moveCursor(if (event.control) EditText.previousWord(value, cursor) else EditText.offsetByCodePoints(value, cursor, -1))
                    WidgetKeys.KC_RIGHT -> moveCursor(if (event.control) EditText.nextWord(value, cursor) else EditText.offsetByCodePoints(value, cursor, 1))
                    else -> return false
                }
            }
        } finally {
            extending = false
        }
        return true
    }

    fun onChar(codePoint: Int): Boolean {
        if (!capturesText) return false
        if (!EditText.allowed(codePoint)) return false
        insert(String(Character.toChars(codePoint)))
        return true
    }

    fun indexAt(mouseX: Double): Int {
        val column = min(floor(mouseX).toInt() - textLeft(), innerWidth)
        val text = value.substring(viewStart.coerceAtMost(value.length))
        return viewStart + glyphs.prefixLength(text, column)
    }

    fun onClick(mouseX: Double, shift: Boolean = false, doubleClick: Boolean = false) {
        editMode = true
        val index = indexAt(mouseX)
        if (doubleClick) {
            moveCursor(EditText.previousWord(value, index), false)
            moveCursor(EditText.nextWord(value, index), true)
            return
        }
        moveCursor(index, shift)
    }

    fun onDrag(mouseX: Double) = moveCursor(indexAt(mouseX), true)

    fun blink() = EditText.blink(clock() - focusTime)

    fun sprite(highlighted: Boolean) = if (editing || highlighted) TEXT_FIELD_HIGHLIGHTED else TEXT_FIELD

    var editableColor = EDITABLE_COLOR
    val textColor get() = if (editable) editableColor else UNEDITABLE_COLOR

    fun layout(): EditBoxLayout {
        val visible = visibleText
        val left = textLeft(visible)
        val top = textTop
        val r = cursor - viewStart
        val onScreen = r in 0..visible.length
        val insertMode = cursor < value.length || value.length >= maxLength
        val pieces: MutableList<Pair<Int, String>> = mutableListOf()
        var d = left
        if (visible.isNotEmpty()) {
            val first = if (onScreen) visible.substring(0, r) else visible
            pieces += Pair(left, first)
            d = left + glyphs.width(first) + 1
        }
        var cursorX = when {
            !onScreen -> if (r > 0) left + width else left
            else -> d
        }
        if (onScreen && insertMode) {
            d--
            cursorX = d
        }
        if (onScreen && r < visible.length) pieces += Pair(d, visible.substring(r))
        val hint = visible.isEmpty() && !editing
        val a = (anchor - viewStart).coerceIn(0, visible.length)
        val selection = if (a != r) {
            val hx = left + glyphs.width(visible.substring(0, a))
            val x0 = min(cursorX, x + width)
            val x1 = min(hx - 1, x + width)
            Rect(min(x0, x1), top - 1, max(x0, x1) - min(x0, x1), 11)
        } else null
        val cursorShown = editing && onScreen && blink()
        return EditBoxLayout(pieces, d, cursorX, insertMode, onScreen, cursorShown, selection, hint)
    }

    companion object {
        const val DEFAULT_MAX_LENGTH = 32
        const val BORDER = 4
        const val WIDTH = 150
        const val HEIGHT = 20
        const val EDITABLE_COLOR = 0xFFE0E0E0.toInt()
        const val UNEDITABLE_COLOR = 0xFF707070.toInt()
        const val SUGGESTION_COLOR = 0xFF808080.toInt()
        const val HINT_COLOR = 0x555555
        const val SELECTION_COLOR = 0xFF0000FF.toInt()
        val TEXT_FIELD = minecraft("widget/text_field")
        val TEXT_FIELD_HIGHLIGHTED = minecraft("widget/text_field_highlighted")
    }
}

/** The visible range [start] to [end] of a box's value, its cursor x and the selection's x span. */
data class FieldView(val start: Int, val end: Int, val cursorX: Int, val cursorOnScreen: Boolean, val selection: IntRange?)

data class EditBoxLayout(
    val pieces: List<Pair<Int, String>>,
    val d: Int,
    val cursorX: Int,
    val insertMode: Boolean,
    val cursorOnScreen: Boolean,
    val cursorShown: Boolean,
    val selection: Rect?,
    val hint: Boolean,
)

object CompositionPopup {
    const val INPUT_HEIGHT = 10
    const val GAP = 4
    const val PADDING = 5
    const val TEXT_HEIGHT = 9
    val SPRITE = minecraft("widget/preedit")

    /** Text rectangle (left, top, right, bottom) of the popup */
    fun place(cursorX: Int, inputTop: Int, textWidth: Int, guiWidth: Int, guiHeight: Int): IntArray {
        var left = cursorX
        var right = left + textWidth
        if (right > guiWidth) {
            left = guiWidth - textWidth
            right = guiWidth
        }
        var bottom = inputTop + INPUT_HEIGHT + GAP + TEXT_HEIGHT
        if (bottom > guiHeight) bottom = inputTop - GAP - TEXT_HEIGHT
        return intArrayOf(left, bottom - TEXT_HEIGHT, right, bottom)
    }

    fun background(text: IntArray) = Rect(text[0] - PADDING, text[1] - PADDING, text[2] - text[0] + 2 * PADDING, TEXT_HEIGHT + 2 * PADDING)

    fun caret(text: IntArray, widthBeforeCaret: Int) = Rect(text[0] + widthBeforeCaret, text[1] - 1, 1, 11)
}
