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
import org.junit.jupiter.api.Test
import kotlin.test.*

class ScrollListTabsTest {

    private fun list() = SelectionList(Rect(0, 32, 300, 100), List(20) { 24 })

    private class Leaf(override var rect: Rect) : WidgetNode {
        override var visible = true
        override var enabled = true
        override var tabOrderGroup = 0
        private var focused = false
        override fun isFocused() = focused
        override fun setFocused(focused: Boolean) {
            this.focused = focused
        }
    }

    @Test
    fun `list geometry`() {
        val list = list()
        assertEquals(484, list.scroll.contentHeight)
        assertEquals(384, list.scroll.maxScroll)
        assertEquals(34, list.entryTop(0))
        assertEquals(Pair(40, 260), Pair(list.rowLeft, list.rowLeft + list.rowWidth))
        assertEquals(Pair(268, 274), Pair(list.scroll.barX, list.scroll.barX + list.scroll.barWidth))
        assertEquals(12.0, list.scroll.step)
        assertTrue(list.isEntryDrawn(3))
        assertFalse(list.isEntryDrawn(5))
    }

    @Test
    fun `wheel and handle`() {
        val list = list()
        assertTrue(list.onMouseWheel(100.0, 50.0, 0.0, -1.0))
        assertEquals(12.0, list.scroll.amount)
        assertEquals(22, list.entryTop(0))
        assertEquals(32, list.scroll.handleHeight)
        assertEquals(34, list.scroll.handleTop)
        list.scroll.amount = 384.0
        assertEquals(100, list.scroll.handleTop)
        assertEquals(132, list.scroll.handleTop + list.scroll.handleHeight)
        list.scroll.amount = 1000.0
        assertEquals(384.0, list.scroll.amount)

        val short = SelectionList(Rect(0, 32, 300, 100), List(2) { 24 })
        assertFalse(short.onMouseWheel(100.0, 50.0, 0.0, -1.0))
        assertEquals(0.0, short.scroll.amount)
        assertEquals(32, short.scroll.handleTop)
    }

    @Test
    fun `dragging the bar`() {
        val list = list()
        assertTrue(list.onMousePress(270.0, 50.0, WidgetKeys.MOUSE_LEFT))
        assertEquals(CursorShapes.VERTICAL_RESIZE, list.scroll.cursor(270.0, 50.0))
        list.onMouseDrag(270.0, 60.0, WidgetKeys.MOUSE_LEFT, 0.0, 10.0)
        assertEquals(10.0 * 384 / 68, list.scroll.amount, 1e-9)
        list.onMouseDrag(270.0, 20.0, WidgetKeys.MOUSE_LEFT, 0.0, -40.0)
        assertEquals(0.0, list.scroll.amount)
        list.onMouseDrag(270.0, 200.0, WidgetKeys.MOUSE_LEFT, 0.0, 180.0)
        assertEquals(384.0, list.scroll.amount)
        list.onMouseRelease(270.0, 200.0, WidgetKeys.MOUSE_LEFT)
        assertFalse(list.scroll.dragging)
        assertEquals(CursorShapes.HAND, list.scroll.cursor(270.0, 50.0))
        assertNull(list.scroll.cursor(200.0, 50.0))
    }

    @Test
    fun `selecting scrolls into view`() {
        val list = list()
        list.select(5, InputType.KEYBOARD_ARROW)
        assertEquals(48.0, list.scroll.amount)
        assertEquals(106, list.entryTop(5))

        val mouse = list()
        mouse.select(2, InputType.MOUSE)
        assertEquals(0.0, mouse.scroll.amount)
        mouse.select(4, InputType.MOUSE)
        assertEquals(24.0, mouse.scroll.amount)
        mouse.select(0, InputType.MOUSE)
        assertEquals(0.0, mouse.scroll.amount)
    }

    @Test
    fun `clicking selects without passing the wheel`() {
        val list = list()
        assertTrue(list.onMousePress(100.0, 60.0, WidgetKeys.MOUSE_LEFT))
        assertEquals(1, list.selected)
        assertTrue(list.isFocused())
        assertEquals(0xFFFFFFFF.toInt(), list.outline(1, null, InputType.MOUSE))
        assertEquals(SelectionList.OUTLINE_GREY, list.outline(2, 2, InputType.MOUSE))
        assertNull(list.outline(2, 2, InputType.KEYBOARD_TAB))
    }

    @Test
    fun `keyboard navigation in lists`() {
        val list = list()
        val below = Leaf(Rect(0, 140, 100, 20))
        val screen = WidgetScreen(Rect(0, 0, 400, 300))
        screen.children += listOf(list, below)
        screen.changeFocus(FocusPath.Path(screen, FocusPath.Path(list, FocusPath.Leaf(list.entries[19]))))
        assertEquals(19, list.selected)
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_UP, WidgetKeys.KC_UP))
        assertEquals(18, list.selected)
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_DOWN, WidgetKeys.KC_DOWN))
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_DOWN, WidgetKeys.KC_DOWN))
        assertNull(list.selected)
        assertFalse(list.isFocused())
        assertTrue(below.isFocused())
        assertEquals(null, list.outline(19, null, InputType.MOUSE))

        val a = Leaf(Rect(0, 0, 10, 10))
        val tab = list()
        val tabScreen = WidgetScreen()
        tabScreen.children += listOf(a, tab)
        tabScreen.changeFocus(FocusPath.Path(tabScreen, FocusPath.Leaf(a)))
        tabScreen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB))
        assertEquals(0, tab.selected)
        assertTrue(tab.entries[0].isFocused())
        tabScreen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB))
        assertTrue(a.isFocused())
        assertEquals(0, tab.selected)
        assertEquals(SelectionList.OUTLINE_GREY, tab.outline(0, null, InputType.KEYBOARD_TAB))

        val back = list()
        val backScreen = WidgetScreen()
        val b = Leaf(Rect(0, 0, 10, 10))
        backScreen.children += listOf(b, back)
        backScreen.changeFocus(FocusPath.Path(backScreen, FocusPath.Leaf(b)))
        backScreen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB, WidgetKeys.MOD_SHIFT))
        assertEquals(19, back.selected)

        val empty = SelectionList(Rect(0, 32, 300, 100), emptyList())
        assertNull(empty.nextFocusPath(FocusNavigationEvent.Tab(true)))
    }

    @Test
    fun `scrollable layout and options rows`() {
        assertEquals(220, ScrollableLayout.width(200))
        assertEquals(210, ScrollableLayout.width(200, bothSides = false))
        assertEquals(-20, ScrollableLayout.focusScroll(20, 40, 30, 100))
        assertEquals(20, ScrollableLayout.focusScroll(90, 110, 30, 100))
        assertEquals(0, ScrollableLayout.focusScroll(40, 60, 30, 100))
        assertEquals(58, SelectionList.optionsWidgetX(427, 0))
        assertEquals(218, SelectionList.optionsWidgetX(427, 1))
    }

    @Test
    fun `text area arrow keys`() {
        val area = ScrollArea(0, 0, 100, 40, contentHeight = 98, step = 9.0)
        assertFalse(area.key(WidgetKeys.SC_UP))
        assertTrue(area.key(WidgetKeys.SC_DOWN))
        assertEquals(9.0, area.amount)
        assertEquals(32, area.handleHeight)
        val fixed = ScrollArea(0, 0, 12, 100, contentHeight = 50, fixedHandle = 15, disabledHandle = true)
        assertEquals(15, fixed.handleHeight)
        assertEquals(CursorShapes.NOT_ALLOWED, fixed.cursor(9.0, 10.0))
    }

    @Test
    fun `menu tab bar layout`() {
        assertEquals(Pair(124, listOf(28, 152, 276)), TabBar.layout(427, 3))
        assertEquals(Pair(90, listOf(14, 104, 194)), TabBar.layout(300, 3))
        assertEquals(Pair(68, 14), TabBar.layout(300, 4).let { Pair(it.first, it.second.first()) })
        assertEquals(Pair(92, 14), TabBar.layout(305, 3).let { Pair(it.first, it.second.first()) })
        assertEquals(minecraft("widget/tab_selected_highlighted"), TabBar.sprite(selected = true, highlighted = true))
        assertEquals(minecraft("widget/tab"), TabBar.sprite(selected = false, highlighted = false))
        assertEquals(Rect(70, 22, 40, 1), TabBar.underline(28, 0, 124, 24, 40))
        assertEquals(120, TabBar.underline(28, 0, 124, 24, 200).width)
    }

    @Test
    fun `tab bar shortcuts`() {
        var clicks = 0
        val bar = TabBar(3, playClick = { clicks++ })
        bar.select(1, false)
        assertTrue(bar.onKey(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB, WidgetKeys.MOD_CTRL)))
        assertEquals(2, bar.current)
        assertEquals(1, clicks)
        bar.select(0, false)
        bar.onKey(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB, WidgetKeys.MOD_CTRL or WidgetKeys.MOD_SHIFT))
        assertEquals(2, bar.current)
        assertFalse(bar.onKey(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB)))

        val five = TabBar(5, playClick = { clicks++ })
        five.onKey(WidgetKeyEvent(WidgetKeys.SC_0, 0, WidgetKeys.MOD_CTRL))
        assertEquals(4, five.current)
        five.onKey(WidgetKeyEvent(WidgetKeys.SC_KP_1 + 1, 0, WidgetKeys.MOD_CTRL))
        assertEquals(1, five.current)

        val skip = TabBar(3, isActive = { it != 1 })
        skip.onKey(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB, WidgetKeys.MOD_CTRL))
        assertEquals(2, skip.current)
        skip.click(1)
        assertEquals(2, skip.current)
        assertFalse(TabBar(2, isActive = { false }).onKey(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB, WidgetKeys.MOD_CTRL)))
    }

    @Test
    fun `item tab bounce`() {
        assertEquals(1.0f, ItemTabBounce.scale(0.0f))
        assertEquals(1.1f, ItemTabBounce.scale(7.5f), 1e-6f)
    }
}
