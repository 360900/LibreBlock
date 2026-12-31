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

package org.libreblock.gui.rendering.gui.elements.input.textbox

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.primitive.SelectionHighlight
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.CursorRequestTracker
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.EditBoxModel
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

open class TextBoxElement(
    guiRenderer: GUIRenderer,
    value: String = "",
    placeholder: String = "",
    maxLength: Int = EditBoxModel.DEFAULT_MAX_LENGTH,
    var onChangeCallback: () -> Unit = {},
    parent: Element? = null,
    /** A styled hint drawn in place of [placeholder], as the gray italic one of search boxes (ui/widgets statement 57 step 8) */
    hint: ChatComponent? = null,
) : Element(guiRenderer), MouseCapturing, NarratableWidget {
    private val atlas get() = guiRenderer.atlas.getOrNull(ATLAS)
    private val model = EditBoxModel(0, 0, 0, HEIGHT.toInt(), GlyphWidths.of(guiRenderer.context), System::currentTimeMillis)
    private var hovered = false
    private var dragging = false
    override val isCapturingMouse get() = dragging
    private var blink = false

    var value: String
        get() = model.value
        set(value) {
            if (model.value == value) return
            model.setValue(value)
            cacheUpToDate = false
        }

    fun moveCursorToStart() {
        model.moveCursor(0, false)
        cacheUpToDate = false
    }

    var editable by model::editable
    var active by model::active
    var editMode by model::editMode

    /** The dark grey hint shown while the box is empty (ui/widgets statement 57). */
    var placeholder = placeholder
        set(value) {
            if (field == value) return
            field = value
            cacheUpToDate = false
        }

    /** The styled hint shown while the box is empty, replaced when its text follows a new language. */
    var hint: ChatComponent? = hint
        set(value) {
            if (field == value) return
            field = value
            cacheUpToDate = false
        }
    var textColor by model::editableColor

    /** The composition this box holds (spec other/gaps-8 statement 9). */
    val composition get() = model.preedit.composition

    /** The box name of its narrated title (ui/narration 20). */
    var narrationName: () -> String = { this.hint?.plain ?: this.placeholder }

    /** Replaces the narrated title, for boxes that append to it (ui/narration 55 (c)). */
    var narrationTitle: ((NarrationOutput) -> String)? = null

    /** The narration of the box's tooltip, its hint. */
    var tooltipNarration: (() -> String?)? = null

    override fun narrate(output: NarrationOutput, focused: Boolean) {
        val tooltip = tooltipNarration?.invoke()
        narrationTitle?.let { output.add(NarrationElements.TITLE, it(output)); WidgetNarration.tooltip(output, tooltip); return }
        WidgetNarration.editBox(output, narrationName(), value, tooltip)
    }

    override val canFocus get() = model.active
    override val capturesTextInput get() = model.capturesText

    init {
        this.parent = parent
        model.maxLength = maxLength
        model.setValue(value)
        model.listener = { cacheUpToDate = false; onChangeCallback() }
        model.compositions = guiRenderer.preedit
    }

    override var size: Vec2f
        get() = super.size
        set(value) {
            super.size = value
            model.resize(value.x.toInt(), value.y.toInt())
            cacheUpToDate = false
        }

    init {
        keepsSize = true
        size = Vec2f(0.0f, HEIGHT)
    }

    private fun text(text: String, color: Int, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (text.isEmpty()) return
        TextElement(guiRenderer, TextComponent(text).color(RGBColor(color and 0xFFFFFF)), background = null, parent = null, properties = PROPERTIES).render(offset, consumer, options)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val highlighted = guiRenderer.widgetInput.isHighlighted(hovered, model.focused)
        val sprite = atlas?.get(if (model.sprite(highlighted) == EditBoxModel.TEXT_FIELD) "normal" else "highlighted")
        if (sprite != null) {
            AtlasImageElement(guiRenderer, sprite, size).render(offset, consumer, options)
        } else {
            ColorElement(guiRenderer, size, if (highlighted || model.editing) RGBAColor(255, 255, 255, 255) else RGBAColor(160, 160, 160, 255)).render(offset, consumer, options)
            ColorElement(guiRenderer, size - 2, RGBAColor(0, 0, 0, 255)).render(offset + 1, consumer, options)
        }
        val layout = model.layout()
        val top = model.textTop
        for ((x, piece) in layout.pieces) text(piece, model.textColor, offset + Vec2f(x, top), consumer, options)
        if (layout.hint) hint?.let { TextElement(guiRenderer, it, background = null, parent = null, properties = PROPERTIES.copy(fallbackColor = RGBColor(hintColor(it)).rgba())).render(offset + Vec2f(layout.d, top), consumer, options) } ?: text(placeholder, EditBoxModel.HINT_COLOR, offset + Vec2f(layout.d, top), consumer, options)
        layout.selection?.let { SelectionHighlight.render(guiRenderer.context.textures.whiteTexture, offset + Vec2f(it.x, it.y), Vec2f(it.width, it.height), consumer, options, model.invert) }
        if (layout.cursorShown) {
            if (layout.insertMode) {
                ColorElement(guiRenderer, Vec2f(1, 11), RGBColor(model.textColor and 0xFFFFFF).rgba()).render(offset + Vec2f(layout.cursorX, top - 1), consumer, options)
            } else {
                text("_", model.textColor, offset + Vec2f(layout.cursorX, top), consumer, options)
            }
        }
        val cursorX = offset.x + layout.cursorX
        val cursorY = offset.y + top
        if (model.preedit.composition != null) guiRenderer.preedit.register(model.preedit, cursorX, cursorY)
        else if (model.active && model.focused && model.editable) guiRenderer.preedit.report(model.preedit, cursorX, cursorY)
    }

    private fun hintColor(hint: ChatComponent) = if (hint is TextComponent && hint.color == null && hint.formatting.isEmpty()) EditBoxModel.HINT_COLOR else model.textColor and 0xFFFFFF

    /** Statement 9 of spec other/gaps-8: a routed composition replaces the box's own. */
    override fun onComposition(composition: Composition?) {
        model.preedit.receive(composition)
        cacheUpToDate = false
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun tick() {
        val blink = model.focused && model.blink()
        if (blink != this.blink) {
            this.blink = blink
            cacheUpToDate = false
        }
    }

    override fun onFocusChange(focused: Boolean) {
        model.setFocused(focused, guiRenderer.widgetInput.inputType)
        cacheUpToDate = false
    }

    override fun startEditing() {
        model.editMode = true
        onFocusChange(true)
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        guiRenderer.requestCursor(this) { CursorRequestTracker.editBoxCursor(hovered, model.editable) }
        cacheUpToDate = false
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        guiRenderer.releaseCursor(this)
        cacheUpToDate = false
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT || !model.active) return false
        when (action) {
            MouseActions.PRESS -> {
                model.setFocused(true)
                model.onClick(position.x.toDouble(), guiRenderer.isKeyDown(ModifierKeys.SHIFT), count >= 2)
                dragging = true
            }
            MouseActions.RELEASE -> dragging = false
        }
        cacheUpToDate = false
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        if (dragging && guiRenderer.isKeyDown(KeyCodes.MOUSE_BUTTON_LEFT)) {
            if (guiRenderer.pointerDrags) model.onDrag(position.x.toDouble())
            cacheUpToDate = false
        } else {
            dragging = false
        }
        return true
    }

    override fun onMouseMoveOutside(position: Vec2f) = onMouseMove(position, position)

    override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) dragging = false
        return true
    }

    private fun modifiers(): Int {
        var mods = 0
        if (guiRenderer.isKeyDown(ModifierKeys.SHIFT)) mods = mods or WidgetKeys.MOD_SHIFT
        if (guiRenderer.isKeyDown(ModifierKeys.CONTROL)) mods = mods or WidgetKeys.MOD_CTRL
        if (guiRenderer.isKeyDown(ModifierKeys.ALT)) mods = mods or WidgetKeys.MOD_ALT
        if (guiRenderer.isKeyDown(ModifierKeys.SUPER)) mods = mods or WidgetKeys.MOD_CMD
        return mods
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE) return false
        if (!model.focused) model.setFocused(true)
        val handled = model.onKey(WidgetKeys.fromKeyCode(key, modifiers(), type == KeyChangeTypes.REPEAT, PlatformInfo.OS == OSTypes.MAC, guiRenderer.context.window.layoutKey(key)))
        if (handled) cacheUpToDate = false
        return handled
    }

    override fun onCharPress(char: Int): Boolean {
        val handled = model.onChar(char)
        if (handled) cacheUpToDate = false
        return handled
    }

    companion object {
        val ATLAS = minecraft("elements/text_field")
        const val HEIGHT = 20.0f
        private val PROPERTIES = TextRenderProperties(charSpacing = CharSpacing(top = 0.0f, bottom = 1.0f))
    }
}
