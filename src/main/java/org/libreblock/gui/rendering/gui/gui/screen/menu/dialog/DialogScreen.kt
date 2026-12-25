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

import org.libreblock.data.container.stack.StackValidation
import org.libreblock.gui.rendering.gui.widgets.Composition
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.dialog.Dialog
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogAfterAction
import org.libreblock.data.dialog.DialogBody
import org.libreblock.data.dialog.DialogButton
import org.libreblock.data.dialog.DialogHolder
import org.libreblock.data.dialog.DialogInput
import org.libreblock.data.dialog.DialogInputControl
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.dialog.DialogType
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.events.click.ChangePageClickEvent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.CopyToClipboardClickEvent
import org.libreblock.data.text.events.click.CustomClickEvent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.events.click.SendMessageClickEvent
import org.libreblock.data.text.events.click.ShowDialogClickEvent
import org.libreblock.data.text.events.click.SuggestChatClickEvent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.gui.ElementFocusNode
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.navigateFocus
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusDirection
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.net.URI

/** A server-driven dialog: header with title and warning button, scrollable body, footer buttons (spec ui/dialogs statements 25 to 28). */
class DialogScreen(guiRenderer: GUIRenderer, val dialog: Dialog, val session: PlaySession? = guiRenderer.context.session) : Screen(guiRenderer), EscapeHandler, NarratableScreen {
    private class Leaf(val element: Element, var x: Int = 0, var y: Int = 0)

    /** A body row; [measure] places its leaves again from their current sizes and gives the row's width and height. */
    private class Block(val leaves: List<Leaf>, private val measure: (List<Leaf>) -> Pair<Int, Int>) {
        var width = 0
            private set
        var height = 0
            private set

        fun update() {
            val (width, height) = measure(leaves)
            this.width = width
            this.height = height
        }
    }

    private val title = DialogText(guiRenderer, dialog.title, Int.MAX_VALUE / 2, DIALOG_TEXT, null)
    private val warning = DialogWarningButton(guiRenderer, translate("menu.custom_screen_info.tooltip")) { DialogScreens.warn(guiRenderer, session) }
    private val inputs = ArrayList<Pair<String, () -> DialogLogic.InputValue>>()
    private val blocks: List<Block> = body()
    private val footer: List<Element> = footer()
    private val footerHeight = DialogLogic.footerHeight(dialog)
    private val body = blocks.flatMap { block -> block.leaves.map { it.element } }
    private val focusables = listOf(warning) + body.filter { it.canFocus } + footer

    private val positions = HashMap<Element, Vec2f>()
    private var layout = DialogLogic.Layout(0, 0, 0, 0)
    private var bodyX = 0
    private var bodyWidth = 0
    private var bodyHeight = 0
    private var scroll = 0.0
    private var focused: Element? = null
    private var hovered: Element? = null
    private var capturing: Element? = null
    private var grab: Float? = null
    private var mouse: Pair<Vec2f, Vec2f>? = null

    val pause get() = dialog.pause
    override val narrationTitle get() = dialog.title.plain
    override val capturesTextInput get() = focused?.capturesTextInput == true

    /** The grid and footer buttons in order. */
    val buttons get() = (body + footer).filterIsInstance<DialogButtonElement>()

    override fun narratables(): List<NarratableEntry> = focusables.filter {
        (it === warning || it.canFocus) && !(it is AbstractButtonElement && it.disabled)
    }.map {
        NarratableEntry.widget(it, it === focused, it === hovered && !guiRenderer.widgetInput.inputType.isKeyboard, if (it === warning) -10 else 0)
    }

    init {
        // a parent would wrap single line texts at the window width
        for (element in listOf(warning) + body + footer) if (element !is DialogText) element.parent = this
        for (element in body + footer) if (element !is DialogText) keepSize(element)
        forceSilentApply()
    }

    /** The dialog's sizes hold in a smaller window too, where the body scrolls; labels stay on one line, scrolling in their widget. */
    private fun keepSize(element: Element) {
        element.keepsSize = true
        val label = when (element) {
            is AbstractButtonElement -> element.textElement
            is SliderElement -> element.textElement
            else -> return
        }
        label.keepsSize = true
        label.forceSilentApply()
    }

    private fun translate(key: String, vararg args: Any?) = DialogScreens.translate(guiRenderer, key, *args)

    fun values() = DialogLogic.values(inputs.map { (key, value) -> key to value() })

    private fun single(element: Element) = Block(listOf(Leaf(element))) { Pair(element.size.x.toInt(), element.size.y.toInt()) }

    private fun message(message: DialogBody.PlainMessage) = DialogMessageElement(guiRenderer, message.contents, message.width) { click(it) }

    private fun button(button: DialogButton) = DialogButtonElement(guiRenderer, button.label, button.width, button.tooltip) { DialogActions.run(this, button.action, dialog.afterAction) }

    private fun body(): List<Block> {
        val blocks = ArrayList<Block>()
        for (body in dialog.body) blocks += when (body) {
            is DialogBody.PlainMessage -> single(message(body))
            is DialogBody.Item -> item(body)
        }
        for (input in dialog.inputs) blocks += input(input)
        grid()?.let { blocks += it }
        return blocks
    }

    private fun itemStack(body: DialogBody.Item, session: PlaySession): ItemStack? {
        val item = session.registries.item[body.item] ?: return null
        val components = body.components?.let { raw ->
            @Suppress("UNCHECKED_CAST")
            val patch = (raw as? Map<*, *>)?.mapKeys { it.key.toString() } as? Map<String, Any> ?: throw IllegalArgumentException("Invalid item components")
            ComponentDataFormReader.patch(patch, session.registries)
        } ?: ItemComponents.EMPTY
        return StackValidation.build(item, body.count, components, session)
    }

    private fun item(body: DialogBody.Item): Block {
        val stack = try {
            session?.let { itemStack(body, it) }
        } catch (error: Throwable) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Invalid dialog item ${body.item}: $error" }
            null
        }
        val item = DialogItemElement(guiRenderer, stack, body.width, body.height, body.showDecorations, body.showTooltip)
        val description = body.description?.let { message(it) } ?: return single(item)
        return Block(listOf(Leaf(item), Leaf(description, body.width + ITEM_SPACING))) { (itemLeaf, descriptionLeaf) ->
            val descriptionHeight = description.size.y.toInt()
            val height = maxOf(body.height, descriptionHeight)
            itemLeaf.y = (height - body.height) / 2
            descriptionLeaf.y = (height - descriptionHeight) / 2
            Pair(body.width + ITEM_SPACING + description.width, height)
        }
    }

    private fun input(input: DialogInput): Block = when (val control = input.control) {
        is DialogInputControl.Text -> {
            val multiline = control.multiline
            val height = multiline?.let { DialogLogic.multilineHeight(it) } ?: DialogLogic.BUTTON_HEIGHT
            val warning = translate("menu.custom_screen_info.input.tooltip").apply { setFallbackColor(argb(DialogLogic.PII_COLOR)) }
            val box = DialogEditBox(guiRenderer, control.width, height, control.maxLength, control.initial, multiline != null, multiline?.maxLines, warning, control.label) { translate("gui.multiLineEditBox.character_limit", it, control.maxLength) }
            inputs += input.key to { DialogLogic.textValue(box.value) }
            if (!control.labelVisible) single(box) else {
                val label = DialogText(guiRenderer, control.label, Int.MAX_VALUE / 2, DIALOG_TEXT, null)
                val labelHeight = DialogLogic.LINE_HEIGHT + LABEL_SPACING
                Block(listOf(Leaf(label), Leaf(box, 0, labelHeight))) { Pair(maxOf(label.textWidth, control.width), labelHeight + height) }
            }
        }

        is DialogInputControl.Toggle -> {
            val checkbox = DialogCheckbox(guiRenderer, control.label, control.initial)
            inputs += input.key to { DialogLogic.toggleValue(control, checkbox.checked) }
            single(checkbox)
        }

        is DialogInputControl.SingleOption -> {
            val button = DialogCycleButton(guiRenderer, control.width, control.options.size, DialogLogic.initialOption(control), { optionLabel(control, it) }, control.label, { DialogLogic.optionDisplay(control.options[it]) }, control.labelVisible)
            inputs += input.key to { DialogLogic.optionValue(control.options[button.index]) }
            single(button)
        }

        is DialogInputControl.NumberRange -> {
            val initial = DialogLogic.rangePosition(control, DialogLogic.rangeInitial(control)).toDouble()
            val slider = SliderElement(guiRenderer, "", 0.0, 1.0, initial, { translate(control.labelFormat, control.label, DialogLogic.formatRange(DialogLogic.rangeValue(control, it))) }) {}
            slider.size = Vec2f(control.width, DialogLogic.BUTTON_HEIGHT)
            inputs += input.key to { DialogLogic.numberValue(DialogLogic.rangeValue(control, slider.value)) }
            single(slider)
        }
    }

    private fun optionLabel(control: DialogInputControl.SingleOption, index: Int): ChatComponent {
        val display = DialogLogic.optionDisplay(control.options[index])
        return if (control.labelVisible) translate("options.generic_value", control.label, display) else display
    }

    private fun grid(): Block? {
        val (buttons, columns) = when (val type = dialog.type) {
            is DialogType.MultiAction -> Pair(type.actions, type.columns)
            is DialogType.ServerLinks -> Pair(session?.serverLinks.orEmpty().map { DialogButton(it.name(session?.language), DialogAction.OpenURL(it.uri), null, type.buttonWidth) }, type.columns)
            is DialogType.DialogList -> Pair(session?.dialogs?.resolve(type.dialogs).orEmpty().map { DialogButton(it.buttonTitle, DialogAction.ShowDialog(DialogHolder.Inline(it)), null, type.buttonWidth) }, type.columns)
            else -> return null
        }
        val grid = DialogLogic.grid(buttons.map { it.width }, columns)
        return Block(buttons.mapIndexed { index, button -> Leaf(button(button), grid.positions[index].first, grid.positions[index].second) }) { Pair(grid.width, grid.height) }
    }

    private fun footer(): List<Element> = when (val type = dialog.type) {
        is DialogType.Notice -> listOf(button(type.action))
        is DialogType.Confirmation -> listOf(button(type.yes), button(type.no))
        is DialogType.MultiAction -> listOfNotNull(type.exit?.let { button(it) })
        is DialogType.ServerLinks -> listOfNotNull(type.exit?.let { button(it) })
        is DialogType.DialogList -> listOfNotNull(type.exit?.let { button(it) })
    }

    private fun click(event: ClickEvent) {
        val action = when (event) {
            is OpenURLClickEvent -> DialogAction.OpenURL(URI(event.url))
            is SendMessageClickEvent -> DialogAction.RunCommand(event.message)
            is SuggestChatClickEvent -> DialogAction.SuggestCommand(event.message)
            is CopyToClipboardClickEvent -> DialogAction.CopyToClipboard(event.text)
            is ShowDialogClickEvent -> DialogAction.ShowDialog(session?.let { event.holder(it) } ?: return)
            is CustomClickEvent -> DialogAction.Custom(event.id, event.payload)
            is ChangePageClickEvent -> DialogAction.ChangePage(event.page)
            else -> return
        }
        DialogActions.run(this, action, dialog.afterAction)
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        val width = size.x.toInt()
        val height = size.y.toInt()
        // fonts may have changed: text is wrapped and measured again from the original labels
        title.forceSilentApply()
        for (element in body) if (element is DialogCheckbox || element is DialogMessageElement || element is DialogText) element.forceSilentApply()
        for (block in blocks) block.update()
        val (titleX, warningX) = DialogLogic.header(width, title.textWidth)
        val rowY = ScreenSpec.alignY(DialogLogic.HEADER_HEIGHT, DialogLogic.WARNING_SIZE)
        positions[title] = Vec2f(titleX, rowY + ScreenSpec.alignY(DialogLogic.WARNING_SIZE, DialogLogic.LINE_HEIGHT))
        val (x, y) = DialogLogic.warningPosition(warningX, rowY, width, height)
        positions[warning] = Vec2f(x, y)

        bodyWidth = blocks.maxOfOrNull { it.width } ?: 0
        bodyHeight = if (blocks.isEmpty()) 0 else blocks.sumOf { it.height } + DialogLogic.BODY_SPACING * (blocks.size - 1)
        layout = DialogLogic.layout(height, footerHeight, bodyHeight)
        bodyX = ScreenSpec.frameX(width, bodyWidth + 2 * DialogLogic.SCROLL_RESERVE) + DialogLogic.SCROLL_RESERVE
        var top = 0
        for (block in blocks) {
            val left = bodyX + (bodyWidth - block.width) / 2
            for (leaf in block.leaves) positions[leaf.element] = Vec2f(left + leaf.x, top + leaf.y)
            top += block.height + DialogLogic.BODY_SPACING
        }
        scroll = scroll.coerceIn(0.0, layout.maxScroll.toDouble())

        val spacing = if (dialog.type is DialogType.Notice || dialog.type is DialogType.Confirmation) DialogLogic.FOOTER_SPACING else 0
        var left = ScreenSpec.frameX(width, footer.sumOf { it.size.x.toInt() } + spacing * (footer.size - 1))
        val footerY = height - footerHeight + ScreenSpec.alignY(footerHeight, DialogLogic.BUTTON_HEIGHT)
        for (button in footer) {
            positions[button] = Vec2f(left, footerY)
            left += button.size.x.toInt() + spacing
        }
        cacheUpToDate = false
        refreshHover()
    }

    private fun position(element: Element): Vec2f {
        val position = positions[element] ?: Vec2f.EMPTY
        if (element === title || element === warning || element in footer) return position
        return Vec2f(position.x, (layout.contentY + position.y - scroll).toFloat())
    }

    private fun visible(element: Element): Boolean {
        if (element === title || element === warning || element in footer) return true
        val top = position(element).y
        val bottom = top + element.size.y
        val viewTop = layout.contentY.toFloat()
        return top < viewTop + layout.view && bottom > viewTop
    }

    private val bodyViewport get() = Rect(bodyX - DialogLogic.SCROLL_RESERVE, layout.contentY, bodyWidth + 2 * DialogLogic.SCROLL_RESERVE, layout.view)
    private val scrollbarX get() = bodyX + bodyWidth + DialogLogic.SCROLLBAR_GAP

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        title.render(offset + position(title), consumer, options)
        val view = bodyViewport
        val clipped = consumer.scissor(offset.x + view.left, offset.y + view.top, offset.x + view.right, offset.y + view.bottom)
        for (element in body) {
            if (visible(element)) element.render(offset + position(element), clipped, options)
        }
        if (layout.scrollable) {
            ScreenCanvas(guiRenderer, offset, consumer, options).sprite("widget/scroller_background", scrollbarX, layout.contentY, DialogLogic.SCROLLBAR_WIDTH, layout.view)
            val thumb = DialogLogic.thumbHeight(layout.view, bodyHeight)
            val y = DialogLogic.thumbY(layout.contentY, layout.view, bodyHeight, scroll, layout.maxScroll)
            DialogSprites[guiRenderer, "widget/scroller"]?.let { AtlasImageElement(guiRenderer, it, Vec2f(DialogLogic.SCROLLBAR_WIDTH, thumb)).render(offset + Vec2f(scrollbarX, y), consumer, options) }
        }
        for (button in footer) button.render(offset + position(button), consumer, options)
        warning.render(offset + position(warning), consumer, options)
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    private fun at(position: Vec2f): Pair<Element, Vec2f>? {
        val viewTop = layout.contentY
        val inView = position.y >= viewTop && position.y < viewTop + layout.view
        for (element in listOf(warning) + footer + body) {
            if (element in body && (!inView || !visible(element))) continue
            val delta = position - position(element)
            if (delta.x >= 0 && delta.y >= 0 && delta.x < element.size.x + ((element as? DialogEditBox)?.barWidth ?: 0) && delta.y < element.size.y) return Pair(element, delta)
        }
        return null
    }

    private fun setFocus(element: Element?, keyboard: Boolean) {
        val previous = focused
        if (previous === element) {
            if (element is DialogEditBox) element.focused = true
            return
        }
        focused = element
        if (previous != null) {
            if (previous is DialogFocus) previous.focused = false else {
                if (keyboard && previous !== hovered) previous.onMouseLeave()
                previous.onFocusChange(false)
            }
        }
        if (element == null) return
        if (keyboard && element in body) {
            val top = positions[element]?.y?.toInt() ?: 0
            scroll = DialogLogic.scrollTo(scroll, top, top + element.size.y.toInt(), layout.view, layout.maxScroll)
        }
        if (element is DialogFocus) element.focused = true else {
            if (keyboard && element !== hovered) element.onMouseEnter(Vec2f.EMPTY, position(element))
            element.onFocusChange(true)
        }
        if (keyboard && element in body) refreshHover()
        cacheUpToDate = false
    }

    /** Shown again: drops only focus that captures text input, then repositions. */
    fun clearFocus() {
        clearTextFocus()
        forceSilentApply()
    }

    private fun clearTextFocus() {
        if (focused?.capturesTextInput != true) return
        setFocus(null, false)
        capturing = null
        grab = null
    }

    /** The pointer stays still while the content under it moves: hover and text hover follow the content. */
    private fun refreshHover() {
        val (position, absolute) = mouse ?: return
        val hit = at(position)
        if (hit?.first !== hovered) {
            hovered?.onMouseLeave()
            hovered = hit?.first
            hit?.let { it.first.onMouseEnter(it.second, absolute) }
        } else {
            hit?.let { it.first.onMouseMove(it.second, absolute) }
        }
    }

    private fun dragScroll(y: Float) {
        val last = grab ?: return
        grab = if (guiRenderer.widgetInput.releaseMissed) null else y
        if (!guiRenderer.pointerDrags) return
        val max = layout.maxScroll
        scroll = when {
            y < layout.contentY -> 0.0
            y > layout.contentY + layout.view -> max.toDouble()
            else -> (scroll + (y - last).toDouble() * maxOf(1, max) / maxOf(1, layout.view - DialogLogic.thumbHeight(layout.view, bodyHeight))).coerceIn(0.0, max.toDouble())
        }
        cacheUpToDate = false
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        mouse = Pair(position, absolute)
        val capturing = capturing
        if (capturing is MouseCapturing && capturing.isCapturingMouse) {
            capturing.onMouseMoveOutside(position - position(capturing))
            return true
        }
        this.capturing = null
        if (grab != null) {
            dragScroll(position.y)
            return true
        }
        val hit = at(position)
        if (hit?.first !== hovered) {
            hovered?.onMouseLeave()
            hovered = hit?.first
            hit?.let { it.first.onMouseEnter(it.second, absolute) }
        } else {
            hit?.let { it.first.onMouseMove(it.second, absolute) }
        }
        return true
    }

    override fun onMouseLeave(): Boolean {
        mouse = null
        hovered?.onMouseLeave()
        hovered = null
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val capturing = capturing
        if (capturing is MouseCapturing && capturing.isCapturingMouse) {
            capturing.onMouseActionOutside(position - position(capturing), button, action)
            if (!capturing.isCapturingMouse) this.capturing = null
            return true
        }
        if (grab != null && action == MouseActions.RELEASE) {
            grab = null
            return true
        }
        if (layout.scrollable && action == MouseActions.PRESS && button == MouseButtons.LEFT && position.x >= scrollbarX && position.x < scrollbarX + DialogLogic.SCROLLBAR_WIDTH && position.y >= layout.contentY && position.y < layout.contentY + layout.view) {
            grab = position.y
            return true
        }
        val (element, delta) = at(position) ?: return action != MouseActions.PRESS
        val handled = element.onMouseAction(delta, button, action, count)
        if (handled && action == MouseActions.PRESS && button == MouseButtons.LEFT && element.canFocus) setFocus(element, false)
        if (element is MouseCapturing && element.isCapturingMouse) this.capturing = element
        return handled || action != MouseActions.PRESS
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (!bodyViewport.contains(position.x.toDouble(), position.y.toDouble())) return true
        val hit = at(position)
        if (hit != null && hit.first is DialogCycleButton) return hit.first.onScroll(hit.second, scrollOffset)
        if (hit != null && hit.first is DialogEditBox && hit.first.onScroll(hit.second, scrollOffset)) return true
        if (!layout.scrollable) return true
        scroll = (scroll - scrollOffset.y * DialogLogic.SCROLL_RATE).coerceIn(0.0, layout.maxScroll.toDouble())
        cacheUpToDate = false
        refreshHover()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_ESCAPE) return true
        if (focused?.onKey(key, type) == true) return true
        // a key or release the focused widget does not use reaches the F3 keys
        if (type == KeyChangeTypes.RELEASE) return false
        navigate(when (context.window.layoutKey(key)) {
            KeyCodes.KEY_TAB -> FocusNavigationEvent.Tab(!guiRenderer.isKeyDown(ModifierKeys.SHIFT))
            KeyCodes.KEY_RIGHT -> FocusNavigationEvent.Arrow(FocusDirection.RIGHT)
            KeyCodes.KEY_LEFT -> FocusNavigationEvent.Arrow(FocusDirection.LEFT)
            KeyCodes.KEY_DOWN -> FocusNavigationEvent.Arrow(FocusDirection.DOWN)
            KeyCodes.KEY_UP -> FocusNavigationEvent.Arrow(FocusDirection.UP)
            else -> return false
        })
        return true
    }

    private fun navigate(event: FocusNavigationEvent) {
        val nodes = focusables.map { element -> position(element).let { ElementFocusNode(element, element, Rect(it.x.toInt(), it.y.toInt(), element.size.x.toInt(), element.size.y.toInt())) } }
        navigateFocus(Rect(0, 0, size.x.toInt(), size.y.toInt()), nodes, focused, focused, event) { setFocus(it, true) }
    }

    private var opened = false

    override fun onOpen() {
        super.onOpen()
        if (guiRenderer.widgetInput.inputType.isKeyboard) {
            if (!opened) navigate(FocusNavigationEvent.Tab(true)) else focused?.takeIf { it !is DialogFocus }?.let { it.onMouseEnter(Vec2f.EMPTY, position(it)) }
        }
        opened = true
    }

    /** Ends the hover of the pointed widget and the one keyboard focus gives, with their tooltips. */
    private fun leave() {
        onMouseLeave()
        focused?.takeIf { it !is DialogFocus }?.onMouseLeave()
    }

    override fun onCharPress(char: Int): Boolean {
        focused?.onCharPress(char)
        return true
    }

    override fun onComposition(composition: Composition?) {
        focused?.onComposition(composition)
    }

    override fun onEscape() {
        if (!dialog.canCloseWithEscape) return
        DialogActions.run(this, dialog.cancelAction, DialogAfterAction.CLOSE)
    }

    override fun tick() {
        super.tick()
        for (element in body) element.tick()
    }

    override fun onHide() {
        leave()
        clearTextFocus()
        for (element in body) element.onHide()
    }

    override fun onClose() {
        leave()
        for (element in listOf(warning) + body + footer) element.onClose()
    }

    private companion object {
        const val ITEM_SPACING = 2
        const val LABEL_SPACING = 4
    }
}
