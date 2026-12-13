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

package org.libreblock.gui.rendering.gui.gui.elements.input

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.elements.text.mark.MarkTextElement
import org.libreblock.gui.rendering.gui.elements.text.mark.TextCursorStyles
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.EditText
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.CompositionHolder
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.util.system.SystemUtil
import kotlin.math.floor

open class TextInputElement(
    guiRenderer: GUIRenderer,
    value: String = "",
    val maxLength: Int = Int.MAX_VALUE,
    val cursorStyles: TextCursorStyles = TextCursorStyles.CLICKED,
    var editable: Boolean = true,
    var onChangeCallback: () -> Unit = {},
    val background: RGBAColor? = RenderConstants.TEXT_BACKGROUND_COLOR,
    properties: TextRenderProperties = TextRenderProperties.DEFAULT,
    val cutAtSize: Boolean = false,
    parent: Element? = null,
) : Element(guiRenderer), MouseCapturing {
    protected val cursor = ColorElement(guiRenderer, size = Vec2f(minOf(1.0f, properties.scale), properties.lineHeight))
    protected val textElement = MarkTextElement(guiRenderer, "", background = null, parent = this, properties = properties.copy(wordWrap = false))
    protected val backgroundElement = ColorElement(guiRenderer, Vec2f.EMPTY, RenderConstants.TEXT_BACKGROUND_COLOR)
    protected var cursorOffset: Vec2f = Vec2f.EMPTY
    val _value = StringBuffer(256)
    override val capturesTextInput: Boolean get() = editable
    var value: String
        get() = _value.toString()
        set(value) {
            _pointer = value.length
            if (_value.equals(value)) {
                return
            }
            _set(value)
            forceApply()
        }
    private var textUpToDate = false

    /** The value is an unedited restored draft, drawn gray italic (ui/chat statement 24). */
    var draft = false
        set(value) {
            if (field == value) return
            field = value
            textUpToDate = false
            forceApply()
        }
    var _pointer = 0
    private var cursorTick = 0
    private var dragging = false
    override val isCapturingMouse get() = dragging
    val preedit = CompositionHolder(System::currentTimeMillis)

    init {
        this.parent = parent
        this._value.append(if (value.length > maxLength) value.substring(0, maxLength) else value)
        _pointer = this._value.length
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (background != null) {
            backgroundElement.render(offset, consumer, options)
        }
        textElement.render(offset, consumer, options)

        if (cursorTick < 20) {
            cursor.render(offset + cursorOffset, consumer, options)
        }
        if (preedit.composition != null) guiRenderer.preedit.register(preedit, offset.x + cursorOffset.x, offset.y + cursorOffset.y)
    }

    /** Statement 9 of spec other/gaps-8: a routed composition replaces the box's own. */
    override fun onComposition(composition: Composition?) {
        preedit.receive(composition)
        cacheUpToDate = false
    }

    /** Statement 12.3: gains text input on focus, loses it on unfocus, only while a screen is open. */
    fun textInput(gains: Boolean) {
        val source = guiRenderer.preedit
        if (source.screenOpen) onComposition(if (gains) source.stored else null)
    }

    override fun onFocusChange(focused: Boolean) = textInput(focused)

    fun hideCursor() {
        cursorTick = 20
        cacheUpToDate = false
    }

    fun showCursor() {
        cursorTick = 19
        cacheUpToDate = false
    }

    fun unmark() {
        textElement.unmark()
    }

    protected fun _set(value: String) {
        val previous = _value.toString()
        val next = _value.replace(0, _value.length, value)
        _pointer = value.length
        if (previous != next.toString()) {
            onChange()
        }
        textUpToDate = false
    }

    private fun cutOffText() {
        if (!cutAtSize) {
            return
        }

        val newValue = StringBuilder()
        for (line in textElement.info.lines) {
            newValue.append(line.text.message)
        }
        if (newValue.length != this._value.length) {
            _set(newValue.toString())
        }
        if (_pointer > newValue.length) {
            _pointer = newValue.length
        }
    }

    protected open fun formatText(value: String): org.libreblock.data.text.ChatComponent = if (draft) TextComponent(value).color(ChatColors.GRAY).italic() else TextComponent(value)

    override fun forceSilentApply() {
        if (!textUpToDate) {
            textElement._chatComponent = formatText(_value.toString())
            textElement.unmark()
            textElement.forceSilentApply()
            textUpToDate = true
            cutOffText()
        }
        _size = textElement.size
        backgroundElement.size = prefMaxSize

        cursorOffset = if (_pointer == 0) {
            Vec2f.EMPTY
        } else {
            val preCursorText = if (_pointer == value.length) {
                textElement
            } else {
                TextElement(guiRenderer, value.substring(0, _pointer), properties = textElement.properties, parent = this)
            }
            Vec2f(preCursorText.info.lines.lastOrNull()?.width ?: 0.0f, maxOf(preCursorText.info.lines.size - 1.0f, 0.0f) * preCursorText.properties.lineHeight)
        }
        cacheUpToDate = false
    }

    override fun tick() {
        if (cursorTick-- <= 0) {
            cursorTick = 40
            cacheUpToDate = false
        } else if (cursorTick == 20 - 1) {
            cacheUpToDate = false
        }
    }

    open fun insert(string: String) {
        if (!editable) {
            return
        }
        val room = maxLength - _value.length + if (textElement.marked) textElement.markEndPosition - textElement.markStartPosition else 0
        if (room <= 0) return
        val insert = EditText.cut(EditText.filter(string), room)
        if (textElement.marked) {
            _value.delete(textElement.markStartPosition, textElement.markEndPosition)
            if (_pointer > textElement.markStartPosition) {
                _pointer = textElement.markStartPosition
            }
        }
        _value.insert(_pointer, insert)
        _pointer += insert.length
        textUpToDate = false
        onChange()
    }

    override fun onCharPress(char: Int): Boolean {
        if (!editable || !EditText.allowed(char)) {
            return true
        }
        cursorTick = CURSOR_TICK_ON_ACTION
        insert(String(Character.toChars(char)))
        forceApply()
        return true
    }

    /** Moves the cursor, extending the selection from its anchor or collapsing it at the new cursor (ui/widgets statement 50). */
    protected open fun moveTo(target: Int, extend: Boolean) {
        val anchor = if (!textElement.marked) _pointer else if (textElement.markStartPosition == _pointer) textElement.markEndPosition else textElement.markStartPosition
        _pointer = target.coerceIn(0, _value.length)
        if (extend && anchor != _pointer) textElement.mark(anchor, _pointer) else textElement.unmark()
    }

    private fun delete(target: Int) {
        val start = minOf(target, _pointer).coerceAtLeast(0)
        val end = maxOf(target, _pointer).coerceAtMost(_value.length)
        if (start == end) return
        _value.delete(start, end)
        _pointer = start
        textUpToDate = false
        onChange()
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE) {
            return false
        }
        val controlDown = guiRenderer.isKeyDown(ModifierKeys.CONTROL)
        val shiftDown = guiRenderer.isKeyDown(ModifierKeys.SHIFT)
        cursorTick = CURSOR_TICK_ON_ACTION
        when (key) {
            KeyCodes.KEY_V -> {
                if (controlDown) {
                    SystemUtil.api?.getClipboard()?.let { insert(it) }
                }
            }
            KeyCodes.KEY_X -> {
                if (controlDown) {
                    textElement.copy()
                    insert("")
                }
            }
            KeyCodes.KEY_BACKSPACE, KeyCodes.KEY_DELETE -> {
                if (_value.isEmpty() || !editable) return true
                val right = key == KeyCodes.KEY_DELETE
                if (textElement.marked) insert("") else delete(word(right, controlDown))
            }
            KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> moveTo(word(key == KeyCodes.KEY_RIGHT, controlDown), shiftDown)
            KeyCodes.KEY_HOME -> moveTo(0, shiftDown)
            KeyCodes.KEY_END -> moveTo(_value.length, shiftDown)
            KeyCodes.KEY_A -> {
                if (!controlDown || shiftDown || guiRenderer.isKeyDown(ModifierKeys.ALT)) return true
                textElement.mark(0, _value.length)
                _pointer = _value.length
            }
            else -> if (!textElement.onKey(key, type)) return false
        }
        forceApply()

        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        context.window.cursorShape = CursorShapes.IBEAM
        return true
    }

    override fun onMouseLeave(): Boolean {
        context.window.resetCursor()
        return true
    }

    /** The index a press at [position] lands on: the longest prefix not wider than its column, so a press inside a glyph lands before it (ui/widgets statement 56). */
    protected open fun indexAt(position: Vec2f): Int = prefixLength(value, floor(position.x))

    protected fun prefixLength(text: String, column: Float): Int {
        var low = 0
        var high = text.codePointCount(0, text.length)
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (textWidth(text.substring(0, text.offsetByCodePoints(0, middle))) <= column) low = middle else high = middle - 1
        }
        return text.offsetByCodePoints(0, low)
    }

    private fun textWidth(text: String) = if (text.isEmpty()) 0.0f else TextElement(guiRenderer, TextComponent(text), background = null, properties = textElement.properties.copy(wordWrap = false)).info.lines.firstOrNull()?.width ?: 0.0f

    /** A double click selects from the previous to the next word boundary around [index], the cursor at the end (ui/widgets statement 56). */
    protected open fun selectWord(index: Int) {
        val text = value
        moveTo(EditText.previousWord(text, index), false)
        moveTo(EditText.nextWord(text, index), true)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT) return true
        if (action != MouseActions.PRESS) {
            dragging = false
            return true
        }
        val index = indexAt(position)
        if (count >= 2) selectWord(index) else moveTo(index, guiRenderer.isKeyDown(ModifierKeys.SHIFT))
        dragging = true
        cursorTick = CURSOR_TICK_ON_ACTION
        forceApply()
        return true
    }

    /** Each drag event extends the selection to the dragged index (ui/widgets statements 12, 56 and 65). */
    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        if (!dragging) return false
        if (!guiRenderer.isKeyDown(KeyCodes.MOUSE_BUTTON_LEFT)) {
            dragging = false
            return false
        }
        moveTo(indexAt(position), true)
        forceApply()
        return true
    }

    override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
        if (button != MouseButtons.LEFT || action != MouseActions.RELEASE) return false
        dragging = false
        return true
    }

    override fun onMouseMoveOutside(position: Vec2f) = onMouseMove(position, position)

    override fun onChildChange(child: Element) {
        forceSilentApply()
    }

    /** The index one code point or, with [word], one word (ui/widgets statement 51) to the left or [right] of the cursor. */
    private fun word(right: Boolean, word: Boolean): Int {
        val text = _value.toString()
        return when {
            word && right -> EditText.nextWord(text, _pointer)
            word -> EditText.previousWord(text, _pointer)
            else -> EditText.offsetByCodePoints(text, _pointer, if (right) 1 else -1)
        }
    }

    override fun onOpen() {
        cursorTick = 19 // make cursor visible
    }

    open fun onChange() {
        onChangeCallback()
    }

    companion object {
        private const val CURSOR_TICK_ON_ACTION = 10
    }
}
