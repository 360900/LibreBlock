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

package org.libreblock.gui.rendering.gui.gui

import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.FocusPath
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.WidgetNode
import org.libreblock.gui.rendering.gui.widgets.WidgetScreen

/** A focus navigation node for an [element] at [rect], carrying the screen's own [target] for it. */
class ElementFocusNode<T>(val target: T, val element: Element, override var rect: Rect) : WidgetNode {
    override var visible = true
    override var enabled = element.canFocus
    override var tabOrderGroup = 0
    private var focused = false

    override fun isFocused() = focused
    override fun setFocused(focused: Boolean) {
        this.focused = focused
    }
}

/**
 * Moves keyboard focus over [nodes] in [screenRect] for [event], focusing the selected node's target through [focus] and telling its
 * element about the navigation. When an arrow finds no target and the current element drops focus on arrow exit, focus is dropped instead.
 * Returns the element navigation focused, or null when focus stayed or was dropped.
 */
fun <T> navigateFocus(
    screenRect: Rect,
    nodes: List<ElementFocusNode<T>>,
    current: T?,
    currentElement: Element?,
    event: FocusNavigationEvent,
    focus: (T?) -> Unit,
): Element? {
    val screen = WidgetScreen(screenRect)
    screen.children += nodes
    nodes.find { it.target === current }?.let { screen.changeFocus(FocusPath.Path(screen, FocusPath.Leaf(it))) }
    var path = screen.nextFocusPath(event)
    if (path == null && event is FocusNavigationEvent.Tab) {
        screen.changeFocus(null)
        path = screen.nextFocusPath(event)
    }
    val leaf = path?.leaf() as? ElementFocusNode<*> ?: run {
        if (event is FocusNavigationEvent.Arrow && currentElement?.dropsFocusOnArrowExit == true) focus(null)
        return null
    }
    @Suppress("UNCHECKED_CAST")
    val node = leaf as ElementFocusNode<T>
    focus(node.target)
    node.element.onFocusNavigation(event)
    return node.element
}
