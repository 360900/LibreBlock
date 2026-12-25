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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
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
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.CheckboxLayout
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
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

    override val showsClickCursor get() = click != null

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val click = click ?: return false
        if (action != MouseActions.PRESS || button != MouseButtons.LEFT) return true
        getTextComponentAt(position) { it.clickEvent != null }?.first?.clickEvent?.let(click)
        return true
    }
}

/** Focusable centred multi-line text of a plain message (spec ui/dialogs statement 17). */
class DialogMessageElement(guiRenderer: GUIRenderer, private val message: ChatComponent, val width: Int, private val click: (ClickEvent) -> Unit) : Element(guiRenderer), DialogFocus, NarratableWidget {
    private val text = DialogText(guiRenderer, message, width - 2 * DialogLogic.MESSAGE_PADDING, DIALOG_CENTERED_TEXT, click)
    override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.text(output, message.plain)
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
        text.forceSilentApply()
        _size = Vec2f(width, DialogLogic.messageHeight(text.lines))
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
        if (type == KeyChangeTypes.RELEASE || (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_SPACE && key != KeyCodes.KEY_KP_ENTER)) return false
        message.firstClickEvent()?.let(click)
        return true
    }

    override fun onClose() {
        text.onMouseLeave()
    }
}

/** An item body element (spec ui/dialogs statement 18). */
class DialogItemElement(guiRenderer: GUIRenderer, private val stack: ItemStack?, width: Int, height: Int, decorations: Boolean, private val tooltip: Boolean) : Element(guiRenderer), NarratableWidget {
    private val item = RawItemElement(guiRenderer, RawItemElement.DEFAULT_SIZE, stack, null, decorations)
    private var popper: ItemInfoPopper? = null
    private var hint: String? = null
    /** Focusable with or without its tooltip, so Tab reaches every item the screen narrates. */
    override val canFocus get() = true

    init {
        _size = Vec2f(width, height)
    }

    override fun narrate(output: NarrationOutput, focused: Boolean) {
        val stack = stack ?: return WidgetNarration.item(output, "", null)
        val session = context.session
        val name = if (session != null) ContainerTooltips.hoverName(session, stack).plain else stack.getDisplayName(null).plain
        WidgetNarration.item(output, name, hint)
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        item.render(offset, consumer, options)
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        val stack = stack ?: if (tooltip) context.session?.registries?.item?.get(AIR)?.let { ItemStack(it) } else null
        if (tooltip && stack != null) {
            val empty = this.stack == null
            if (!empty) context.session?.let { hint = ContainerTooltips.buildLines(it, stack).drop(1).joinToString("\n") { line -> line.plain }.ifEmpty { null } }
            popper?.hide()
            val widget = if (guiRenderer.widgetInput.inputType.isKeyboard) Popper.widget(this, position, absolute) else null
            popper = ItemInfoPopper(guiRenderer, absolute, stack, if (empty) emptyLines(ContainerGUIManager.advancedTooltips) else null, widget = widget).apply { show() }
        }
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

    companion object {
        private val AIR = minecraft("air")

        /** The tooltip of the empty stack: an empty name and, with advanced tooltips, its id. */
        fun emptyLines(advanced: Boolean): List<ChatComponent> = if (advanced) listOf(EmptyComponent, TextComponent(AIR.toString()).color(ChatColors.DARK_GRAY)) else listOf(EmptyComponent)
    }
}

/** A tooltip shown while hovering or focusing an element. */
class DialogTooltip(private val guiRenderer: GUIRenderer) {
    private var popper: TextPopper? = null

    /** Shows [text] at the mouse [absolute] with the menu placement against [element], hovered at [position] in its own space, or [besideCursor]. */
    fun show(text: ChatComponent?, element: Element, position: Vec2f, absolute: Vec2f, maxWidth: Int = -1, besideCursor: Boolean = false) {
        hide()
        if (text == null) return
        popper = TextPopper(guiRenderer, absolute, text, maxWidth, if (besideCursor) null else Popper.widget(element, position, absolute)).apply { show() }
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
        tooltipNarration = { tooltip?.plain }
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
class DialogWarningButton(guiRenderer: GUIRenderer, private val tooltip: ChatComponent, private val onSubmit: () -> Unit) : Element(guiRenderer), NarratableWidget {
    override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.button(output, WidgetNarration.buttonTitle(output, output.tr("menu.custom_screen_info.button_narration")), true, focused, output.tr("menu.custom_screen_info.tooltip"))
    private var hovered = false
        set(value) {
            field = value
            cacheUpToDate = false
        }
    private var focused = false
    private val popper = DialogTooltip(guiRenderer)
    override val canFocus get() = true

    init {
        _size = Vec2f(DialogLogic.WARNING_SIZE, DialogLogic.WARNING_SIZE)
    }

    override fun onFocusChange(focused: Boolean) {
        if (this.focused == focused) return
        this.focused = focused
        cacheUpToDate = false
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val highlighted = guiRenderer.widgetInput.isHighlighted(hovered, focused)
        val sprite = DialogSprites[guiRenderer, if (highlighted) "dialog/warning_button_highlighted" else "dialog/warning_button"] ?: return
        AtlasImageElement(guiRenderer, sprite, size).render(offset, consumer, options)
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        popper.show(tooltip, this, position, absolute)
        guiRenderer.requestCursor(this, CursorShapes.HAND)
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        popper.hide()
        guiRenderer.releaseCursor(this)
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return false
        submit()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE || key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_SPACE && key != KeyCodes.KEY_KP_ENTER) return false
        submit()
        return true
    }

    private fun submit() {
        WidgetSound.playClick(guiRenderer)
        onSubmit()
    }

    override fun onClose() {
        popper.hide()
    }
}

/** A 17 × 17 checkbox followed by its label (spec ui/dialogs statement 22). */
class DialogCheckbox(guiRenderer: GUIRenderer, private val content: ChatComponent, checked: Boolean, val color: RGBAColor? = null) : Element(guiRenderer), NarratableWidget {
    private val label = DialogText(guiRenderer, ChatComponent.EMPTY, 1, color?.let { DIALOG_TEXT.copy(forcedColor = it) } ?: DIALOG_TEXT, null)
    private var lines = 0
    private var hovered = false
        set(value) {
            field = value
            cacheUpToDate = false
        }
    private var focused = false
    var checked = checked
        private set(value) {
            field = value
            cacheUpToDate = false
        }
    override val canFocus get() = true

    override fun onFocusChange(focused: Boolean) {
        if (this.focused == focused) return
        this.focused = focused
        cacheUpToDate = false
    }

    override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.checkbox(output, content.plain, checked, true, focused)

    init {
        reflow()
    }

    /** Wraps the original label again with the current fonts, keeping the checked state. */
    private fun reflow() {
        val font = guiRenderer.context.font
        val width = CheckboxLayout.width(TextLayout.width(content, font))
        val lines = TextLayout.clampLines(content, width.toFloat(), CheckboxLayout.MAX_LINES, font)
        this.lines = lines.size
        label.prefMaxSize = Vec2f(width.toFloat(), 1.0E9f)
        label.text = BaseComponent(lines.flatMapIndexed { index, line -> if (index == 0) listOf(line) else listOf(TextComponent("\n"), line) })
        label.forceSilentApply()
        _size = Vec2f(width, CheckboxLayout.height(lines.size))
    }

    override fun forceSilentApply() {
        reflow()
        cacheUpToDate = false
    }

    private fun labelOffset() = Vec2f(CheckboxLayout.BOX + CheckboxLayout.GAP, CheckboxLayout.labelTop(lines))

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val highlighted = guiRenderer.widgetInput.isHighlighted(hovered, focused)
        val name = (if (checked) "widget/checkbox_selected" else "widget/checkbox") + if (highlighted) "_highlighted" else ""
        DialogSprites[guiRenderer, name]?.let { AtlasImageElement(guiRenderer, it, Vec2f(CheckboxLayout.BOX, CheckboxLayout.BOX)).render(offset, consumer, options) }
        label.render(offset + labelOffset(), consumer, options)
    }

    private fun toggle() {
        WidgetSound.playClick(guiRenderer)
        checked = !checked
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return false
        toggle()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE || key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_SPACE && key != KeyCodes.KEY_KP_ENTER) return false
        toggle()
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        label.onMouseEnter(position - labelOffset(), absolute)
        guiRenderer.requestCursor(this, CursorShapes.HAND)
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean = label.onMouseMove(position - labelOffset(), absolute)

    override fun onMouseLeave(): Boolean {
        hovered = false
        label.onMouseLeave()
        guiRenderer.releaseCursor(this)
        return true
    }

    override fun onClose() {
        onMouseLeave()
    }
}

/** A button cycling through values: click +1, Shift+click −1, wheel up −1, wheel down +1. */
class DialogCycleButton(guiRenderer: GUIRenderer, width: Int, private val count: Int, initial: Int, private val label: (Int) -> ChatComponent, private val name: ChatComponent, private val display: (Int) -> ChatComponent, private val showsName: Boolean) : ButtonElement(guiRenderer, label(initial), onSubmit = {}), NarratableWidget {
    var index = initial
        private set

    init {
        this.size = Vec2f(width, DialogLogic.BUTTON_HEIGHT)
        onSubmit = { move(if (guiRenderer.isKeyDown(ModifierKeys.SHIFT)) -1 else 1) }
    }

    override fun narrate(output: NarrationOutput, focused: Boolean) {
        val next = DialogLogic.cycle(index, count, 1)
        WidgetNarration.cycle(output, CycleNarration(name.plain, display(index).plain, display(next).plain, showsName), true, focused)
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
