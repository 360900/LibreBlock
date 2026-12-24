/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.BarScrolled
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenRelayout
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.SelectionList
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import kotlin.math.max

/** The hover tooltip of the world creation widgets, rebuilt on [refresh]. */
private class Tip(private val guiRenderer: GUIRenderer, private val element: Element, private val text: () -> ChatComponent?) {
    private var popper: TextPopper? = null
    private var at: Pair<Vec2f, Vec2f>? = null

    fun show(position: Vec2f, absolute: Vec2f) {
        at = Pair(position, absolute)
        hide()
        val text = text() ?: return
        popper = TextPopper(guiRenderer, absolute, text, widget = Popper.widget(element, position, absolute)).apply { show() }
    }

    /** Follows the current text; a hovered widget's tooltip stays at the pointer. */
    fun refresh() {
        val (position, absolute) = at ?: return
        val mouse = if (guiRenderer.widgetInput.inputType.isKeyboard) absolute else guiRenderer.currentMousePosition
        show(position + (mouse - absolute), mouse)
    }

    fun leave() {
        at = null
        hide()
    }

    private fun hide() {
        popper?.let { guiRenderer.popper -= it }
        popper = null
    }
}

/** A button whose label and tooltip follow the creation state (spec ui/world-create statement 11); Shift while pressing is passed on. */
class TipButton(guiRenderer: GUIRenderer, width: Int, tooltip: () -> ChatComponent? = { null }, private val press: (Boolean) -> Unit) : ButtonElement(guiRenderer, "", onSubmit = {}) {
    private val tip = Tip(guiRenderer, this, tooltip)

    /** Replaces the whole narration, for the switch grid buttons (ui/narration 55 (d)). */
    var narration: ((NarrationOutput, Boolean) -> Unit)? = null

    init {
        size = Vec2f(width, ScreenSpec.BUTTON_HEIGHT)
        onSubmit = { press(false) }
        previousStep = { press(true) }
        tooltipNarration = { tooltip()?.plain }
    }

    override fun narrate(output: NarrationOutput, focused: Boolean) = narration?.invoke(output, focused) ?: super.narrate(output, focused)

    fun update(text: ChatComponent, active: Boolean) {
        if (textElement.chatComponent.message != text.message) textElement.text = text
        disabled = !active
        tip.refresh()
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        tip.show(position, absolute)
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        tip.leave()
        return super.onMouseLeave()
    }

    override fun onClose() = tip.leave()
}

class TipTextBox(guiRenderer: GUIRenderer, value: String, maxLength: Int, width: Int, tooltip: () -> ChatComponent? = { null }, placeholder: String = "", hint: ChatComponent? = null, onChange: (String) -> Unit) : TextBoxElement(guiRenderer, value, placeholder, maxLength, hint = hint) {
    private val tip = Tip(guiRenderer, this, tooltip)

    init {
        size = Vec2f(width, ScreenSpec.BUTTON_HEIGHT)
        onChangeCallback = { onChange(this.value) }
        tooltipNarration = { tooltip()?.plain }
    }

    fun refresh() = tip.refresh()

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        tip.show(position, absolute)
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        tip.leave()
        return super.onMouseLeave()
    }

    override fun onClose() = tip.leave()
}

/**
 * A list of selectable rows (ui/widgets statements 73 to 76) [rowWidth] wide, centred in its rectangle. [draw] gets the canvas, the row index and
 * its content corner and width; [height] gives a row's height.
 */
class RowList(guiRenderer: GUIRenderer, var rowWidth: Int, private val count: () -> Int, private val height: (Int) -> Int, private val draw: (HudCanvas, Int, Int, Int, Int) -> Unit, private val rowTitle: ((NarrationOutput, Int) -> String?)? = null) : Element(guiRenderer), BarScrolled, NarratableWidget {
    private var pointer: Vec2f? = null
    private var amount = 0.0
        set(value) {
            field = value.coerceIn(0.0, maxScroll.toDouble())
            pointer?.let { hovered = rowAt(it.x.toInt(), it.y.toInt()) }
            cacheUpToDate = false
        }
    var scroll: Int
        get() = amount.toInt()
        set(value) {
            amount = value.toDouble()
        }
    override val bar = ListScrollBar(guiRenderer, ::area) { amount = it }
    private fun area() = ScrollArea(0, 0, size.x.toInt(), size.y.toInt(), content, barX = rowLeft + rowWidth + 8).also { it.amount = amount }
    override var size: Vec2f
        get() = super.size
        set(value) {
            val resized = value != super.size
            super.size = value
            if (resized) amount = ScreenRelayout.resize(amount, 0, value.y.toInt(), List(count(), height), selected) // the selected row stays in view
            forceSilentApply()
        }
    var selected: Int? = null
        set(value) {
            field = value
            cacheUpToDate = false
        }
    var onSelect: (Int?) -> Unit = {}
    var onPick: ((Int) -> Unit)? = null
    private var focused = false
    private var hovered: Int? = null
    override val canFocus get() = count() > 0
    override val narratable get() = true
    override val dropsFocusOnArrowExit get() = true

    override fun narrate(output: NarrationOutput, focused: Boolean) {
        val hover = hovered?.takeIf { !guiRenderer.widgetInput.inputType.isKeyboard }
        val index = WidgetNarration.narratedRow(output.trigger, hover, selected) ?: return
        val title = rowTitle?.invoke(output, index) ?: return
        WidgetNarration.selectionList(output, title, index, count(), focused)
    }

    val rowLeft get() = size.x.toInt() / 2 - rowWidth / 2
    fun top(index: Int) = 2 - scroll + (0 until index).sumOf(height)
    private val content get() = (0 until count()).sumOf(height) + 4
    private val maxScroll get() = max(0, content - size.y.toInt())

    fun rowAt(x: Int, y: Int): Int? {
        if (x < rowLeft || x >= rowLeft + rowWidth) return null
        return (0 until count()).firstOrNull { y >= top(it) && y < top(it) + height(it) }
    }

    /** Selects the row at [index]; with [reveal] it is scrolled into view when [keyboard] or its content box is cut off. */
    fun select(index: Int?, reveal: Boolean = false, keyboard: Boolean = true) {
        selected = index
        if (index != null && reveal) reveal(index, keyboard)
        onSelect(index)
    }

    private fun reveal(index: Int, keyboard: Boolean) = SelectionList.reveal({ top(index) }, { top(index) + height(index) }, 0, size.y.toInt(), keyboard) { amount += it }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val width = size.x.toInt()
        val height = size.y.toInt()
        val canvas = HudCanvas(guiRenderer, offset, consumer.scissor(offset.x, offset.y, offset.x + width, offset.y + height), options)
        ScreenBackground.tile(canvas, LanguageSettingsMenu.LIST, 0, 0, width, height, ScreenSpec.MENU_TILE, 0, -(scroll % ScreenSpec.MENU_TILE))
        for (index in 0 until count()) {
            val top = top(index)
            val rowHeight = height(index)
            if (top + rowHeight < 0 || top > height) continue
            val outline = when {
                index == selected -> if (focused) HudCanvas.WHITE else GREY
                index == hovered && !guiRenderer.widgetInput.inputType.isKeyboard -> GREY
                else -> null
            }
            if (outline != null) {
                canvas.fill(rowLeft, top, rowLeft + rowWidth, top + rowHeight, outline)
                canvas.fill(rowLeft + 1, top + 1, rowLeft + rowWidth - 1, top + rowHeight - 1, BLACK)
            }
            draw(canvas, index, rowLeft + 2, top + 2, rowWidth - 4)
        }
        bar.draw(canvas)
    }

    /** Clamps the scroll again: the rows or the size may have changed. */
    override fun forceSilentApply() {
        amount = amount.coerceIn(0.0, maxScroll.toDouble())
        cacheUpToDate = false
    }

    /** A left click focuses and selects the row, scrolling it into view when cut off; other buttons do nothing. */
    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return true
        if (bar.press(position, button)) return true
        val row = rowAt(position.x.toInt(), position.y.toInt()) ?: return false
        select(row, true, guiRenderer.widgetInput.inputType.isKeyboard)
        onPick?.invoke(row)
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        pointer = position
        bar.move(position)
        val row = rowAt(position.x.toInt(), position.y.toInt())
        if (row != hovered) {
            hovered = row
            cacheUpToDate = false
        }
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = onMouseMove(position, absolute)

    override fun onMouseLeave(): Boolean {
        pointer = null
        bar.leave()
        hovered = null
        cacheUpToDate = false
        return true
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (count() > 0) amount -= scrollOffset.y * (height(0) / 2)
        return true
    }

    override fun onFocusChange(focused: Boolean) {
        this.focused = focused
        cacheUpToDate = false
    }

    /** Entering with no selection picks the first row, or the last when moving up or back; a kept selection is scrolled into view. */
    override fun onFocusNavigation(event: FocusNavigationEvent) {
        selected?.let { return reveal(it, true) }
        if (count() == 0) return
        select(SelectionList.entered(event, count()), true)
    }

    /** Up and Down select the neighbouring row; past either end and on Left or Right the selection drops and the screen moves focus on. */
    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE) return false
        val next = when (key) {
            KeyCodes.KEY_DOWN -> (selected ?: -1) + 1
            KeyCodes.KEY_UP -> (selected ?: count()) - 1
            KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> -1
            KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER, KeyCodes.KEY_SPACE -> {
                val pick = onPick ?: return false
                pick(selected ?: return false)
                return true
            }
            else -> return false
        }
        if (next !in 0 until count()) {
            select(null)
            return false
        }
        select(next, true)
        return true
    }

    companion object {
        const val GREY = 0xFF808080.toInt()
        const val BLACK = 0xFF000000.toInt()
    }
}
