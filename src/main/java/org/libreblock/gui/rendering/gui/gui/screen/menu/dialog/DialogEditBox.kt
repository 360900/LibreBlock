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

import org.libreblock.gui.rendering.gui.widgets.Composition
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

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
    private val counter: (Int) -> ChatComponent,
) : Element(guiRenderer), DialogFocus {
    private val inner = width - 2 * PADDING
    private val input = Input(if (multiline && exceedsLines(initial)) "" else initial)
    private val counterText = TextElement(guiRenderer, "", background = null, properties = DIALOG_TEXT.copy(forcedColor = argb(DialogLogic.COUNTER_COLOR)))
    private val border = ColorElement(guiRenderer, Vec2f(width, height), BORDER)
    private val focusedBorder = ColorElement(guiRenderer, Vec2f(width, height), FOCUSED_BORDER)
    private val background = ColorElement(guiRenderer, Vec2f(width - 2, height - 2), BACKGROUND)
    private val tooltip = DialogTooltip(guiRenderer)
    private var hovered = false
    private var mouse = Vec2f.EMPTY
    private var hover = Vec2f.EMPTY

    private val piiWarning = DialogLogic.PiiWarning()
    val pii get() = piiWarning.shown

    override var focused = false
        set(value) {
            field = value
            if (!value) input.hideCursor() else input.showCursor()
            cacheUpToDate = false
        }

    val value: String get() = input.value
    override val canFocus get() = true

    init {
        _size = Vec2f(width, height)
        input.hideCursor()
        updateCounter()
    }

    private fun exceedsLines(text: String): Boolean {
        if (!multiline || maxLines == null || maxLines == DialogLogic.UNLIMITED) return false
        return DialogLogic.lineCount(text) { DialogText(guiRenderer, TextComponent(it), inner, DIALOG_TEXT, null).lines } > maxLines
    }

    private fun updateCounter() {
        if (!multiline || maxLength == DialogLogic.UNLIMITED) return
        counterText.text = counter(input.value.length)
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        (if (focused || hovered) focusedBorder else border).render(offset, consumer, options)
        background.render(offset + Vec2f(1, 1), consumer, options)
        input.render(offset + textOffset, consumer, options)
        if (multiline && maxLength != DialogLogic.UNLIMITED) {
            counterText.render(offset + Vec2f(width - counterText.size.x, height + 4.0f), consumer, options)
        }
    }

    private val textOffset get() = if (multiline) Vec2f(PADDING, PADDING) else Vec2f(PADDING, (height - 8) / 2)

    override fun tick() {
        if (focused) input.tick()
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int) = input.onMouseAction(position - textOffset, button, action, count)

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (multiline && type != KeyChangeTypes.RELEASE && (key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_KP_ENTER)) {
            input.newLine()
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
        context.window.cursorShape = CursorShapes.IBEAM
        hover = position
        if (pii) tooltip.show(warning, this, position, absolute)
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        cacheUpToDate = false
        tooltip.hide()
        context.window.resetCursor()
        return true
    }

    override fun onClose() {
        tooltip.hide()
    }

    private inner class Input(value: String) : TextInputElement(guiRenderer, value, maxLength = maxLength, background = null, properties = DIALOG_TEXT) {
        private var accepted = value
        private var reverting = false

        init {
            ignoreDisplaySize = true
            prefMaxSize = Vec2f(inner, if (multiline) height - 2 * PADDING else DialogLogic.LINE_HEIGHT)
            parent = this@DialogEditBox
        }

        fun newLine() {
            if (_value.length >= maxLength) return
            val pointer = _pointer
            value = StringBuilder(value).insert(pointer, '\n').toString()
            _pointer = minOf(pointer + 1, _value.length)
            forceApply()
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
                if (hovered) tooltip.show(warning, this@DialogEditBox, hover, mouse)
            }
            updateCounter()
            super.onChange()
        }
    }

    private companion object {
        const val PADDING = 4
        val BORDER = RGBAColor(160, 160, 160, 255)
        val FOCUSED_BORDER = RGBAColor(255, 255, 255, 255)
        val BACKGROUND = RGBAColor(0, 0, 0, 255)
    }
}
