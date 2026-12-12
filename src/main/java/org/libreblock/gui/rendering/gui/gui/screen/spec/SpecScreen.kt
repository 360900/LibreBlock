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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusDirection
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.FocusPath
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.WidgetNode
import org.libreblock.gui.rendering.gui.widgets.WidgetScreen
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** A screen whose widgets sit at absolute GUI pixel positions computed from W and H (spec ui/screens statements 1 to 6). */
abstract class SpecScreen(guiRenderer: GUIRenderer, val backgroundType: Backgrounds = Backgrounds.MENU) : Screen(guiRenderer), AbstractLayout<Element>, AsyncDrawable, NarratableScreen {
    class Placed(val element: Element, var x: Int = 0, var y: Int = 0, var visible: Boolean = true, var alpha: Float = 1.0f)

    enum class Backgrounds { MENU, IN_GAME, DEATH, NONE }

    protected val placed: MutableList<Placed> = ArrayList()
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null
    private var focused: Element? = null
    private var laidOut = Pair(-1, -1)

    /** Redraws every frame, for animated screens. */
    protected open val animated = false

    override val menuBlur: Boolean get() = backgroundType == Backgrounds.MENU

    val widgets: List<Element> get() = placed.map { it.element }

    val width get() = guiRenderer.scaledSize.x.toInt()
    val height get() = guiRenderer.scaledSize.y.toInt()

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

    protected fun move(element: Element, x: Int, y: Int, visible: Boolean = true) {
        val entry = placed.find { it.element === element } ?: return
        entry.x = x
        entry.y = y
        entry.visible = visible
    }

    protected fun remove(element: Element) {
        placed.removeAll { it.element === element }
        if (focused === element) focused = null
        if (activeElement === element) activeElement = null
    }

    protected fun tr(key: String, vararg data: Any?): ChatComponent = ScreenText.tr(context, key, *data)

    /** Places every widget for a W by H GUI (statement 1). */
    abstract fun layout(width: Int, height: Int)

    protected open fun drawBackground(canvas: HudCanvas) = ScreenBackground.draw(canvas, backgroundType, menuBlur && (context.environmentOrNull?.profiles?.gui?.menuBackgroundBlur ?: 0) >= 1)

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
        relayout()
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        drawBackground(canvas)
        for (entry in placed.toList()) {
            if (!entry.visible || entry.alpha <= 0.0f) continue
            canvas.element(entry.element, entry.x.toFloat(), entry.y.toFloat(), entry.alpha)
        }
        drawForeground(canvas)
    }

    override fun drawAsync() {
        if (animated || context.session == null) cacheUpToDate = false
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        relayout()
        for (entry in placed.asReversed()) {
            if (!entry.visible) continue
            val x = position.x - entry.x
            val y = position.y - entry.y
            val size = entry.element.size
            if (x >= 0 && y >= 0 && x < size.x && y < size.y) return Pair(entry.element, Vec2f(x, y))
        }
        return null
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val pair = getAt(position)
        if (action == MouseActions.PRESS) focused = pair?.first?.takeIf { it.canFocus }
        pair?.first?.onMouseAction(pair.second, button, action, count)
        return true
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val (element, offset) = getAt(position) ?: return true
        element.onScroll(offset, scrollOffset)
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        super<AbstractLayout>.onMouseMove(position, absolute)
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        super<AbstractLayout>.onMouseEnter(position, absolute)
        return true
    }

    override fun onMouseLeave(): Boolean {
        super<AbstractLayout>.onMouseLeave()
        return true
    }

    /** Keys go to the focused widget first; Tab, Shift+Tab and the arrow keys then move focus (ui/widgets statement 14, ui/controls statement 72). */
    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (focused?.onKey(key, type) == true || type == KeyChangeTypes.RELEASE) return true
        navigate(when (key) {
            KeyCodes.KEY_TAB -> FocusNavigationEvent.Tab(!context.input.isKeyDown(ModifierKeys.SHIFT))
            KeyCodes.KEY_RIGHT -> FocusNavigationEvent.Arrow(FocusDirection.RIGHT)
            KeyCodes.KEY_LEFT -> FocusNavigationEvent.Arrow(FocusDirection.LEFT)
            KeyCodes.KEY_DOWN -> FocusNavigationEvent.Arrow(FocusDirection.DOWN)
            KeyCodes.KEY_UP -> FocusNavigationEvent.Arrow(FocusDirection.UP)
            else -> return true
        })
        return true
    }

    private class FocusNode(val element: Element, override var rect: Rect) : WidgetNode {
        override var visible = true
        override var enabled = element.canFocus
        override var tabOrderGroup = 0
        private var focused = false
        override fun isFocused() = focused
        override fun setFocused(focused: Boolean) { this.focused = focused }
    }

    /** The widgets keyboard navigation may reach, in tab order. */
    protected open fun focusOrder(): List<Placed> = placed.filter { it.visible }

    /** A widget gained focus by keyboard navigation. */
    protected open fun onNavigated(element: Element) = Unit

    private fun navigate(event: FocusNavigationEvent) {
        relayout()
        val screen = WidgetScreen(Rect(0, 0, width, height))
        val nodes = focusOrder().map { FocusNode(it.element, Rect(it.x, it.y, it.element.size.x.toInt(), it.element.size.y.toInt())) }
        screen.children += nodes
        nodes.find { it.element === focused }?.let { screen.changeFocus(FocusPath.Path(screen, FocusPath.Leaf(it))) }
        var path = screen.nextFocusPath(event)
        if (path == null && event is FocusNavigationEvent.Tab) {
            screen.changeFocus(null)
            path = screen.nextFocusPath(event)
        }
        val leaf = path?.leaf() as? FocusNode ?: return
        focus(leaf.element)
        onNavigated(leaf.element)
    }

    fun focus(element: Element?) {
        activeElement?.takeIf { it !== element }?.onMouseLeave()
        activeElement = element
        focused = element
        val entry = placed.find { it.element === element } ?: return
        entry.element.onMouseEnter(Vec2f.EMPTY, layoutOffset + Vec2f(entry.x, entry.y))
    }

    val focusedElement get() = focused

    /** Whether a focused text box takes key input. */
    val typing get() = focused is TextBoxElement || focused is TextInputElement

    override val narrationTitle: String get() = ""

    override fun narratables() = placed.filter { it.visible && it.element.canFocus }.map { NarratableEntry.widget(it.element, it.element === focused, it.element === activeElement) }

    override fun onCharPress(char: Int): Boolean {
        (focused ?: activeElement)?.onCharPress(char)
        return true
    }

    override fun tick() {
        for (entry in placed.toList()) entry.element.tick()
        super.tick()
    }

    private fun reset() {
        for (entry in placed) if (entry.element is AbstractButtonElement) entry.element.onMouseLeave()
        activeElement = null
        focused = null
    }

    override fun onOpen() {
        super.onOpen()
        reset()
        forceSilentApply()
        if (guiRenderer.widgetInput.inputType.isKeyboard) navigate(FocusNavigationEvent.Tab(true))
    }

    override fun onHide() {
        super.onHide()
        reset()
    }

    /** Closes the screen even when Escape is disabled on it. */
    fun close() {
        canPop = true
        val element = guiRenderer.gui.elementOrder.find { it is org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement<*> && it.layout === this } ?: return
        guiRenderer.gui.pop(element)
    }
}
