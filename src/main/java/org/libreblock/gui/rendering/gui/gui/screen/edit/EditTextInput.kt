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
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.SelectionHighlight
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.CursorRequestTracker
import org.libreblock.gui.rendering.gui.widgets.EditText
import org.libreblock.gui.rendering.gui.widgets.MultiLineEditModel
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.TextLine
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import kotlin.math.floor

/** Edit box whose insertions pass [filter] and whose edits [accept] may reject; [multiline] boxes wrap, scroll and insert a line feed on Enter. */
open class EditTextInput(
    guiRenderer: GUIRenderer,
    value: String,
    maxLength: Int,
    properties: TextRenderProperties,
    val multiline: Boolean = false,
    val visibleLines: Int = EditScreenSpec.MAX_LINES,
    var filter: (String) -> String = EditScreenSpec::filterLine,
    var accept: (old: String, new: String) -> Boolean = { _, _ -> true },
    var insertion: ((text: String, start: Int, end: Int, insert: String) -> String?)? = null,
    var typed: ((text: String, cursor: Int, char: Char) -> Boolean)? = null,
    var onCursorMove: () -> Unit = {},
    onChange: () -> Unit = {},
    private val narration: String? = null,
    scrolls: Boolean = false,
) : TextInputElement(guiRenderer, value, maxLength, editable = true, onChangeCallback = onChange, background = null, properties = properties, scrolls = scrolls && !multiline), NarratableWidget {
    private val scroll = ScrollArea(0, 0, 0, 0, step = MultiLineEditModel.WHEEL_STEP.toDouble(), barX = 0)
    private val bar = ListScrollBar(guiRenderer, { scroll }) {
        cacheUpToDate = false
        parent?.onChildChange(this)
    }

    /** The cursor a running [replace] puts down, so change listeners already see it. */
    private var replacedPointer = -1

    init {
        cursor.color = properties.fallbackColor
        if (multiline) {
            keepsSize = true
            textElement.properties = textElement.properties.copy(wordWrap = true)
            textElement.highlight = false
        }
    }

    /** A multi-line text wraps at the box's width and keeps all its lines, also past the window. */
    override var prefMaxSize: Vec2f
        get() = super.prefMaxSize
        set(value) {
            super.prefMaxSize = value
            if (!multiline) return
            textElement.prefMaxSize = Vec2f(value.x, 1.0E9f)
            textElement.forceSilentApply()
            forceSilentApply()
        }

    val selectionStart get() = if (textElement.marked) textElement.markStartPosition else _pointer
    val selectionEnd get() = if (textElement.marked) textElement.markEndPosition else _pointer

    private fun visualRanges(text: String): List<IntRange> {
        if (text.isEmpty()) return listOf(0..0)
        val lines = textElement.info.lines
        if (lines.isEmpty()) return listOf(0..text.length)
        val result = ArrayList<IntRange>(lines.size + 1)
        var pos = 0
        for (line in lines) {
            val len = line.text.message.length
            val start = pos
            val end = (pos + len).coerceAtMost(text.length)
            result += start..end
            pos = end
            if (pos < text.length && (text[pos] == '\n' || text[pos] == ' ')) pos++
        }
        if (text.endsWith('\n')) result += text.length..text.length
        return result
    }

    private fun lineWidth(text: String) = if (text.isEmpty()) 0.0f else TextElement(guiRenderer, TextComponent(text), background = null, properties = textElement.properties.copy(wordWrap = false)).size.x

    private val lineHeight get() = textElement.properties.lineHeight
    private val viewHeight get() = visibleLines * lineHeight.toInt() + 2 * MultiLineEditModel.PADDING

    private fun lineOf(ranges: List<IntRange>, pointer: Int): Int {
        for (i in ranges.indices) {
            if (pointer in ranges[i]) return i
        }
        return (ranges.size - 1).coerceAtLeast(0)
    }

    private fun syncScroll(total: Int) {
        scroll.y = -MultiLineEditModel.PADDING
        scroll.height = viewHeight
        scroll.contentHeight = total * lineHeight.toInt() + 2 * MultiLineEditModel.PADDING
        scroll.barX = prefMaxSize.x.toInt() + MultiLineEditModel.PADDING
        scroll.amount = scroll.amount.coerceIn(0.0, scroll.maxScroll.toDouble())
    }

    private fun keepCursorVisible() {
        if (!multiline) return
        val ranges = visualRanges(value)
        syncScroll(ranges.size)
        val pointer = _pointer.coerceIn(0, value.length)
        val line = lineOf(ranges, pointer)
        val topLine = (scroll.amount / lineHeight).toInt().coerceIn(0, ranges.size - 1)
        if (pointer <= ranges[topLine].first) {
            scroll.amount = (line * lineHeight).toDouble()
        } else {
            val bottomLine = (((scroll.amount + scroll.height) / lineHeight).toInt() - 1).coerceIn(0, ranges.size - 1)
            if (pointer > ranges[bottomLine].last) scroll.amount = (line * lineHeight - scroll.height + lineHeight + 2 * MultiLineEditModel.PADDING).toDouble()
        }
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        if (multiline) {
            val text = value
            val ptr = _pointer.coerceIn(0, text.length)
            val ranges = visualRanges(text)
            val line = lineOf(ranges, ptr)
            val start = ranges[line].first.coerceAtMost(ptr)
            cursorOffset = Vec2f(lineWidth(text.substring(start, ptr)), line * lineHeight)
            syncScroll(ranges.size)
        }
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!multiline) return super.forceRender(offset, consumer, options)
        val ranges = visualRanges(value)
        val total = ranges.size
        syncScroll(total)
        val lineHeight = this.lineHeight
        val height = scroll.height
        val scrollY = scroll.amount.toFloat()
        val boxLeft = offset.x - MultiLineEditModel.PADDING
        val boxTop = offset.y - MultiLineEditModel.PADDING
        val clipped = consumer.scissor(boxLeft + 1.0f, boxTop + 1.0f, boxLeft + prefMaxSize.x + 2 * MultiLineEditModel.PADDING - 1.0f, boxTop + height - 1.0f)
        val topLine = ((scroll.amount - MultiLineEditModel.PADDING) / lineHeight).toInt().coerceIn(0, total - 1)
        val endLine = ((scroll.amount + height) / lineHeight).toInt().coerceIn(topLine, total - 1)
        val text = value
        for (i in topLine..endLine) {
            val range = ranges[i]
            val slice = text.substring(range.first, range.last)
            if (slice.isNotEmpty()) {
                val lineEl = TextElement(guiRenderer, TextComponent(slice), background = null, properties = textElement.properties)
                lineEl.render(offset + Vec2f(0.0f, i * lineHeight - scrollY), clipped, options)
            }
        }
        renderSelection(ranges, offset, clipped, scrollY, options)
        val cursorLine = (cursorOffset.y / lineHeight).toInt()
        if (caretShown && cursorLine in topLine..endLine) renderCaret(offset + Vec2f(cursorOffset.x, cursorOffset.y - scrollY), clipped, options)
        registerPreedit(offset)
        bar.draw(HudCanvas(guiRenderer, offset, consumer, options))
    }

    /** The selection on the visible lines, running to the box's right edge, 4 pixels past the text area, while it continues on later lines (ui/widgets statement 66). */
    private fun renderSelection(ranges: List<IntRange>, offset: Vec2f, consumer: GuiVertexConsumer, scrollY: Float, options: GUIVertexOptions?) {
        if (!textElement.marked) return
        val text = value
        val lineHeight = this.lineHeight
        val lines = ranges.map { TextLine(it.first, it.last) }
        for ((line, left, right) in MultiLineEditModel.selectionSpans(lines, selectionStart, selectionEnd, 0, prefMaxSize.x.toInt() + MultiLineEditModel.PADDING) { begin, end -> lineWidth(text.substring(begin, end)).toInt() }) {
            SelectionHighlight.render(context.textures.whiteTexture, offset + Vec2f(left.toFloat(), line * lineHeight - scrollY), Vec2f((right - left).toFloat(), lineHeight), consumer, options)
        }
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (!multiline) return super.onScroll(position, scrollOffset)
        syncScroll(visualRanges(value).size)
        if (!scroll.canScroll) return false
        scroll.wheel(scrollOffset.y.toDouble())
        cacheUpToDate = false
        parent?.onChildChange(this)
        return true
    }

    override fun insert(string: String) {
        if (!editable) return
        val old = value
        val start = selectionStart.coerceIn(0, old.length)
        val end = selectionEnd.coerceIn(start, old.length)
        val custom = insertion
        val new: String
        val pointer: Int
        if (custom != null) {
            new = custom(old, start, end, string) ?: return
            pointer = start + (new.length - (old.length - (end - start)))
        } else {
            val filtered = filter(string)
            val inserted = EditText.cut(filtered, maxOf(maxLength - old.length + end - start, 0))
            new = old.substring(0, start) + inserted + old.substring(end)
            pointer = start + inserted.length
        }
        if (!accept(old, new)) return
        replace(new, pointer)
    }

    fun replace(value: String, pointer: Int = value.length) {
        textElement.unmark()
        val target = pointer.coerceIn(0, value.length)
        replacedPointer = target
        try {
            _set(value)
        } finally {
            replacedPointer = -1
        }
        _pointer = target
        follow()
        forceApply()
        keepCursorVisible()
        onCursorMove()
    }

    override fun onChange() {
        if (replacedPointer >= 0) {
            _pointer = replacedPointer
            follow()
        }
        super.onChange()
    }

    fun moveToEnd() {
        textElement.unmark()
        _pointer = value.length
        follow()
        keepCursorVisible()
        forceApply()
        onCursorMove()
    }

    private fun currentAnchor(): Int = if (!textElement.marked) _pointer else if (textElement.markStartPosition == _pointer) textElement.markEndPosition else textElement.markStartPosition

    private fun moveCursor(target: Int, select: Boolean) {
        val clamped = target.coerceIn(0, value.length)
        if (select) {
            val anchor = currentAnchor()
            _pointer = clamped
            if (anchor == _pointer) textElement.unmark() else textElement.mark(anchor, _pointer)
        } else {
            textElement.unmark()
            _pointer = clamped
        }
        if (multiline) keepCursorVisible() else follow(select)
        forceApply()
        onCursorMove()
    }

    private fun moveVertical(delta: Int, select: Boolean) {
        val text = value
        val ranges = visualRanges(text)
        val currentLine = lineOf(ranges, _pointer)
        val targetLine = (currentLine + delta).coerceIn(0, ranges.size - 1)
        val targetX = cursorOffset.x + 2.0f
        val range = ranges[targetLine]
        var best = range.first
        for (i in range.first..range.last) {
            if (lineWidth(text.substring(range.first, i)) <= targetX) best = i else break
        }
        moveCursor(best, select)
    }

    override fun onCharPress(char: Int): Boolean {
        if (!editable || !editMode) return true
        val guard = typed
        if (guard != null && (char > 0xFFFF || !guard(value, _pointer, char.toChar()))) return true
        insert(String(Character.toChars(char)))
        forceApply()
        return true
    }

    override fun moveTo(target: Int, extend: Boolean) = moveCursor(target, extend)

    /** Multi-line boxes take the line under the press first (ui/widgets statement 65). */
    override fun indexAt(position: Vec2f): Int {
        if (!multiline) return super.indexAt(position)
        val ranges = visualRanges(value)
        syncScroll(ranges.size)
        val range = ranges[(floor((position.y + scroll.amount) / lineHeight).toInt()).coerceIn(0, ranges.size - 1)]
        return range.first + prefixLength(value.substring(range.first, range.last), floor(position.x))
    }

    private fun step(right: Boolean): Int =
        if (multiline) _pointer + (if (right) 1 else -1) else EditText.offsetByCodePoints(value, _pointer, if (right) 1 else -1)

    private fun word(right: Boolean): Int = when {
        multiline && right -> EditScreenSpec.wordBoundaryRight(value, _pointer)
        multiline -> EditScreenSpec.wordBoundaryLeft(value, _pointer)
        right -> EditText.nextWord(value, _pointer)
        else -> EditText.previousWord(value, _pointer)
    }

    /** Multi-line boxes select the whitespace-separated word around the clicked index (ui/widgets statement 65). */
    override fun selectWord(index: Int) {
        if (!multiline) return super.selectWord(index)
        val text = value
        var start = index
        while (start > 0 && !Character.isWhitespace(text[start - 1])) start--
        var end = start
        while (end < text.length && !Character.isWhitespace(text[end])) end++
        moveCursor(start, false)
        moveCursor(end, true)
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE || !editMode) return super.onKey(key, type)
        val ctrl = guiRenderer.isKeyDown(ModifierKeys.shortcut())
        val shift = guiRenderer.isKeyDown(ModifierKeys.SHIFT)
        val prev = _pointer
        when (key) {
            KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER -> if (multiline) {
                insert("\n")
                forceApply()
                return true
            }

            KeyCodes.KEY_UP -> if (multiline) {
                if (!ctrl) moveVertical(-1, shift)
                return true
            }

            KeyCodes.KEY_DOWN -> if (multiline) {
                if (!ctrl) moveVertical(1, shift)
                return true
            }

            KeyCodes.KEY_LEFT -> {
                moveCursor(if (ctrl) word(false) else step(false), shift)
                return true
            }

            KeyCodes.KEY_RIGHT -> {
                moveCursor(if (ctrl) word(true) else step(true), shift)
                return true
            }

            KeyCodes.KEY_HOME -> {
                val target = if (!multiline || ctrl) 0 else visualRanges(value)[lineOf(visualRanges(value), _pointer)].first
                moveCursor(target, shift)
                return true
            }

            KeyCodes.KEY_END -> {
                val target = if (!multiline || ctrl) value.length else visualRanges(value)[lineOf(visualRanges(value), _pointer)].last
                moveCursor(target, shift)
                return true
            }

            KeyCodes.KEY_BACKSPACE -> {
                if (!editable) return true
                if (textElement.marked) {
                    insert("")
                } else if (_pointer > 0) {
                    val start = if (ctrl) word(false) else step(false)
                    replace(value.substring(0, start) + value.substring(_pointer), start)
                }
                return true
            }

            KeyCodes.KEY_DELETE -> {
                if (!editable) return true
                if (textElement.marked) {
                    insert("")
                } else if (_pointer < value.length) {
                    val end = if (ctrl) word(true) else step(true)
                    replace(value.substring(0, _pointer) + value.substring(end), _pointer)
                }
                return true
            }

            else -> Unit
        }
        val handled = super.onKey(key, type)
        if (_pointer != prev) onCursorMove()
        return handled
    }

    private fun updateCursor(position: Vec2f) {
        syncScroll(visualRanges(value).size)
        guiRenderer.requestCursor(this) { CursorRequestTracker.multiLineEditBoxCursor(true, focused, value.isEmpty()) }
        bar.move(position)
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        if (!multiline) return super.onMouseEnter(position, absolute)
        updateCursor(position)
        return true
    }

    override fun onMouseLeave(): Boolean {
        bar.leave()
        return super.onMouseLeave()
    }

    override val isCapturingMouse get() = super.isCapturingMouse || bar.dragging

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (multiline && button == MouseButtons.LEFT) {
            if (action == MouseActions.PRESS) {
                updateCursor(position)
                bar.press(position, button)
            } else {
                bar.release()
                updateCursor(position)
            }
        }
        return super.onMouseAction(position, button, action, count)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        if (multiline) {
            updateCursor(position)
            if (bar.dragging) return true
        }
        return super.onMouseMove(position, absolute)
    }

    override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
        if (multiline) {
            if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) {
                bar.release()
                updateCursor(position)
            } else if (!bar.dragging) {
                updateCursor(position)
            }
        }
        return super.onMouseActionOutside(position, button, action)
    }

    override val canFocus get() = true

    override val appendMode get() = if (multiline) _pointer == value.length else super.appendMode

    override val hasEditMode get() = !multiline

    /** Named boxes narrate the edit box title; the specs give sign lines and the book page no name, so those narrate their text alone. */
    override fun narrate(output: NarrationOutput, focused: Boolean) {
        val name = narration ?: return WidgetNarration.text(output, value)
        WidgetNarration.editBox(output, output.tr(name), value)
    }
}
