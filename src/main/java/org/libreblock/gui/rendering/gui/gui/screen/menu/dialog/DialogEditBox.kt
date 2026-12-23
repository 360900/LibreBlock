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
package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec
import org.libreblock.gui.rendering.gui.widgets.Composition
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.CursorRequestTracker
import org.libreblock.gui.rendering.gui.widgets.EditText
import org.libreblock.gui.rendering.gui.widgets.MultiLineEditModel
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import kotlin.math.floor

/** The single- or multi-line edit box of a `minecraft:text` input (spec ui/dialogs statement 21). */
class DialogEditBox(
    guiRenderer: GUIRenderer,
    private val width: Int,
    private val height: Int,
    private val maxLength: Int,
    initial: String,
    private val multiline: Boolean,
    private val maxLines: Int?,
    private val warning: ChatComponent,
    private val name: ChatComponent,
    private val counter: (Int) -> ChatComponent,
) : Element(guiRenderer), DialogFocus, MouseCapturing, NarratableWidget {
    private val inner = width - 2 * PADDING
    private val scrollbar = if (multiline) ScrollArea(0, 0, width, height, step = 4.0, barX = width) else null
    private val bar = ListScrollBar(guiRenderer, { scrollbar }) { cacheUpToDate = false }
    override val isCapturingMouse get() = bar.dragging || input.isCapturingMouse
    val barWidth get() = if (scrollbar?.canScroll == true) ScrollArea.BAR_WIDTH + 1 else 0
    private val input = Input(if (multiline && exceedsLines(initial)) "" else initial)
    private val counterText = TextElement(guiRenderer, "", background = null, properties = DIALOG_TEXT.copy(forcedColor = argb(DialogLogic.COUNTER_COLOR)))
    private val tooltip = DialogTooltip(guiRenderer)
    private var hovered = false
    private var mouse = Vec2f.EMPTY
    private var hover = Vec2f.EMPTY
    private var origin = Vec2f.EMPTY
    private var tooltipPlace: Pair<Vec2f, Vec2f>? = null

    private val piiWarning = DialogLogic.PiiWarning()
    val pii get() = piiWarning.shown

    override var focused = false
        set(value) {
            field = value
            if (!value) input.hideCursor() else input.showCursor()
            input.onFocusChange(value)
            if (!value) updateTooltip()
            cacheUpToDate = false
        }

    val value: String get() = input.value
    override val canFocus get() = true
    override val capturesTextInput get() = input.capturesTextInput

    override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.editBox(output, name.plain, value, warning.plain.takeIf { pii })

    init {
        _size = Vec2f(width, height)
        input.hideCursor()
        updateCounter()
        if (multiline) followScroll()
    }

    private fun exceedsLines(text: String): Boolean {
        if (!multiline || maxLines == null || maxLines == DialogLogic.UNLIMITED) return false
        return DialogLogic.lineCount(text) { DialogText(guiRenderer, TextComponent(it), inner, DIALOG_TEXT, null).lines } > maxLines
    }

    private fun updateCounter() {
        if (!multiline || maxLength == DialogLogic.UNLIMITED) return
        counterText.text = counter(input.value.length)
    }

    private fun wrappedLines() = if (!multiline) 1 else DialogLogic.lineCount(input.value) { DialogText(guiRenderer, TextComponent(it), inner, DIALOG_TEXT, null).lines }.coerceAtLeast(1)

    private fun followScroll() {
        val bar = scrollbar ?: return
        bar.contentHeight = DialogLogic.LINE_HEIGHT * wrappedLines() + 2 * PADDING
        input.keepVisible(bar, height.toDouble())
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
        if (multiline) followScroll()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        drawnSprite = sprite
        origin = offset
        ScreenCanvas(guiRenderer, offset, consumer, options).sprite(sprite, 0, 0, width, height)
        if (multiline) {
            val clipped = consumer.scissor(offset.x + 1, offset.y + 1, offset.x + width - 1, offset.y + height - 1)
            input.render(offset + textOffset + Vec2f(0.0f, -scroll), clipped, options)
            bar.draw(HudCanvas(guiRenderer, offset, consumer, options))
        } else {
            input.render(offset + textOffset, consumer, options)
        }
        if (multiline && maxLength != DialogLogic.UNLIMITED) {
            counterText.render(offset + Vec2f(width - counterText.size.x, height + 4.0f), consumer, options)
        }
    }

    /** Multi-line boxes light up while highlighted, single-line ones also while editing */
    private val sprite get() = if (guiRenderer.widgetInput.isHighlighted(hovered, focused) || !multiline && focused && input.editMode) "widget/text_field_highlighted" else "widget/text_field"

    private var drawnSprite: String? = null

    private val textOffset get() = if (multiline) Vec2f(PADDING, PADDING) else Vec2f(PADDING, (height - 8) / 2)

    private val scroll get() = (scrollbar?.amount ?: 0.0).toFloat()

    /** Shows the e-mail warning while hovered, or in a keyboard mode while focused, at the place the box was last drawn. */
    private fun updateTooltip() {
        val keyboard = guiRenderer.widgetInput.inputType.isKeyboard
        val place = when {
            !pii || !(if (keyboard) focused else hovered) -> null
            keyboard -> Pair(Vec2f.EMPTY, origin)
            else -> Pair(hover, mouse)
        }
        if (place == tooltipPlace) return
        tooltipPlace = place
        if (place == null) tooltip.hide() else tooltip.show(warning, this, place.first, place.second)
    }

    /** The input type, edit mode and scrolled place change without an event reaching this box, so a stale sprite or tooltip is updated here. */
    override fun tick() {
        if (focused) input.tick()
        updateTooltip()
        if (drawnSprite != null && drawnSprite != sprite) cacheUpToDate = false
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT) return false
        if (action == MouseActions.PRESS) bar.press(position, button) else bar.release()
        return input.onMouseAction(position - textOffset + Vec2f(0.0f, scroll), button, action, count)
    }

    override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions) = action == MouseActions.RELEASE && onMouseAction(position, button, action, 1)

    override fun onMouseMove(position: Vec2f, absolute: Vec2f) = bar.move(position)

    override fun onMouseMoveOutside(position: Vec2f) = bar.move(position) || input.onMouseMoveOutside(position - textOffset + Vec2f(0.0f, scroll))

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val bar = scrollbar ?: return false
        if (!bar.canScroll) return false
        bar.amount -= scrollOffset.y * bar.step
        cacheUpToDate = false
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (multiline && type != KeyChangeTypes.RELEASE && (key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_KP_ENTER)) {
            input.insert("\n")
            return true
        }
        return input.onKey(key, type)
    }

    override fun onCharPress(char: Int) = input.onCharPress(char)

    override fun onComposition(composition: Composition?) = input.onComposition(composition)

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        mouse = absolute
        cacheUpToDate = false
        guiRenderer.requestCursor(this) { if (multiline) CursorRequestTracker.multiLineEditBoxCursor(hovered, focused, input.value.isEmpty()) else CursorShapes.IBEAM }
        bar.move(position)
        hover = position
        updateTooltip()
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        cacheUpToDate = false
        updateTooltip()
        bar.leave()
        guiRenderer.releaseCursor(this)
        return true
    }

    override fun onHide() {
        tooltipPlace = null
        tooltip.hide()
    }

    override fun onClose() = onHide()

    private inner class Input(value: String) : TextInputElement(guiRenderer, value, maxLength = maxLength, background = null, properties = DIALOG_TEXT, scrolls = !multiline) {
        private var accepted = value
        private var reverting = false

        init {
            ignoreDisplaySize = true
            prefMaxSize = Vec2f(inner.toFloat(), if (multiline) 1.0E9f else DialogLogic.LINE_HEIGHT.toFloat())
            if (multiline) {
                // the text keeps all its lines and the box's wrap width, also past the window
                textElement.prefMaxSize = Vec2f(inner.toFloat(), 1.0E9f)
                textElement.properties = textElement.properties.copy(wordWrap = true)
            }
            parent = this@DialogEditBox
        }

        override val hasEditMode get() = !multiline

        override val appendMode get() = if (multiline) _pointer == value.length else super.appendMode

        /** Multi-line carets keep their own colour, also over warning-red text; single-line ones follow the text. */
        override val caretColor get() = if (multiline) argb(MultiLineEditModel.CURSOR_COLOR) else textElement.properties.let { it.forcedColor ?: it.fallbackColor }

        /** The text is drawn shifted up by the scroll amount; the popup is anchored at the unscrolled cursor, without that shift. */
        override fun registerPreedit(offset: Vec2f) = super.registerPreedit(offset + Vec2f(0.0f, scroll))

        private fun ranges(): List<IntRange> {
            val text = value
            if (text.isEmpty()) return listOf(0..0)
            val lines = textElement.info.lines
            if (lines.isEmpty()) return listOf(0..text.length)
            val result = ArrayList<IntRange>(lines.size + 1)
            var pos = 0
            for (line in lines) {
                val len = line.text.message.length
                val start = pos
                val end = minOf(pos + len, text.length)
                result += start..end
                pos = end
                if (pos < text.length && (text[pos] == '\n' || text[pos] == ' ')) pos++
            }
            if (text.endsWith('\n')) result += text.length..text.length
            return result
        }

        private fun lineOf(lines: List<IntRange>, pointer: Int) = lines.indices.firstOrNull { pointer in lines[it] } ?: (lines.size - 1).coerceAtLeast(0)

        private fun selectionBounds() = if (!textElement.marked) Pair(_pointer, _pointer) else Pair(minOf(textElement.markStartPosition, textElement.markEndPosition), maxOf(textElement.markStartPosition, textElement.markEndPosition))

        override fun forceSilentApply() {
            super.forceSilentApply()
            if (multiline) {
                val text = value
                val pointer = _pointer.coerceIn(0, text.length)
                val lines = ranges()
                val line = lineOf(lines, pointer)
                val range = lines[line]
                cursorOffset = Vec2f(textWidth(text.substring(range.first, pointer.coerceIn(range.first, range.last))), line * textElement.properties.lineHeight)
            }
        }

        override fun insert(string: String) {
            if (!multiline) return super.insert(string)
            val (start, end) = selectionBounds()
            val insert = EditText.cut(EditText.filter(string, keepLineBreaks = true), maxOf(maxLength - value.length, 0))
            val next = value.substring(0, start) + insert + value.substring(end)
            if (exceedsLines(next)) return
            textElement.unmark()
            _set(next)
            _pointer = start + insert.length
            follow()
            forceApply()
        }

        override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
            if (!multiline || type == KeyChangeTypes.RELEASE) return super.onKey(key, type)
            val control = guiRenderer.isKeyDown(ModifierKeys.shortcut())
            val lines = ranges()
            val line = lines[lineOf(lines, _pointer)]
            moveTo(when (guiRenderer.context.window.layoutKey(key)) {
                KeyCodes.KEY_UP -> if (control) return true else lineTarget(-1)
                KeyCodes.KEY_DOWN -> if (control) return true else lineTarget(1)
                KeyCodes.KEY_HOME -> if (control) 0 else line.first
                KeyCodes.KEY_END -> if (control) value.length else line.last
                KeyCodes.KEY_PAGE_UP -> 0
                KeyCodes.KEY_PAGE_DOWN -> value.length
                else -> return super.onKey(key, type)
            }, guiRenderer.isKeyDown(ModifierKeys.SHIFT))
            forceApply()
            return true
        }

        /** Multi-line boxes move by UTF-16 unit and by whitespace-separated word. */
        override fun word(right: Boolean, word: Boolean): Int {
            if (!multiline) return super.word(right, word)
            if (!word) return if (right) _pointer + 1 else _pointer - 1
            val from = minOf(_pointer, value.length - 1)
            return if (right) EditScreenSpec.wordBoundaryRight(value, from) else EditScreenSpec.wordBoundaryLeft(value, from)
        }

        override fun selectWord(index: Int) {
            if (!multiline) return super.selectWord(index)
            val start = value.substring(0, index).indexOfLast(Character::isWhitespace) + 1
            val end = (start until value.length).firstOrNull { Character.isWhitespace(value[it]) } ?: value.length
            moveTo(start, false)
            moveTo(end, true)
        }

        private fun lineTarget(delta: Int) = indexAt(cursorOffset + Vec2f(MultiLineEditModel.LINE_BIAS.toFloat(), delta * textElement.properties.lineHeight))

        fun keepVisible(bar: ScrollArea, viewHeight: Double) {
            if (!multiline) return
            val lines = ranges()
            val line = lineOf(lines, _pointer)
            val top = (bar.amount / DialogLogic.LINE_HEIGHT).toInt().coerceIn(0, lines.size - 1)
            val bottom = (((bar.amount + viewHeight) / DialogLogic.LINE_HEIGHT).toInt() - 1).coerceIn(0, lines.size - 1)
            if (_pointer <= lines[top].first) {
                bar.amount = (DialogLogic.LINE_HEIGHT * line).toDouble()
            } else if (_pointer > minOf(lines[bottom].last, value.length)) {
                bar.amount = (DialogLogic.LINE_HEIGHT * line - viewHeight + DialogLogic.LINE_HEIGHT + 2 * PADDING).toDouble()
            }
            bar.amount = bar.amount.coerceIn(0.0, bar.maxScroll.toDouble()) // the text may have got shorter
        }

        override fun indexAt(position: Vec2f): Int {
            if (!multiline) return super.indexAt(position)
            val lines = ranges()
            val lineIndex = (floor(position.y / textElement.properties.lineHeight).toInt()).coerceIn(0, lines.size - 1)
            val line = lines[lineIndex]
            val text = value
            val end = minOf(line.last, text.length)
            return line.first + prefixLength(text.substring(line.first, end), floor(position.x))
        }

        override fun onChange() {
            if (reverting) return
            val text = _value.toString()
            if (exceedsLines(text)) {
                reverting = true
                _set(accepted)
                reverting = false
                return
            }
            accepted = text
            if (!pii && piiWarning.update(text)) {
                textElement.properties = textElement.properties.copy(forcedColor = argb(DialogLogic.PII_COLOR))
                updateTooltip()
            }
            updateCounter()
            super.onChange()
        }
    }

    private companion object {
        const val PADDING = 4
    }
}
