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

package org.libreblock.gui.rendering.gui.widgets

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.system.window.CursorShapes
import kotlin.math.max
import kotlin.math.min

class ScrollArea(
    var x: Int,
    var y: Int,
    var width: Int,
    var height: Int,
    var contentHeight: Int = 0,
    var step: Double = 10.0,
    var barX: Int = x + width - BAR_WIDTH,
    var barWidth: Int = BAR_WIDTH,
    var minHandle: Int = MIN_HANDLE,
    var fixedHandle: Int? = null,
    var disabledHandle: Boolean = false,
) {
    var amount = 0.0
        set(value) {
            field = value.coerceIn(0.0, maxScroll.toDouble())
        }
    var dragging = false
        private set

    val maxScroll get() = max(0, contentHeight - height)
    val canScroll get() = maxScroll > 0

    val handleHeight get() = fixedHandle ?: (height.toLong() * height / max(1, contentHeight)).toInt().coerceIn(minHandle, max(height - 8, MIN_HANDLE))

    val handleTop get() = if (maxScroll == 0) y else max(y, y + amount.toInt() * (height - handleHeight) / maxScroll)

    fun isOverBar(mouseX: Double, mouseY: Double) = mouseX >= barX && mouseX <= barX + barWidth && mouseY >= y && mouseY < y + height

    fun wheel(vertical: Double): Boolean {
        amount -= vertical * step
        return canScroll
    }

    fun press(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != WidgetKeys.MOUSE_LEFT || !canScroll || !isOverBar(mouseX, mouseY)) return false
        dragging = true
        return true
    }

    fun drag(mouseY: Double, dy: Double): Boolean {
        if (!dragging) return false
        amount = when {
            mouseY < y -> 0.0
            mouseY > y + height -> maxScroll.toDouble()
            else -> amount + dy * max(1, maxScroll) / max(1, height - handleHeight)
        }
        return true
    }

    fun release() {
        dragging = false
    }

    /** Physical Up or Down on a non-editing text area */
    fun key(physical: Int): Boolean {
        val before = amount
        when (physical) {
            WidgetKeys.SC_UP -> amount -= step
            WidgetKeys.SC_DOWN -> amount += step
            else -> return false
        }
        return amount != before
    }

    fun cursor(mouseX: Double, mouseY: Double): CursorShapes? = CursorRequestTracker.scrollBarCursor(isOverBar(mouseX, mouseY), canScroll, dragging, disabledHandle)

    companion object {
        const val BAR_WIDTH = 6
        const val MIN_HANDLE = 32
        val SCROLLER = minecraft("widget/scroller")
        val SCROLLER_BACKGROUND = minecraft("widget/scroller_background")
    }
}

class SelectionList(
    override var rect: Rect,
    val entryHeights: List<Int>,
    var rowWidth: Int = ROW_WIDTH,
    val defaultEntryHeight: Int = entryHeights.firstOrNull() ?: 0,
    val selectable: Boolean = true,
    var inputType: () -> InputType = { InputType.MOUSE },
) : WidgetContainer {
    override var visible = true
    override var enabled = true
    override var tabOrderGroup = 0
    override var dragging = false
    private var focused = false
    val scroll = ScrollArea(rect.x, rect.y, rect.width, rect.height, entryHeights.sum() + 2 * PADDING, (defaultEntryHeight / 2).toDouble(), rowLeft + rowWidth + 8)

    val rowLeft get() = rect.x + rect.width / 2 - rowWidth / 2
    val entries: List<Entry> = entryHeights.indices.map { Entry(it) }
    override val children: List<WidgetNode> get() = entries
    override var focusedChild: WidgetNode? = null
    var selected: Int? = null
        private set

    fun entryTop(index: Int) = rect.y + PADDING - scroll.amount.toInt() + entryHeights.subList(0, index).sum()
    fun entryBottom(index: Int) = entryTop(index) + entryHeights[index]
    fun entryAt(mouseX: Int, mouseY: Int) = entries.indexOfFirst { it.rect.containsInt(mouseX, mouseY) }.takeIf { it >= 0 && mouseY >= rect.y && mouseY < rect.bottom }
    fun isEntryDrawn(index: Int) = entryBottom(index) >= rect.y && entryTop(index) <= rect.bottom

    override fun isFocused() = focused
    override fun setFocused(focused: Boolean) {
        this.focused = focused
    }

    fun select(index: Int?, inputType: InputType = this.inputType()) {
        selected = index
        if (index == null) return
        reveal({ entryTop(index) }, { entryBottom(index) }, rect.y, rect.bottom, inputType.isKeyboard) { scroll.amount += it }
    }

    override fun nextFocusPath(event: FocusNavigationEvent): FocusPath? {
        if (!active || entries.isEmpty() || !selectable) return null
        val current = (focusedChild as? Entry)?.index
        if (current == null) {
            val index = selected ?: entered(event, entries.size)
            return FocusPath.Path(this, FocusPath.Leaf(entries[index]))
        }
        val next = when (event) {
            is FocusNavigationEvent.Arrow -> when (event.direction) {
                FocusDirection.UP -> current - 1
                FocusDirection.DOWN -> current + 1
                else -> -1
            }
            else -> -1
        }
        if (next in entries.indices) return FocusPath.Path(this, FocusPath.Leaf(entries[next]))
        if (event is FocusNavigationEvent.Arrow) {
            FocusPath.Path(this, FocusPath.Leaf(entries[current])).applyFocus(false)
            select(null)
        }
        return null
    }

    override fun onMousePress(mx: Double, my: Double, button: Int, doubleClick: Boolean): Boolean {
        if (scroll.press(mx, my, button)) return true
        if (button != WidgetKeys.MOUSE_LEFT) return false
        val index = entryAt(mx.toInt(), my.toInt()) ?: return false
        changeFocus(FocusPath.Path(this, FocusPath.Leaf(entries[index])))
        return true
    }

    override fun onMouseDrag(mx: Double, my: Double, button: Int, dx: Double, dy: Double) = scroll.drag(my, dy)

    override fun onMouseRelease(mx: Double, my: Double, button: Int): Boolean {
        scroll.release()
        return false
    }

    override fun onMouseWheel(mx: Double, my: Double, horizontal: Double, vertical: Double) = scroll.wheel(vertical)

    /** Outer outline colour of an entry, the inner rectangle inset by 1 is filled black */
    fun outline(index: Int, hoveredIndex: Int?, inputType: InputType): Int? = when {
        !selectable -> null
        index == selected -> if (focused) 0xFFFFFFFF.toInt() else OUTLINE_GREY
        index == hoveredIndex && inputType == InputType.MOUSE -> OUTLINE_GREY
        else -> null
    }

    inner class Entry(val index: Int) : WidgetNode {
        override var rect: Rect
            get() = Rect(rowLeft, entryTop(index), rowWidth, entryHeights[index])
            set(_) = Unit
        override var visible = true
        override var enabled = true
        override var tabOrderGroup = 0
        private var focused = false
        override fun isFocused() = focused
        override fun setFocused(focused: Boolean) {
            this.focused = focused
            if (focused) select(index)
        }
    }

    companion object {
        const val ROW_WIDTH = 220
        const val OPTIONS_ROW_WIDTH = 310
        const val PADDING = 2
        const val OUTLINE_GREY = 0xFF808080.toInt()
        const val OPTIONS_ROW_HEIGHT = 25
        val BACKGROUND = minecraft("textures/gui/menu_list_background.png")
        val INWORLD_BACKGROUND = minecraft("textures/gui/inworld_menu_list_background.png")

        fun optionsWidgetX(screenWidth: Int, column: Int) = screenWidth / 2 - 155 + 160 * column

        /** The entry a list of [count] entries with no selection picks when [event] gives it focus: the last for upward and backward moves, else the first. */
        fun entered(event: FocusNavigationEvent, count: Int) = when (event) {
            is FocusNavigationEvent.Tab -> if (event.forward) 0 else count - 1
            is FocusNavigationEvent.Arrow -> if (event.direction == FocusDirection.UP) count - 1 else 0
            FocusNavigationEvent.Initial -> 0
        }

        /**
         * Scrolls a selected entry into a list from [listTop] to [listBottom] when [keyboard] or when its content box, inset [PADDING], is cut off:
         * first by the gap above it, then by the gap below it. [top] and [bottom] give the entry's edges at the current scroll; [scrollBy] scrolls by
         * that many pixels and clamps.
         */
        fun reveal(top: () -> Int, bottom: () -> Int, listTop: Int, listBottom: Int, keyboard: Boolean, scrollBy: (Int) -> Unit) {
            if (!keyboard && top() + PADDING >= listTop && bottom() - PADDING <= listBottom) return
            val above = top() - listTop - PADDING
            if (above < 0) scrollBy(above)
            val below = listBottom - bottom() - PADDING
            if (below < 0) scrollBy(-below)
        }
    }
}

object ScrollableLayout {
    const val STEP = 10
    const val BAR_SPACING = 4
    const val FOCUS_MARGIN = 10

    fun width(contentWidth: Int, bothSides: Boolean = true) = contentWidth + (if (bothSides) 2 else 1) * (ScrollArea.BAR_WIDTH + BAR_SPACING)

    /** Scroll change that brings a newly keyboard-focused child inside the box */
    fun focusScroll(childTop: Int, childBottom: Int, boxTop: Int, boxBottom: Int) = when {
        childTop < boxTop -> childTop - boxTop - FOCUS_MARGIN
        childBottom > boxBottom -> childBottom - boxBottom + FOCUS_MARGIN
        else -> 0
    }
}

class TabBar(
    val count: Int,
    val isActive: (Int) -> Boolean = { true },
    private val playClick: () -> Unit = {},
    private val onSelect: (Int) -> Unit = {},
) {
    var current = 0
        private set

    fun select(index: Int, sound: Boolean) {
        if (index == current) return
        current = index
        if (sound) playClick()
        onSelect(index)
    }

    fun click(index: Int) {
        if (isActive(index)) select(index, true)
    }

    fun onKey(event: WidgetKeyEvent): Boolean {
        if (!event.control) return false
        if (event.physical == WidgetKeys.SC_TAB) {
            val step = if (event.shift) -1 else 1
            var index = current
            repeat(count) {
                index = Math.floorMod(index + step, count)
                if (isActive(index)) {
                    select(index, true)
                    return true
                }
            }
            return false
        }
        val digit = WidgetKeys.tabDigitIndex(event.physical) ?: return false
        select(min(digit, count - 1), true)
        return true
    }

    companion object {
        const val HEIGHT = 24
        const val MAX_WIDTH = 400
        const val MARGIN = 14
        val HEADER_SEPARATOR = minecraft("textures/gui/header_separator.png")
        val MENU_BACKGROUND = minecraft("textures/gui/menu_background.png")

        private fun even(value: Int) = value + (value and 1)

        /** Tab width and the x of every tab */
        fun layout(screenWidth: Int, count: Int): Pair<Int, List<Int>> {
            val tabsWidth = min(MAX_WIDTH, screenWidth) - 2 * MARGIN
            val width = even(tabsWidth / count)
            val start = even((screenWidth - tabsWidth) / 2)
            return Pair(width, List(count) { start + it * width })
        }

        fun sprite(selected: Boolean, highlighted: Boolean) = minecraft("widget/" + (if (selected) "tab_selected" else "tab") + if (highlighted) "_highlighted" else "")

        /** Underline rectangle of a selected tab */
        fun underline(x: Int, y: Int, width: Int, height: Int, textWidth: Int): Rect {
            val w = min(textWidth, width - 4)
            return Rect(x + (width - w) / 2, y + height - 2, w, 1)
        }

        fun underlineColor(active: Boolean) = if (active) 0xFFFFFFFF.toInt() else 0xFFA0A0A0.toInt()

        fun labelTop(y: Int, selected: Boolean) = if (selected) y else y + 3
    }
}

object ItemTabBounce {
    const val TICKS = 15

    fun scale(remaining: Float) = 1.0f + 0.1f * kotlin.math.sin(remaining / TICKS * Math.PI).toFloat()
}
