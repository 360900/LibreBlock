/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.gui.rendering.gui.widgets.Composition
import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.NarrationPriorities
import org.libreblock.gui.narrator.NarrationSelector
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.ElementFocusNode
import org.libreblock.gui.rendering.gui.gui.navigateFocus
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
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
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** A screen whose widgets sit at absolute GUI pixel positions computed from W and H (spec ui/screens statements 1 to 6). */
abstract class SpecScreen(guiRenderer: GUIRenderer, val backgroundType: Backgrounds = Backgrounds.MENU) : Screen(guiRenderer), AbstractLayout<Element>, AsyncDrawable, NarratableScreen {
    /** A placed widget; with a [clip] it draws and takes the pointer only inside that rectangle (a list's rows, ui/widgets statement 73). */
    class Placed(val element: Element, var x: Int = 0, var y: Int = 0, var visible: Boolean = true, var alpha: Float = 1.0f, var clip: Rect? = null)

    enum class Backgrounds { MENU, IN_GAME, DEATH, NONE }

    protected val placed: MutableList<Placed> = ArrayList()
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null
    private var focused: Element? = null
        set(value) {
            if (field === value) {
                if (value is TextInputElement || value is TextBoxElement) value.onFocusChange(true)
                return
            }
            field?.onFocusChange(false)
            field = value
            value?.onFocusChange(true)
        }
    private var capturing: Element? = null
    private var pointer: Vec2f? = null

    /** The bar of a list the screen draws itself. */
    protected open val listBar: ListScrollBar? get() = null
    private val relabels = ArrayList<Pair<AbstractButtonElement, () -> Any>>()
    private val hintRelabels = ArrayList<Pair<TextBoxElement, () -> ChatComponent?>>()
    private var labels = ScreenText.revision
    private var laidOut = Pair(-1, -1)
    private var opened = false

    /** Keep class of spec ui/gaps A2: a relayout re-places the widgets, keeping their values, focus and scroll; a return keeps focus and applies no initial focus. */
    protected open val keepsState: Boolean get() = false

    /** Relayout hook: returns whether initial focus applies afterwards; screens that recreate their widgets override this to drop and rebuild them. */
    protected open fun rebuild(): Boolean = true

    /** Redraws every frame, for animated screens. */
    protected open val animated = false

    override val menuBlur: Boolean get() = backgroundType == Backgrounds.MENU
    override val isInGameInterface get() = backgroundType == Backgrounds.IN_GAME

    val widgets: List<Element> get() = placed.map { it.element }

    /** The top-left corner of a placed widget in GUI pixels. */
    fun position(element: Element): Vec2f? = placed.find { it.element === element }?.let { Vec2f(it.x, it.y) }

    val width get() = guiRenderer.scaledSize.x.toInt()
    val height get() = guiRenderer.scaledSize.y.toInt()

    /** Widgets keep their size in a window smaller than they are. */
    override fun applyMaxSize(max: MVec2f) = Unit

    protected fun <T : Element> add(element: T): T {
        element.parent = this
        placed += Placed(element)
        return element
    }

    protected fun button(text: Any, width: Int = ScreenSpec.BUTTON_WIDTH, height: Int = ScreenSpec.BUTTON_HEIGHT, onSubmit: () -> Unit): ButtonElement {
        val button = ButtonElement(guiRenderer, text) { onSubmit() }
        button.size = Vec2f(width, height)
        return add(button)
    }

    protected fun move(element: Element, x: Int, y: Int, visible: Boolean = true, clip: Rect? = null) {
        val entry = placed.find { it.element === element } ?: return
        entry.x = x
        entry.y = y
        entry.visible = visible
        entry.clip = clip
    }

    protected fun remove(element: Element) {
        placed.removeAll { it.element === element }
        if (focused === element) focused = null
        if (activeElement !== element) return
        element.onMouseLeave()
        activeElement = null
    }

    /** Drops every widget, for a rebuild. */
    protected fun clearWidgets() {
        activeElement?.onMouseLeave()
        activeElement = null
        focused = null
        placed.clear()
    }

    protected fun tr(key: String, vararg data: Any?): ChatComponent = ScreenText.tr(context, key, *data)

    /** Option labels in the current language (ui/screens statement 34) */
    protected val optionLabels = OptionsSpec.Labels { key, data -> tr(key, *data).message }

    /** Places every widget for a W by H GUI (statement 1). */
    abstract fun layout(width: Int, height: Int)

    protected open fun drawBackground(canvas: HudCanvas) = ScreenBackground.draw(canvas, backgroundType, menuBlur && (context.environmentOrNull?.profiles?.gui?.menuBackgroundBlur ?: 0) >= 1, panorama)

    protected open fun drawForeground(canvas: HudCanvas) = Unit

    override fun forceSilentApply() {
        super.forceSilentApply()
        for (entry in placed.toList()) entry.element.forceSilentApply()
        relayout(true)
        cacheUpToDate = false
    }

    private fun relayout(force: Boolean = false) {
        val size = Pair(width, height)
        if (!force && size == laidOut) return
        laidOut = size
        layout(size.first, size.second)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        checkLabels()
        relayout()
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        drawBackground(canvas)
        guiRenderer.hud?.drawBackgroundCaptions(offset, consumer, options)
        for (entry in placed.toList()) {
            if (!entry.visible || entry.alpha <= 0.0f) continue
            val clip = entry.clip
            val target = if (clip == null) canvas else HudCanvas(guiRenderer, offset, consumer.scissor(offset.x + clip.x, offset.y + clip.y, offset.x + clip.x + clip.width, offset.y + clip.y + clip.height), options)
            target.element(entry.element, entry.x.toFloat(), entry.y.toFloat(), entry.alpha)
        }
        drawForeground(canvas)
    }

    override fun drawAsync() {
        super<Screen>.drawAsync()
        if (animated) cacheUpToDate = false
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        relayout()
        for (entry in placed) {
            if (!entry.visible) continue
            entry.clip?.let { if (position.x < it.x || position.y < it.y || position.x >= it.x + it.width || position.y >= it.y + it.height) continue }
            val x = position.x - entry.x
            val y = position.y - entry.y
            val size = entry.element.size
            if (x >= 0 && y >= 0 && x < size.x && y < size.y) return Pair(entry.element, Vec2f(x, y))
        }
        return null
    }

    /** The widget holding the pointer since its press and its top-left corner: a dragged slider or scrollbar follows the pointer beyond its bounds (ui/widgets statement 39). */
    private fun capturing(): Pair<MouseCapturing, Vec2f>? {
        val entry = placed.find { it.element === capturing } ?: return null
        val element = entry.element as? MouseCapturing ?: return null
        return if (element.isCapturingMouse) Pair(element, Vec2f(entry.x, entry.y)) else null
    }

    /** A click focuses the clicked widget after its action ran (spec ui/gaps A8). */
    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        capturing()?.let { (element, origin) -> if (element.onMouseActionOutside(position - origin, button, action)) return true }
        if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) listBar?.release()
        if (action == MouseActions.PRESS && listBar?.press(position, button) == true) return true
        val pair = getAt(position)
        val handled = pair?.first?.onMouseAction(pair.second, button, action, count) == true
        capturing = pair?.first
        if (action == MouseActions.PRESS && button == MouseButtons.LEFT && handled) focused = pair?.first?.takeIf { it.canFocus && placed.any { entry -> entry.element === it } }
        return handled || action != MouseActions.PRESS
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val (element, offset) = getAt(position) ?: return true
        element.onScroll(offset, scrollOffset)
        return true
    }

    /** Hover follows the pointer only in mouse mode; in keyboard modes the highlight stays on the focused widget (ui/widgets statements 7 and 8). */
    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        pointer = position
        if (listBar?.move(position) == true) return true
        capturing()?.let { (element, origin) -> element.onMouseMoveOutside(position - origin); return true }
        if (!guiRenderer.widgetInput.inputType.isKeyboard) super<AbstractLayout>.onMouseMove(position, absolute)
        return true
    }

    /** The content moved under a still pointer. */
    protected fun refreshHover() {
        if (listBar?.dragging != true) pointer?.let { onMouseMove(it, it) }
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        pointer = position
        if (!guiRenderer.widgetInput.inputType.isKeyboard) super<AbstractLayout>.onMouseEnter(position, absolute)
        return true
    }

    override fun onMouseLeave(): Boolean {
        pointer = null
        listBar?.leave()
        super<AbstractLayout>.onMouseLeave()
        return true
    }

    /** Keys go to the focused widget first; Tab, Shift+Tab and the arrow keys then move focus (ui/widgets statement 14, ui/controls statement 72). */
    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (focused?.onKey(key, type) == true) return true
        if (type == KeyChangeTypes.RELEASE) return false
        // navigation goes by the key the layout puts there
        navigate(when (context.window.layoutKey(key)) {
            KeyCodes.KEY_TAB -> FocusNavigationEvent.Tab(!context.input.isKeyDown(ModifierKeys.SHIFT))
            KeyCodes.KEY_RIGHT -> FocusNavigationEvent.Arrow(FocusDirection.RIGHT)
            KeyCodes.KEY_LEFT -> FocusNavigationEvent.Arrow(FocusDirection.LEFT)
            KeyCodes.KEY_DOWN -> FocusNavigationEvent.Arrow(FocusDirection.DOWN)
            KeyCodes.KEY_UP -> FocusNavigationEvent.Arrow(FocusDirection.UP)
            else -> return false
        })
        return true
    }

    /** The widgets keyboard navigation may reach, in tab order. */
    protected open fun focusOrder(): List<Placed> = placed.filter { it.visible }

    /** The rows of a widget-row list, each with its widgets left to right. */
    protected open val focusRows: List<List<Element>> get() = emptyList()

    /** A widget gained focus by keyboard navigation. */
    protected open fun onNavigated(element: Element) = Unit

    private fun navigate(event: FocusNavigationEvent) {
        relayout()
        var order = focusOrder()
        val rows = focusRows
        val row = rows.indexOfFirst { focused in it }
        if (event is FocusNavigationEvent.Arrow && row >= 0) {
            val column = rows[row].indexOf(focused)
            val next = when (event.direction) {
                FocusDirection.UP -> rows.subList(0, row).asReversed().map { it.getOrElse(column) { _ -> it.last() } }
                FocusDirection.DOWN -> rows.drop(row + 1).map { it.getOrElse(column) { _ -> it.last() } }
                FocusDirection.LEFT -> rows[row].subList(0, column).asReversed()
                FocusDirection.RIGHT -> rows[row].drop(column + 1)
            }.firstOrNull { it.canFocus }
            if (next != null) {
                focus(next)
                return onNavigated(next)
            }
            if (!event.direction.isVertical) return
            val listed = rows.flatten().toSet()
            order = order.filter { it.element === focused || it.element !in listed }
        }
        val nodes = order.map { ElementFocusNode(it.element, it.element, Rect(it.x, it.y, it.element.size.x.toInt(), it.element.size.y.toInt())) }
        val navigated = navigateFocus(Rect(0, 0, width, height), nodes, focused, focused, event) { focus(it) } ?: return
        onNavigated(navigated)
    }

    override fun onKeyboardInput() = focus(focused)

    /** In mouse mode the hover stays with the pointer; [editing] puts a text field into edit mode. */
    fun focus(element: Element?, editing: Boolean = false) {
        if (!guiRenderer.widgetInput.inputType.isKeyboard) {
            focused = element
            return
        }
        activeElement?.takeIf { it !== element }?.onMouseLeave()
        activeElement = element
        focused = element
        if (editing) element?.startEditing()
        val entry = placed.find { it.element === element } ?: return
        entry.element.onMouseEnter(Vec2f.EMPTY, layoutOffset + Vec2f(entry.x, entry.y))
    }

    val focusedElement get() = focused

    /** Whether a focused text box takes key input. */
    val typing get() = focused is TextBoxElement || focused is TextInputElement

    override val narrationTitle: String get() = ""

    /** Hovered means the pointer is on the widget while the last input was the mouse (ui/narration 13). */
    protected fun hovered(element: Element) = element === activeElement && !guiRenderer.widgetInput.inputType.isKeyboard

    protected open fun narrationRank(element: Element) = 0

    /**
     * A widget-row list as one candidate (ui/narration 22): [rows] holds each row's widgets left to right, [hoveredRow] the row under the pointer;
     * [selector] remembers the last terminal widget of the list.
     */
    protected fun widgetRowList(list: Any, rows: List<List<Element>>, hoveredRow: Int?, selector: NarrationSelector<Element>): NarratableEntry {
        val focusedRow = rows.indexOfFirst { focused != null && focused in it }.takeIf { it >= 0 }
        return NarratableEntry(list, focusedRow != null, hoveredRow != null) { output ->
            val index = WidgetNarration.narratedRow(output.trigger, hoveredRow, focusedRow) ?: return@NarratableEntry
            val widgets = rows[index]
            val pick = selector.select(widgets, output.trigger) { NarrationPriorities.of(it === focused, hovered(it), output.trigger) }?.entry
            WidgetNarration.widgetRow(output, pick?.let { { deeper -> NarratableEntry.widget(it, it === focused, hovered(it)).narrate(deeper) } }, widgets.indexOf(pick), widgets.size, index, rows.size)
        }
    }

    override fun narratables() = placed.filter { it.visible && it.element.narratable }.map { NarratableEntry.widget(it.element, it.element === focused, hovered(it.element), narrationRank(it.element)) }

    override fun onCharPress(char: Int): Boolean {
        (focused ?: activeElement)?.onCharPress(char)
        return true
    }

    override fun onComposition(composition: Composition?) {
        focused?.onComposition(composition)
    }

    /** Labels [button] with [text] again after each resource reload, so a language change shows on the screens already open (ui/screens statement 50). */
    protected fun <T : AbstractButtonElement> relabelled(button: T, text: () -> Any): T {
        relabels += Pair(button, text)
        return button
    }

    /** A button labelled with the translation of [key], see [relabelled]. */
    protected fun trButton(key: String, width: Int = ScreenSpec.BUTTON_WIDTH, onSubmit: () -> Unit) = relabelled(button(tr(key), width, onSubmit = onSubmit)) { tr(key) }

    /** A search box whose styled hint is looked up again after a resource reload. */
    protected fun <T : TextBoxElement> relabelledHint(box: T, text: () -> ChatComponent?): T {
        hintRelabels += Pair(box, text)
        return box
    }

    /** Shows the texts of a new language inside the old boxes. */
    protected open fun relabel() {
        for ((button, text) in relabels) button.textElement.text = text()
        for ((box, text) in hintRelabels) box.hint = text()
        for (entry in placed) (entry.element as? SliderElement)?.refreshText()
    }

    private fun checkLabels() {
        if (labels == ScreenText.revision) return
        labels = ScreenText.revision
        relabel()
        cacheUpToDate = false
    }

    override fun tick() {
        checkLabels()
        for (entry in placed.toList()) entry.element.tick()
        super.tick()
    }

    override val capturesTextInput: Boolean get() = focused?.capturesTextInput == true

    private fun unhover() {
        for (entry in placed) if (entry.element is AbstractButtonElement) entry.element.onMouseLeave()
        activeElement?.takeIf { it !is AbstractButtonElement }?.onMouseLeave()
        activeElement = null
    }

    /** Clears focus, places the widgets and applies initial focus (ui/widgets statement 18). */
    protected fun initialFocus() {
        unhover()
        focused = null
        forceSilentApply()
        if (guiRenderer.widgetInput.inputType.isKeyboard) navigate(FocusNavigationEvent.Tab(true))
    }

    /** The keep-class relayout step (spec ui/gaps A2): re-places the widgets and draws the kept focus in keyboard mode. */
    protected open fun relayoutKeep() {
        forceSilentApply()
        if (guiRenderer.widgetInput.inputType.isKeyboard) focused?.let { focus(it) }
    }

    /** A first open builds and applies initial focus; a later one runs the relayout step of the screen's class (spec ui/gaps A1). */
    override fun onOpen() {
        super.onOpen()
        unhover()
        if (opened && keepsState) return relayoutKeep()
        if (opened) rebuild()
        opened = true
        initialFocus()
    }

    override fun onGuiResize() {
        if (!opened) return
        if (keepsState) relayoutKeep() else if (rebuild()) initialFocus()
    }

    /** Another screen opened over this one: only a widget capturing text input loses focus (spec ui/gaps A1). */
    override fun onHide() {
        super.onHide()
        unhover()
        if (focused?.capturesTextInput == true) focused = null
    }

    /** Closes the screen even when Escape is disabled on it. */
    fun close() {
        canPop = true
        val element = guiRenderer.gui.elementOrder.find { it is org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement<*> && it.layout === this } ?: return
        guiRenderer.gui.pop(element)
    }
}
