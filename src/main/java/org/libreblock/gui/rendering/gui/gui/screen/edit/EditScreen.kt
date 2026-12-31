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

import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.widgets.Composition
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.ElementFocusNode
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.navigateFocus
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import org.libreblock.gui.rendering.gui.widgets.CycleModel
import org.libreblock.gui.rendering.gui.widgets.Rect as WidgetRect
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusDirection
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** In-game screen with widgets at absolute GUI pixel positions (spec ui/book-sign-edit, statements 1 to 3). */
abstract class EditScreen(guiRenderer: GUIRenderer) : Screen(guiRenderer), NarratableScreen {
    protected val session = guiRenderer.context.requireSession()
    open val isInGame: Boolean get() = true
    override val isInGameInterface get() = isInGame
    open val pausesGame: Boolean get() = true
    override val menuBlur get() = !isInGame

    class Widget(
        val element: Element,
        var rect: Rect,
        var visible: Boolean = true,
        val focusable: Boolean = true,
        val focusOnClick: Boolean = true,
        var bordered: Boolean = false,
        var centered: Boolean = false,
        var tooltip: ChatComponent? = null,
    ) {
        /** Whether a visible widget is drawn and takes the mouse; keyboard focus reaches it either way. */
        var drawn = true
    }

    protected val widgets: MutableList<Widget> = mutableListOf()
    private var hovered: Widget? = null
    private var capturing: Widget? = null
    private var tooltipPopper: TextPopper? = null
    private var tooltipWidget: Widget? = null
    private var tooltipKeyboard = false
    var focused: Widget? = null
        private set
    override val capturesTextInput: Boolean get() = focused?.takeIf { it.visible }?.element?.capturesTextInput == true
    protected val lastInputKeyboard get() = guiRenderer.widgetInput.inputType.isKeyboard
    private var built: Vec2f? = null
    private var resized = false

    val width get() = size.x.toInt()
    val height get() = size.y.toInt()

    open fun narration(): String = ""

    override val narrationTitle get() = narration()

    /** The visible focusable widgets, each with its tooltip as hint (ui/narration 11, 32). */
    override fun narratables() = widgets.filter { it.visible && it.focusable && it.element.canFocus }.map { widget ->
        val entry = NarratableEntry.widget(widget.element, widget === focused, widget === hovered && !lastInputKeyboard)
        NarratableEntry(widget.element, entry.focused, entry.hovered) { output ->
            entry.narrate(output)
            widget.tooltip?.let { output.add(NarrationElements.HINT, it.plain) }
        }
    }

    protected fun resetLayout() {
        built = null
    }

    /** Creates or repositions the widgets for a [width] × [height] screen, called on open and on every resize. */
    protected abstract fun layout(width: Int, height: Int, resize: Boolean)

    protected open fun drawBackground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit
    protected open fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit

    /** Key handling before Tab navigation and the focused widget. */
    protected open fun keyBefore(key: KeyCodes): Boolean = false

    /** Key handling after the focused widget did not take [key]. */
    protected open fun keyAfter(key: KeyCodes): Boolean = false

    protected open fun clickBefore(x: Int, y: Int, button: MouseButtons): Boolean = false

    fun add(element: Element, rect: Rect, focusable: Boolean = true, focusOnClick: Boolean = true, bordered: Boolean = false, centered: Boolean = false, tooltip: ChatComponent? = null): Widget {
        element.parent = this
        if (element is TextInputElement) {
            element.hideCursor()
            if (bordered && element.scrolls) element.prefMaxSize = Vec2f(rect.width - 8, rect.height)
        } else if (element !is TextElement) element.size = Vec2f(rect.width, rect.height)
        val widget = Widget(element, rect, focusable = focusable, focusOnClick = focusOnClick, bordered = bordered, centered = centered, tooltip = tooltip)
        widgets += widget
        return widget
    }

    fun button(text: Any, rect: Rect, focusable: Boolean = true, action: () -> Unit) = add(ButtonElement(guiRenderer, text) { action() }, rect, focusable)

    /** A cycle button over [values] starting at [initial], showing [display] alone or, with [nameAndValue], the translated [name] and the value. */
    fun <T> cycle(rect: Rect, name: String?, values: List<T>, initial: T, alternate: List<T>? = null, nameAndValue: Boolean = false, display: (T) -> ChatComponent, set: (T) -> Unit): Pair<Widget, EditCycleButton<T>> {
        val caption = name?.let { key -> { translate(key) } }
        val label: (T) -> ChatComponent = if (nameAndValue && caption != null) { value -> translate(CycleModel.GENERIC_VALUE, caption(), display(value)) } else display
        val button = EditCycleButton(guiRenderer, caption, values, initial, alternate, nameAndValue, label, display, set)
        return Pair(add(button, rect), button)
    }

    fun clearWidgets() {
        clearTooltip()
        hovered?.element?.onMouseLeave()
        hovered = null
        capturing = null
        focused = null
        widgets.clear()
    }

    private fun clearTooltip() {
        tooltipPopper?.let { guiRenderer.popper -= it }
        tooltipPopper = null
    }

    /** Shows the tooltip of the focused widget in a keyboard mode, else of the hovered one, with the mouse at [mouse] when it moved. */
    private fun updateTooltip(mouse: Vec2f? = null) {
        val keyboard = lastInputKeyboard
        val widget = (if (keyboard) focused else hovered)?.takeIf { it.visible }
        val text = widget?.tooltip ?: return clearTooltip()
        val existing = tooltipPopper
        if (existing != null && tooltipWidget === widget && tooltipKeyboard == keyboard) {
            mouse?.let { existing.position = it }
            return
        }
        clearTooltip()
        val rect = widget.rect
        val popper = TextPopper(guiRenderer, mouse ?: guiRenderer.currentMousePosition, text, widget = WidgetRect(rect.x, rect.y, rect.width, rect.height))
        tooltipPopper = popper
        tooltipWidget = widget
        tooltipKeyboard = keyboard
        guiRenderer.popper += popper
    }

    override fun onKeyboardInput() = updateTooltip()

    private fun Widget?.focusChange(focused: Boolean) {
        val element = this?.element ?: return
        if (element is PageButtonElement) element.isFocused = focused else element.onFocusChange(focused)
    }

    fun focus(widget: Widget?) {
        val previous = focused
        if (previous === widget) {
            (widget?.element as? TextInputElement)?.onFocusChange(true)
            return
        }
        focused = widget
        (previous?.element as? TextInputElement)?.let { it.hideCursor(); it.unmark() }
        previous?.focusChange(false)
        (widget?.element as? TextInputElement)?.showCursor()
        widget?.focusChange(true)
        onFocus(previous, widget)
        updateTooltip()
        cacheUpToDate = false
    }

    /** Focuses the text field the screen opens with, in edit mode. */
    protected fun focusField(widget: Widget?) {
        focus(widget)
        widget?.element?.startEditing()
    }

    protected open fun onFocus(previous: Widget?, widget: Widget?) = Unit

    /** [key] in the session's current language, following language reloads. */
    fun translate(key: String, vararg data: Any?): ChatComponent = session.languageView.forceTranslate(minecraft(key), data = data)

    fun textWidth(text: Any) = TextElement(guiRenderer, if (text is String) TextComponent(text) else text, background = null, properties = PLAIN).textWidth

    /** Wrapped line count of [text] at [width] pixels, a trailing line feed adding no line. */
    fun wrappedLines(text: String, width: Int): Int {
        val parts = text.split('\n')
        var lines = 0
        for (index in 0 until if (text.endsWith('\n')) parts.size - 1 else parts.size) {
            val element = TextElement(guiRenderer, TextComponent(parts[index]), background = null, properties = PLAIN)
            element.ignoreDisplaySize = true
            element.prefMaxSize = Vec2f(width.toFloat(), 100000.0f)
            lines += maxOf(element.info.lines.size, 1)
        }
        return maxOf(lines, 1)
    }

    fun drawText(text: Any, x: Int, y: Int, color: Int, consumer: GuiVertexConsumer, options: GUIVertexOptions?, offset: Vec2f, shadow: Boolean = false, maxWidth: Int = -1, charSpacing: CharSpacing = COMPACT_SPACING) {
        val element = TextElement(guiRenderer, if (text is String) TextComponent(text) else text, background = null, properties = TextRenderProperties(shadow = shadow, charSpacing = charSpacing, fallbackColor = argb(color)))
        if (maxWidth > 0) element.prefMaxSize = Vec2f(maxWidth.toFloat(), -1.0f)
        element.render(offset + Vec2f(x, y), consumer, options)
    }

    fun drawCentered(text: Any, centerX: Int, y: Int, color: Int, consumer: GuiVertexConsumer, options: GUIVertexOptions?, offset: Vec2f, shadow: Boolean = true) {
        drawText(text, centerX - textWidth(text) / 2, y, color, consumer, options, offset, shadow)
    }

    fun fill(x: Int, y: Int, width: Int, height: Int, color: Int, consumer: GuiVertexConsumer, options: GUIVertexOptions?, offset: Vec2f) {
        ColorElement(guiRenderer, Vec2f(width, height), argb(color)).render(offset + Vec2f(x, y), consumer, options)
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        val size = size
        if (built != size) {
            val resize = built != null
            built = size
            resized = resize
            layout(width, height, resize)
        }
        for (widget in widgets) widget.element.silentApply()
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val height = height
        for (y in 0 until height step GRADIENT_STEP) {
            fill(0, y, width, minOf(GRADIENT_STEP, height - y), gradient(y, height), consumer, options, offset)
        }
        drawBackground(offset, consumer, options)
        guiRenderer.hud?.drawBackgroundCaptions(offset, consumer, options)
        for (widget in widgets) {
            if (!widget.visible || !widget.drawn) continue
            val rect = widget.rect
            val element = widget.element
            if (element !is TextInputElement) {
                element.render(offset + Vec2f(rect.x, rect.y), consumer, options)
                continue
            }
            if (widget.bordered) {
                val highlighted = focused === widget && element.editMode || guiRenderer.widgetInput.isHighlighted(hovered === widget, focused === widget)
                ScreenCanvas(guiRenderer, offset, consumer, options).sprite(if (highlighted) "widget/text_field_highlighted" else "widget/text_field", rect.x, rect.y, rect.width, rect.height)
            }
            element.render(offset + textOrigin(widget), consumer, options)
        }
        drawForeground(offset, consumer, options)
    }

    protected open fun textOrigin(widget: Widget): Vec2f {
        val rect = widget.rect
        val element = widget.element as TextInputElement
        if (element is EditTextInput && element.multiline) return Vec2f(rect.x + 4, rect.y + 4)
        val y = if (widget.bordered) rect.y + (rect.height - 8) / 2 else rect.y
        if (widget.centered) return Vec2f(rect.x + (rect.width - element.size.x.toInt()) / 2, y)
        return Vec2f(rect.x + if (widget.bordered) 4 else 0, y)
    }

    private fun widgetAt(position: Vec2f): Widget? {
        for (widget in widgets.asReversed()) {
            if (!widget.visible || !widget.drawn) continue
            val rect = widget.rect
            val right = rect.x + rect.width + if (widget.element is EditTextInput && widget.element.multiline) ScrollArea.BAR_WIDTH + 1 else 0
            if (position.x >= rect.x && position.y >= rect.y && position.x < right && position.y < rect.y + rect.height) return widget
        }
        return null
    }

    private fun local(widget: Widget, position: Vec2f): Vec2f {
        if (widget.element is TextInputElement) return position - textOrigin(widget)
        return position - Vec2f(widget.rect.x, widget.rect.y)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        capturing?.let { widget ->
            val element = widget.element
            if (element is MouseCapturing && element.isCapturingMouse) {
                element.onMouseMoveOutside(local(widget, position))
                return true
            }
            capturing = null
        }
        val widget = widgetAt(position)
        if (widget !== hovered) {
            hovered?.element?.onMouseLeave()
            hovered = widget
            cacheUpToDate = false
            widget?.element?.onMouseEnter(local(widget, position), absolute)
        } else {
            widget?.element?.onMouseMove(local(widget, position), absolute)
        }
        updateTooltip(absolute)
        onMouse(position, absolute)
        return true
    }

    protected open fun onMouse(position: Vec2f, absolute: Vec2f) = Unit

    override fun onMouseLeave(): Boolean {
        hovered?.element?.onMouseLeave()
        hovered = null
        if (!tooltipKeyboard) clearTooltip()
        cacheUpToDate = false
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        capturing?.let { widget ->
            val element = widget.element
            if (element is MouseCapturing && element.isCapturingMouse && element.onMouseActionOutside(local(widget, position), button, action)) {
                if (!element.isCapturingMouse) capturing = null
                return true
            }
        }
        if (action == MouseActions.PRESS && clickBefore(position.x.toInt(), position.y.toInt(), button)) return true
        val widget = widgetAt(position) ?: return true
        if (widget.element is AbstractButtonElement && (widget.element as AbstractButtonElement).disabled) return true
        val focusable = widget.focusable && widget.focusOnClick && widget.element.canFocus
        val handled = widget.element.onMouseAction(local(widget, position), button, action, count)
        if (action == MouseActions.PRESS && button == MouseButtons.LEFT && handled && focusable && widget.visible) focus(widget)
        val element = widget.element
        if (element is MouseCapturing && element.isCapturingMouse) capturing = widget
        cacheUpToDate = false
        return true
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val widget = widgetAt(position) ?: return true
        widget.element.onScroll(local(widget, position), scrollOffset)
        return true
    }

    private fun navigate(event: FocusNavigationEvent) {
        val nodes = widgets.filter { it.visible && it.focusable && (it.element.canFocus || it === focused) }
            .map { ElementFocusNode(it, it.element, WidgetRect(it.rect.x, it.rect.y, it.rect.width, it.rect.height)) }
        navigateFocus(WidgetRect(0, 0, width, height), nodes, focused, focused?.element, event) { focus(it) }
    }

    protected fun initialFocus() {
        if (lastInputKeyboard) navigate(FocusNavigationEvent.Tab(true))
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        val focused = focused?.takeIf { it.visible }
        if (type == KeyChangeTypes.RELEASE) return focused?.element?.onKey(key, type) == true
        if (keyBefore(key)) return true
        val element = focused?.element
        val confirm = key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_KP_ENTER
        val handled = when {
            element is AbstractButtonElement && !element.disabled && (confirm || key == KeyCodes.KEY_SPACE) -> {
                element.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)
                true
            }

            element is PageButtonElement && (confirm || key == KeyCodes.KEY_SPACE) -> {
                element.press()
                true
            }

            element is TextInputElement && !(confirm && element.editMode && !(element is EditTextInput && element.multiline)) && key != KeyCodes.KEY_PAGE_UP && key != KeyCodes.KEY_PAGE_DOWN -> {
                cacheUpToDate = false
                // a key the field does not use reaches the F3 keys
                element.onKey(key, type)
            }

            element != null && element !is TextInputElement && element !is AbstractButtonElement && element !is PageButtonElement -> element.onKey(key, type)
            else -> false
        }
        if (handled) return true
        val navigation = when (context.window.layoutKey(key)) {
            KeyCodes.KEY_TAB -> FocusNavigationEvent.Tab(!guiRenderer.isKeyDown(ModifierKeys.SHIFT))
            KeyCodes.KEY_RIGHT -> FocusNavigationEvent.Arrow(FocusDirection.RIGHT)
            KeyCodes.KEY_LEFT -> FocusNavigationEvent.Arrow(FocusDirection.LEFT)
            KeyCodes.KEY_DOWN -> FocusNavigationEvent.Arrow(FocusDirection.DOWN)
            KeyCodes.KEY_UP -> FocusNavigationEvent.Arrow(FocusDirection.UP)
            else -> null
        }
        if (navigation != null) {
            navigate(navigation)
            return true
        }
        return keyAfter(key)
    }

    override fun onOpen() {
        super.onOpen()
        forceSilentApply()
        resized = false
    }

    /** A finished reload lays the screen out again at the same size; a new size already did. */
    override fun onGuiResize() {
        if (built != null && !resized) {
            layout(width, height, true)
            forceSilentApply()
        }
        resized = false
    }

    /** Another screen opened over this one: a focused widget capturing text input loses focus (spec ui/gaps A1). */
    override fun onHide() {
        super.onHide()
        if (capturesTextInput) focus(null)
        clearTooltip()
    }

    override fun onClose() {
        clearTooltip()
        super.onClose()
    }

    override fun onComposition(composition: Composition?) {
        focused?.takeIf { it.visible }?.element?.onComposition(composition)
    }

    override fun onCharPress(char: Int): Boolean {
        val element = focused?.takeIf { it.visible }?.element
        if (element is TextInputElement) {
            element.onCharPress(char)
            cacheUpToDate = false
        }
        return true
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun tick() {
        (focused?.element as? TextInputElement)?.tick()
        updateTooltip()
        super.tick()
    }

    /** Closes this screen. */
    fun close() {
        val gui = guiRenderer.gui
        val entry = gui.elementOrder.firstOrNull { it is LayoutedGUIElement<*> && it.element === this } ?: return
        gui.pop(entry)
    }

    /** Replaces this screen with [screen]. */
    fun replace(screen: EditScreen) {
        close()
        guiRenderer.gui.push(screen)
    }

    companion object {
        private const val GRADIENT_STEP = 4
        val COMPACT_SPACING = CharSpacing(top = 0.0f, bottom = 1.0f, horizontal = 1.0f)
        val PLAIN = TextRenderProperties(shadow = false, charSpacing = COMPACT_SPACING)
        val CLICK = minecraft("ui.button.click")

        /** On/off cycle values, true first. */
        val BOOLEANS = listOf(true, false)

        fun argb(argb: Int) = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)

        fun gradient(y: Int, height: Int): Int {
            if (height <= 0) return EditScreenSpec.BACKGROUND_TOP
            val t = y.toFloat() / height
            var color = 0
            for (shift in intArrayOf(24, 16, 8, 0)) {
                val a = (EditScreenSpec.BACKGROUND_TOP ushr shift) and 0xFF
                val b = (EditScreenSpec.BACKGROUND_BOTTOM ushr shift) and 0xFF
                color = color or (((a + (b - a) * t).toInt() and 0xFF) shl shift)
            }
            return color
        }
    }
}

/**
 * A cycle button over [values]: a press moves to the next value, Shift+press or wheel up to the previous one, wheel down to the next.
 * While Alt is held presses and the narrated next value use [alternate] at the same index. [label] is the shown message, [display] the value text, [name] the narrated name (empty when null).
 */
class EditCycleButton<T>(
    guiRenderer: GUIRenderer,
    private val name: (() -> ChatComponent)?,
    values: List<T>,
    initial: T,
    private val alternate: List<T>?,
    private val nameAndValue: Boolean,
    private val label: (T) -> ChatComponent,
    private val display: (T) -> ChatComponent,
    private val onChange: (T) -> Unit,
) : ButtonElement(guiRenderer, label(initial), onSubmit = {}) {
    private val model = CycleModel(values, initial, alternate) { onChange(it); refresh() }
    val value: T get() = model.value

    init {
        onSubmit = { model.press(false, alt()) }
        // in a list of two the previous value is the next one
        if (values.size > 2 || alternate != null) previousStep = { model.press(true, alt()) }
        cycle = { CycleNarration(name?.invoke()?.plain ?: "", display(model.value).plain, display(model.next(alt())).plain, nameAndValue) }
    }

    private fun alt() = alternate != null && guiRenderer.isKeyDown(ModifierKeys.ALT)

    /** Shows [value], set from outside the button; nothing is reported. */
    fun select(value: T) {
        model.select(value)
        refresh()
    }

    private fun refresh() {
        textElement.text = label(model.value)
    }
}
