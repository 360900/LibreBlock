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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** Text with 9 px lines, as in the dialog screens. */
val DIALOG_TEXT = TextRenderProperties(charSpacing = CharSpacing(top = 0.0f, bottom = 1.0f))
val DIALOG_CENTERED_TEXT = DIALOG_TEXT.copy(alignment = HorizontalAlignments.CENTER)

fun argb(color: Int) = RGBAColor((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, color ushr 24)

fun ChatComponent.firstClickEvent(): ClickEvent? = when (this) {
    is TextComponent -> clickEvent
    is BaseComponent -> parts.firstNotNullOfOrNull { it.firstClickEvent() }
    else -> null
}

fun GuiVertexConsumer.outline(guiRenderer: GUIRenderer, offset: Vec2f, size: Vec2f, color: RGBAColor, options: GUIVertexOptions?) {
    val texture = guiRenderer.context.textures.whiteTexture
    addQuad(offset, Vec2f(offset.x + size.x, offset.y + 1), texture, color, options)
    addQuad(Vec2f(offset.x, offset.y + size.y - 1), offset + size, texture, color, options)
    addQuad(Vec2f(offset.x, offset.y + 1), Vec2f(offset.x + 1, offset.y + size.y - 1), texture, color, options)
    addQuad(Vec2f(offset.x + size.x - 1, offset.y + 1), Vec2f(offset.x + size.x, offset.y + size.y - 1), texture, color, options)
}

/** A widget showing keyboard focus itself instead of through hover. */
interface DialogFocus {
    var focused: Boolean
}

/** A text element with unlimited height whose click events go to [click]. */
class DialogText(guiRenderer: GUIRenderer, text: ChatComponent, wrap: Int, properties: TextRenderProperties, private val click: ((ClickEvent) -> Unit)?) : TextElement(guiRenderer, text, background = null, properties = properties) {

    init {
        ignoreDisplaySize = true
        prefMaxSize = Vec2f(maxOf(wrap, 1).toFloat(), 1.0E9f)
    }

    val lines: Int get() = if (chatComponent.message.isEmpty()) 0 else info.lines.size

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val click = click ?: return super.onMouseAction(position, button, action, count)
        if (action != MouseActions.PRESS || button != MouseButtons.LEFT) return true
        getTextComponentAt(position)?.first?.clickEvent?.let(click)
        return true
    }
}

/** Focusable centred multi-line text of a plain message (spec ui/dialogs statement 17). */
class DialogMessageElement(guiRenderer: GUIRenderer, text: ChatComponent, val width: Int, private val click: (ClickEvent) -> Unit) : Element(guiRenderer), DialogFocus {
    private val text = DialogText(guiRenderer, text, width - 2 * DialogLogic.MESSAGE_PADDING, DIALOG_CENTERED_TEXT, click)
    private val content = text
    private var hovered = false
    override var focused = false
        set(value) {
            field = value
            cacheUpToDate = false
        }
    override val canFocus get() = true

    init {
        _size = Vec2f(width, DialogLogic.messageHeight(this.text.lines))
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val padding = DialogLogic.MESSAGE_PADDING.toFloat()
        text.render(offset + Vec2f(padding + ((width - 2 * padding - text.size.x) / 2).toInt(), padding), consumer, options)
        if (focused) consumer.outline(guiRenderer, offset, size, ChatColors.WHITE, options)
    }

    private fun inner(position: Vec2f) = position - Vec2f(DialogLogic.MESSAGE_PADDING + ((width - 2 * DialogLogic.MESSAGE_PADDING - text.size.x) / 2).toInt(), DialogLogic.MESSAGE_PADDING)

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int) = text.onMouseAction(inner(position), button, action, count)
    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean = text.onMouseEnter(inner(position), absolute).also { hovered = true }
    override fun onMouseMove(position: Vec2f, absolute: Vec2f) = text.onMouseMove(inner(position), absolute)
    override fun onMouseLeave(): Boolean = text.onMouseLeave().also { hovered = false }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.PRESS || (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_SPACE && key != KeyCodes.KEY_KP_ENTER)) return true
        content.firstClickEvent()?.let(click)
        return true
    }

    override fun onClose() {
        text.onMouseLeave()
    }
}

/** An item body element (spec ui/dialogs statement 18). */
class DialogItemElement(guiRenderer: GUIRenderer, private val stack: ItemStack?, width: Int, height: Int, decorations: Boolean, private val tooltip: Boolean) : Element(guiRenderer) {
    private val item = RawItemElement(guiRenderer, RawItemElement.DEFAULT_SIZE, if (decorations || stack == null) stack else stack.with(count = 1), null)
    private var popper: ItemInfoPopper? = null
    override val canFocus get() = tooltip

    init {
        _size = Vec2f(width, height)
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        item.render(offset, consumer, options)
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        if (tooltip && stack != null) popper = ItemInfoPopper(guiRenderer, absolute, stack).apply { show() }
        return true
    }

    override fun onMouseLeave(): Boolean {
        popper?.hide()
        popper = null
        return true
    }

    override fun onClose() {
        onMouseLeave()
    }
}

/** A tooltip shown while hovering or focusing an element. */
class DialogTooltip(private val guiRenderer: GUIRenderer) {
    private var popper: TextPopper? = null

    /** Shows [text] at the mouse [absolute] with the menu placement against [element], hovered at [position] in its own space. */
    fun show(text: ChatComponent?, element: Element, position: Vec2f, absolute: Vec2f) {
        hide()
        if (text == null) return
        popper = TextPopper(guiRenderer, absolute, text, widget = Popper.widget(element, position, absolute)).apply { show() }
    }

    fun hide() {
        popper?.hide()
        popper = null
    }
}

/** A button with an optional tooltip. */
open class DialogButtonElement(guiRenderer: GUIRenderer, text: Any, width: Int, private val tooltip: ChatComponent? = null, onSubmit: () -> Unit) : ButtonElement(guiRenderer, text, onSubmit = onSubmit) {
    private val popper = DialogTooltip(guiRenderer)

    init {
        size = Vec2f(width, DialogLogic.BUTTON_HEIGHT)
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        popper.show(tooltip, this, position, absolute)
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        popper.hide()
        return super.onMouseLeave()
    }

    override fun onClose() {
        popper.hide()
    }
}

/** The 20 × 20 warning image button of the dialog header. */
class DialogWarningButton(guiRenderer: GUIRenderer, private val tooltip: ChatComponent, private val onSubmit: () -> Unit) : Element(guiRenderer) {
    private var hovered = false
        set(value) {
            field = value
            cacheUpToDate = false
        }
    private val popper = DialogTooltip(guiRenderer)
    override val canFocus get() = true

    init {
        _size = Vec2f(DialogLogic.WARNING_SIZE, DialogLogic.WARNING_SIZE)
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val sprite = DialogSprites[guiRenderer, if (hovered) "dialog/warning_button_highlighted" else "dialog/warning_button"] ?: return
        AtlasImageElement(guiRenderer, sprite, size).render(offset, consumer, options)
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        popper.show(tooltip, this, position, absolute)
        context.window.cursorShape = CursorShapes.HAND
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        popper.hide()
        context.window.resetCursor()
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) onSubmit()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.PRESS && (key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_SPACE || key == KeyCodes.KEY_KP_ENTER)) onSubmit()
        return true
    }

    override fun onClose() {
        popper.hide()
    }
}

/** A 17 × 17 checkbox followed by its label (spec ui/dialogs statement 22). */
class DialogCheckbox(guiRenderer: GUIRenderer, label: ChatComponent, checked: Boolean) : Element(guiRenderer) {
    private val label = DialogText(guiRenderer, label, Int.MAX_VALUE / 2, DIALOG_TEXT, null)
    private var hovered = false
        set(value) {
            field = value
            cacheUpToDate = false
        }
    var checked = checked
        private set(value) {
            field = value
            cacheUpToDate = false
        }
    override val canFocus get() = true

    init {
        _size = Vec2f(BOX + GAP + this.label.size.x, maxOf(BOX, DialogLogic.LINE_HEIGHT * this.label.lines).toFloat())
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val name = (if (checked) "widget/checkbox_selected" else "widget/checkbox") + if (hovered) "_highlighted" else ""
        DialogSprites[guiRenderer, name]?.let { AtlasImageElement(guiRenderer, it, Vec2f(BOX, BOX)).render(offset, consumer, options) }
        label.render(offset + Vec2f(BOX + GAP, (8 - label.size.y / 2).toInt()), consumer, options)
    }

    private fun toggle() {
        checked = !checked
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) toggle()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.PRESS && (key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_SPACE || key == KeyCodes.KEY_KP_ENTER)) toggle()
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        return true
    }

    private companion object {
        const val BOX = 17
        const val GAP = 4
    }
}

/** A button cycling through values: click +1, Shift+click −1, wheel up −1, wheel down +1. */
class DialogCycleButton(guiRenderer: GUIRenderer, width: Int, private val count: Int, initial: Int, private val label: (Int) -> ChatComponent) : ButtonElement(guiRenderer, label(initial), onSubmit = {}) {
    var index = initial
        private set

    init {
        this.size = Vec2f(width, DialogLogic.BUTTON_HEIGHT)
        onSubmit = { move(if (guiRenderer.isKeyDown(ModifierKeys.SHIFT)) -1 else 1) }
    }

    fun move(delta: Int) {
        index = DialogLogic.cycle(index, count, delta)
        textElement.text = label(index)
        forceApply()
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (scrollOffset.y > 0) move(-1) else if (scrollOffset.y < 0) move(1)
        return true
    }
}

/** A slider holding a position in [0, 1] (spec ui/dialogs statement 24). */
class DialogSlider(guiRenderer: GUIRenderer, private val width: Int, position: Double, private val label: (Double) -> ChatComponent) : Element(guiRenderer), MouseCapturing, DialogFocus {
    private val text = TextElement(guiRenderer, label(position), background = null, parent = this, properties = DIALOG_TEXT)
    private var dragging = false
    private var hovered = false
    override var focused = false
        set(value) {
            field = value
            cacheUpToDate = false
        }
    var position = position
        private set(value) {
            field = value
            text.text = label(value)
            text.forceApply()
            cacheUpToDate = false
        }
    override val canFocus get() = true
    override val isCapturingMouse get() = dragging

    init {
        _size = Vec2f(width, DialogLogic.BUTTON_HEIGHT)
    }

    override fun forceSilentApply() {
        text.silentApply()
        cacheUpToDate = false
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val atlas = guiRenderer.atlas.getOrNull(ButtonElement.ATLAS)
        atlas?.get("disabled")?.let { AtlasImageElement(guiRenderer, it, size).render(offset, consumer, options) }
        val handle = (position * (width - 8)).toInt()
        atlas?.get(if (hovered || dragging || focused) "hovered" else "normal")?.let { AtlasImageElement(guiRenderer, it, Vec2f(8, DialogLogic.BUTTON_HEIGHT)).render(offset + Vec2f(handle, 0), consumer, options) }
        val textSize = text.size
        text.render(offset + Vec2f(((size.x - textSize.x) / 2).toInt(), ((size.y - textSize.y) / 2).toInt()), consumer, options)
    }

    private fun set(x: Float) {
        position = DialogLogic.sliderPosition(x.toDouble(), 0.0, width)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT) return true
        if (action == MouseActions.PRESS) {
            dragging = true
            set(position.x)
        } else if (action == MouseActions.RELEASE) {
            dragging = false
        }
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        if (dragging) set(position.x)
        return true
    }

    override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
        if (!dragging) return false
        if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) dragging = false
        return true
    }

    override fun onMouseMoveOutside(position: Vec2f): Boolean {
        if (!dragging) return false
        set(position.x)
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE) return true
        when (key) {
            KeyCodes.KEY_LEFT -> position = (position - DialogLogic.sliderStep(width)).coerceIn(0.0, 1.0)
            KeyCodes.KEY_RIGHT -> position = (position + DialogLogic.sliderStep(width)).coerceIn(0.0, 1.0)
            else -> Unit
        }
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        cacheUpToDate = false
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        cacheUpToDate = false
        return true
    }
}
