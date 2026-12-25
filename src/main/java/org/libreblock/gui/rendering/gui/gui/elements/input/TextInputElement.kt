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
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.primitive.SelectionHighlight
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.elements.text.mark.MarkTextElement
import org.libreblock.gui.rendering.gui.elements.text.mark.TextCursorStyles
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatWrapper
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.CursorRequestTracker
import org.libreblock.gui.rendering.gui.widgets.EditBoxModel
import org.libreblock.gui.rendering.gui.widgets.EditText
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.CompositionHolder
import org.libreblock.gui.rendering.gui.widgets.FieldView
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.util.system.SystemUtil
import kotlin.math.floor

open class TextInputElement(
    guiRenderer: GUIRenderer,
    value: String = "",
    val maxLength: Int = EditBoxModel.DEFAULT_MAX_LENGTH,
    val cursorStyles: TextCursorStyles = TextCursorStyles.CLICKED,
    editable: Boolean = true,
    var onChangeCallback: () -> Unit = {},
    val background: RGBAColor? = RenderConstants.TEXT_BACKGROUND_COLOR,
    properties: TextRenderProperties = TextRenderProperties.DEFAULT,
    val cutAtSize: Boolean = false,
    parent: Element? = null,
    /** Shows one line from [viewStart], [prefMaxSize] wide, scrolled to follow the cursor (ui/widgets statements 48 to 50). */
    val scrolls: Boolean = false,
) : Element(guiRenderer), MouseCapturing {
    /** The insert bar, 1 by 11 from a pixel above the text top. */
    protected val cursor = ColorElement(guiRenderer, size = Vec2f(minOf(1.0f, properties.scale), 11.0f * properties.scale))
    protected val textElement = MarkTextElement(guiRenderer, "", background = null, parent = this, properties = properties.copy(wordWrap = false))
    /** The visible slice of a scrolling box; already cut to the box's width, which may be past the window's. */
    private val viewElement = TextElement(guiRenderer, "", background = null, properties = properties.copy(wordWrap = false)).apply { keepsSize = true }
    /** The part of the slice from the cursor on, a piece of its own at [restX]. */
    private val restElement = TextElement(guiRenderer, "", background = null, properties = properties.copy(wordWrap = false)).apply { keepsSize = true }
    private var restX: Float? = null
    private val glyphs = GlyphWidths { guiRenderer.context.font.glyph(textElement.properties.font ?: guiRenderer.context.font.default, it).advance }
    private var view: FieldView? = null
    private var viewWidth = -1
    var viewStart = 0
        private set
    protected val backgroundElement = ColorElement(guiRenderer, Vec2f.EMPTY, RenderConstants.TEXT_BACKGROUND_COLOR)
    protected var cursorOffset: Vec2f = Vec2f.EMPTY
    val _value = StringBuffer(256)
    /** Only a focused, editable box in edit mode takes typed text. */
    override val capturesTextInput: Boolean get() = focused && editable && editMode

    /** Setting the flag while focused hands text input over. */
    var editable = editable
        set(value) {
            field = value
            if (focused) textInput(value && editMode)
        }

    /** A box may refuse to lose focus. */
    var canLoseFocus = true
    var focused = false
        private set

    /** Off while focused by arrow navigation until a click or selection key; switching it while focused and editable gains or loses text input. */
    var editMode = true
        private set(value) {
            val changed = field != value
            field = value
            if (changed && focused && editable) textInput(value)
        }
    var value: String
        get() = _value.toString()
        set(value) {
            val clamped = if (value.length > maxLength) value.substring(0, maxLength) else value
            _pointer = clamped.length
            if (_value.equals(clamped)) {
                return
            }
            _set(clamped)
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

    /** The millisecond clock the cursor blink is timed on. */
    var clock: () -> Long = System::currentTimeMillis
    private var focusTime = clock()
    private var cursorHidden = false
    private var blink = true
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
        val view = view
        if (view == null) textElement.render(offset, consumer, options) else {
            viewElement.render(offset, consumer, options)
            restX?.let { restElement.render(offset + Vec2f(it, 0.0f), consumer, options) }
            renderSuggestion(offset, consumer, options)
            view.selection?.let { SelectionHighlight.render(context.textures.whiteTexture, offset + Vec2f(it.first, -1), Vec2f(it.last - it.first, 11), consumer, options) }
        }

        if (caretShown && view?.cursorOnScreen != false) renderCaret(offset + cursorOffset, consumer, options)
        registerPreedit(offset)
    }

    /** Draws a suggestion after the scrolled text and before its selection. */
    protected open fun renderSuggestion(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit

    /** With the cursor at the end and room left the cursor is a `_` after the text, else a bar */
    protected open val appendMode get() = _pointer == _value.length && _value.length < maxLength

    /** The caret shows while not hidden and blinking on, and only in edit mode for boxes that have one. */
    protected val caretShown get() = !cursorHidden && blink && (!hasEditMode || editMode)

    /** The caret colour; null draws the bar in the [cursor] colour and the `_` in the text colour. */
    protected open val caretColor: RGBAColor? get() = null

    /** Draws the caret with its text top at [at]: the `_` in append mode, else the insert bar a pixel higher. */
    protected fun renderCaret(at: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val color = caretColor
        if (appendMode) {
            val properties = textElement.properties.copy(wordWrap = false)
            return TextElement(guiRenderer, "_", background = null, properties = if (color == null) properties else properties.copy(forcedColor = color)).render(at, consumer, options)
        }
        val bar = if (color == null) cursor else ColorElement(guiRenderer, cursor.size, color)
        bar.render(at - Vec2f(0.0f, textElement.properties.scale), consumer, options)
    }

    /** A box holding a composition anchors this frame's popup at its cursor, [offset] being the unscrolled text origin. */
    protected open fun registerPreedit(offset: Vec2f) {
        val layer = guiRenderer.preedit
        val cursorX = offset.x + cursorOffset.x
        val cursorY = if (hasEditMode) offset.y else offset.y + cursorOffset.y
        if (preedit.composition != null) {
            if (!hasEditMode && value.isEmpty() && !focused) return
            layer.register(preedit, cursorX, cursorY)
        } else if (editable && (focused || capturesTextInput)) {
            layer.report(preedit, cursorX, cursorY)
        }
    }

    /** Statement 9 of spec other/gaps-8: a routed composition replaces the box's own. */
    override fun onComposition(composition: Composition?) {
        preedit.receive(composition)
        cacheUpToDate = false
    }

    /** Statement 12.3: gains text input on focus, loses it on unfocus, only while a screen is open. */
    fun textInput(gains: Boolean) {
        val source = guiRenderer.preedit
        source.textInputChanged(preedit, gains)
        if (source.screenOpen) onComposition(if (gains) source.stored else null)
    }

    /** Switches edit mode on, as a click or a selection key does. */
    fun enterEditMode() {
        editMode = true
    }

    /** Single-line boxes; multi-line boxes have no edit mode and gain text input on focus, lose it on unfocus. */
    protected open val hasEditMode: Boolean get() = true

    /** A focus or unfocus request: arrow navigation focuses a single-line box outside edit mode; a box that cannot lose focus ignores the unfocus. */
    override fun onFocusChange(focused: Boolean) {
        if (!focused && !canLoseFocus) return
        if (!hasEditMode) {
            this.focused = focused
            textInput(focused)
            return
        }
        if (!focused) {
            this.focused = false
            editMode = true
            if (editable) textInput(false)
            return
        }
        if (!this.focused) editMode = guiRenderer.widgetInput.inputType != InputType.KEYBOARD_ARROW
        this.focused = true
        if (editable) textInput(editMode)
    }

    override fun startEditing() {
        editMode = true
        onFocusChange(true)
    }

    fun hideCursor() {
        cursorHidden = true
        cacheUpToDate = false
    }

    fun showCursor() {
        cursorHidden = false
        focusTime = clock()
        tick()
        cacheUpToDate = false
    }

    fun unmark() {
        textElement.unmark()
    }

    protected fun _set(value: String) {
        val previous = _value.toString()
        val next = _value.replace(0, _value.length, value)
        _pointer = value.length
        follow()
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

    protected open fun formatText(value: String): ChatComponent = if (draft) TextComponent(value).color(ChatColors.GRAY).italic() else TextComponent(value)

    override fun forceSilentApply() {
        if (!textUpToDate) {
            textElement._chatComponent = formatText(_value.toString())
            textElement.unmark()
            textElement.forceSilentApply()
            textUpToDate = true
            cutOffText()
        }
        if (scrolls) return applyView()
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
            val width = preCursorText.info.lines.lastOrNull()?.width ?: 0.0f
            Vec2f(if (appendMode && !textElement.properties.wordWrap) width + 1 else width, maxOf(preCursorText.info.lines.size - 1.0f, 0.0f) * preCursorText.properties.lineHeight)
        }
        cacheUpToDate = false
    }

    /** Sizing a scrolling box lays its view out again at once, so prefilled text fits from the first frame. */
    override var prefMaxSize: Vec2f
        get() = super.prefMaxSize
        set(value) {
            super.prefMaxSize = value
            if (scrolls && value.x.toInt() != viewWidth) forceSilentApply()
        }

    /** A new width scrolls the view from the start to the cursor again; the visible part of the styled text is drawn (ui/widgets statements 57 and 59). */
    private fun applyView() {
        val width = prefMaxSize.x.toInt()
        if (width != viewWidth) {
            viewWidth = width
            viewStart = 0
            scrollTo(_pointer)
        }
        val text = value
        val view = EditText.view(text, viewStart, _pointer, anchor, width, maxLength, glyphs)
        this.view = view
        val split = if (view.cursorOnScreen) _pointer.coerceIn(view.start, view.end) else view.end
        show(viewElement, view.start, split)
        val restX = if (split < view.end) screenX(split).toFloat() else null
        this.restX = restX
        _size = viewElement.size
        if (restX != null) {
            show(restElement, split, view.end)
            _size = Vec2f(restX + restElement.size.x, maxOf(viewElement.size.y, restElement.size.y))
        }
        backgroundElement.size = prefMaxSize
        cursorOffset = Vec2f(if (view.cursorOnScreen && !appendMode) screenX(_pointer) else view.cursorX, 0)
        cacheUpToDate = false
    }

    private fun show(element: TextElement, start: Int, end: Int) {
        if (element.properties != textElement.properties) element.properties = textElement.properties
        element._chatComponent = slice(textElement.chatComponent, start, end)
        element.forceSilentApply()
    }

    private fun slice(text: ChatComponent, start: Int, end: Int): ChatComponent {
        val result = BaseComponent()
        var index = 0
        for (piece in ChatWrapper.flatten(text)) {
            val message = piece.message
            val from = maxOf(start - index, 0)
            val to = minOf(end - index, message.length)
            if (from < to) result += piece.copy(message = message.substring(from, to))
            index += message.length
        }
        return result
    }

    /** X of the character at [index] from the text left, following the view. */
    fun screenX(index: Int) = EditText.screenX(value, viewStart, index, glyphs)

    private val anchor get() = if (!textElement.marked) _pointer else if (textElement.markStartPosition == _pointer) textElement.markEndPosition else textElement.markStartPosition

    private fun scrollTo(position: Int) {
        if (scrolls) viewStart = EditText.scroll(value, viewStart, position, prefMaxSize.x.toInt(), glyphs)
    }

    /** Scrolls to the moved cursor, a second time when the anchor moved with it (ui/widgets statement 50). */
    protected fun follow(extend: Boolean = false) {
        scrollTo(_pointer)
        if (!extend) scrollTo(_pointer)
    }

    override fun tick() {
        val blink = EditText.blink(clock() - focusTime)
        if (blink == this.blink) return
        this.blink = blink
        cacheUpToDate = false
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
        follow()
        textUpToDate = false
        onChange()
    }

    override fun onCharPress(char: Int): Boolean {
        if (!editable || !editMode || !EditText.allowed(char)) {
            return true
        }
        insert(String(Character.toChars(char)))
        forceApply()
        return true
    }

    /** Moves the cursor, extending the selection from its anchor or collapsing it at the new cursor (ui/widgets statement 50). */
    protected open fun moveTo(target: Int, extend: Boolean) {
        val anchor = anchor
        _pointer = target.coerceIn(0, _value.length)
        if (extend && anchor != _pointer) textElement.mark(anchor, _pointer) else textElement.unmark()
        follow(extend)
    }

    private fun delete(target: Int) {
        val start = minOf(target, _pointer).coerceAtLeast(0)
        val end = maxOf(target, _pointer).coerceAtMost(_value.length)
        if (start == end) return
        _value.delete(start, end)
        _pointer = start
        follow()
        textUpToDate = false
        onChange()
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE) {
            return false
        }
        if (!editMode) {
            if (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_KP_ENTER && key != KeyCodes.KEY_SPACE) return false
            editMode = true
            return true
        }
        val controlDown = guiRenderer.isKeyDown(ModifierKeys.shortcut())
        val shiftDown = guiRenderer.isKeyDown(ModifierKeys.SHIFT)
        val shortcut = controlDown && !shiftDown && !guiRenderer.isKeyDown(ModifierKeys.ALT)
        when (guiRenderer.context.window.layoutKey(key)) {
            KeyCodes.KEY_V -> {
                if (!shortcut) return false
                SystemUtil.paste {
                    insert(EditText.stripUnpairedSurrogates(it))
                    forceApply()
                }
            }
            KeyCodes.KEY_X -> {
                if (!shortcut) return false
                textElement.copy()
                insert("")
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
                if (!shortcut) return false
                textElement.mark(0, _value.length)
                _pointer = _value.length
                follow()
                scrollTo(0)
            }
            else -> if (!textElement.onKey(key, type)) return false
        }
        forceApply()

        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        guiRenderer.requestCursor(this) { CursorRequestTracker.editBoxCursor(true, editable) }
        return true
    }

    override fun onMouseLeave(): Boolean {
        guiRenderer.releaseCursor(this)
        return true
    }

    /** The index a press at [position] lands on: the longest prefix not wider than its column, so a press inside a glyph lands before it, from the view start in a scrolling field (ui/widgets statement 56). */
    protected open fun indexAt(position: Vec2f): Int {
        if (!scrolls) return prefixLength(value, floor(position.x))
        val start = viewStart.coerceAtMost(_value.length)
        return start + glyphs.prefixLength(value.substring(start), minOf(floor(position.x).toInt(), prefMaxSize.x.toInt()))
    }

    protected fun prefixLength(text: String, column: Float): Int {
        var low = 0
        var high = text.codePointCount(0, text.length)
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (textWidth(text.substring(0, text.offsetByCodePoints(0, middle))) <= column) low = middle else high = middle - 1
        }
        return text.offsetByCodePoints(0, low)
    }

    /** The width of [text] on one line, also past the window. */
    protected fun textWidth(text: String): Float {
        if (text.isEmpty()) return 0.0f
        val element = TextElement(guiRenderer, TextComponent(text), background = null, properties = textElement.properties.copy(wordWrap = false))
        element.keepsSize = true
        element.forceSilentApply()
        return element.info.lines.firstOrNull()?.width ?: 0.0f
    }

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
        editMode = true
        val index = indexAt(position)
        if (count >= 2) selectWord(index) else moveTo(index, guiRenderer.isKeyDown(ModifierKeys.SHIFT))
        dragging = true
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
        if (!guiRenderer.pointerDrags) return true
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
    protected open fun word(right: Boolean, word: Boolean): Int {
        val text = _value.toString()
        return when {
            word && right -> EditText.nextWord(text, _pointer)
            word -> EditText.previousWord(text, _pointer)
            else -> EditText.offsetByCodePoints(text, _pointer, if (right) 1 else -1)
        }
    }

    override fun onOpen() = showCursor()

    open fun onChange() {
        onChangeCallback()
    }
}
