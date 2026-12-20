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

import org.libreblock.gui.rendering.system.window.CursorShapes

data class Rect(val x: Int, val y: Int, val width: Int, val height: Int) {
    val left get() = x
    val top get() = y
    val right get() = x + width
    val bottom get() = y + height
    val rightEdge get() = x + width - 1
    val bottomEdge get() = y + height - 1

    fun contains(px: Double, py: Double) = px >= x && px < right && py >= y && py < bottom
    fun containsInt(px: Int, py: Int) = px >= x && px < right && py >= y && py < bottom

    fun borderStrip(direction: FocusDirection): Rect = when (direction) {
        FocusDirection.DOWN -> Rect(x, y + height, width, 1)
        FocusDirection.UP -> Rect(x, y - 1, width, 1)
        FocusDirection.RIGHT -> Rect(x + width, y, 1, height)
        FocusDirection.LEFT -> Rect(x - 1, y, 1, height)
    }

    fun opposingEdgeCenter(direction: FocusDirection): Pair<Int, Int> = when (direction) {
        FocusDirection.DOWN -> Pair((left + rightEdge) / 2, top)
        FocusDirection.UP -> Pair((left + rightEdge) / 2, bottomEdge)
        FocusDirection.RIGHT -> Pair(left, (top + bottomEdge) / 2)
        FocusDirection.LEFT -> Pair(rightEdge, (top + bottomEdge) / 2)
    }

    fun directionSideCenter(direction: FocusDirection): Pair<Int, Int> = when (direction) {
        FocusDirection.DOWN -> Pair((left + rightEdge) / 2, bottomEdge)
        FocusDirection.UP -> Pair((left + rightEdge) / 2, top)
        FocusDirection.RIGHT -> Pair(rightEdge, (top + bottomEdge) / 2)
        FocusDirection.LEFT -> Pair(left, (top + bottomEdge) / 2)
    }
}

enum class FocusDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT;

    val opposite get() = when (this) {
        UP -> DOWN
        DOWN -> UP
        LEFT -> RIGHT
        RIGHT -> LEFT
    }

    val isVertical get() = this == UP || this == DOWN
}

sealed interface FocusNavigationEvent {
    data class Tab(val forward: Boolean) : FocusNavigationEvent
    data class Arrow(val direction: FocusDirection, val fromStrip: Rect? = null) : FocusNavigationEvent
    data object Initial : FocusNavigationEvent
}

sealed interface FocusPath {
    val widget: WidgetNode
    fun applyFocus(focused: Boolean)

    data class Leaf(override val widget: WidgetNode) : FocusPath {
        override fun applyFocus(focused: Boolean) {
            widget.setFocused(focused)
        }
    }

    data class Path(override val widget: WidgetContainer, val child: FocusPath) : FocusPath {
        override fun applyFocus(focused: Boolean) {
            if (!focused) {
                child.applyFocus(false)
                widget.focusedChild = null
                widget.setFocused(false)
            } else {
                widget.setFocused(true)
                widget.focusedChild = child.widget
                child.applyFocus(true)
            }
        }
    }

    fun leaf(): WidgetNode = when (this) {
        is Leaf -> widget
        is Path -> child.leaf()
    }
}

interface WidgetNode {
    var rect: Rect
    var visible: Boolean
    var enabled: Boolean
    var tabOrderGroup: Int
    val active get() = visible && enabled
    val canTakeFocus: Boolean get() = true
    val acceptsFocusAfterInteraction: Boolean get() = true
    val capturesTextInput: Boolean get() = false

    fun isFocused(): Boolean
    fun setFocused(focused: Boolean)
    fun currentFocusPath(): FocusPath? = if (isFocused()) FocusPath.Leaf(this) else null
    fun focusBorderRect(): Rect = rect

    fun isMouseOver(mx: Double, my: Double): Boolean = rect.contains(mx, my)
    fun onMousePress(mx: Double, my: Double, button: Int, doubleClick: Boolean = false): Boolean = false
    fun onMouseRelease(mx: Double, my: Double, button: Int): Boolean = false
    fun onMouseDrag(mx: Double, my: Double, button: Int, dx: Double, dy: Double): Boolean = false
    fun onMouseWheel(mx: Double, my: Double, horizontal: Double, vertical: Double): Boolean = false
    fun onKeyPress(event: WidgetKeyEvent): Boolean = false
    fun onKeyRelease(event: WidgetKeyEvent): Boolean = false
    fun onCharTyped(codePoint: Int): Boolean = false
    fun onComposition(text: String, selectionStart: Int = 0, selectionLength: Int = 0): Boolean = false

    fun nextFocusPath(event: FocusNavigationEvent): FocusPath? {
        if (!canTakeFocus || !active || isFocused()) return null
        return FocusPath.Leaf(this)
    }

    fun requestedCursor(mx: Double, my: Double, hovered: Boolean): CursorShapes? = null
}

interface WidgetContainer : WidgetNode {
    val children: List<WidgetNode>
    var focusedChild: WidgetNode?
    var dragging: Boolean

    override val capturesTextInput: Boolean
        get() = focusedChild?.capturesTextInput == true

    override fun currentFocusPath(): FocusPath? {
        val child = focusedChild ?: return null
        val path = child.currentFocusPath() ?: return null
        return FocusPath.Path(this, path)
    }

    override fun focusBorderRect(): Rect = focusedChild?.focusBorderRect() ?: rect

    fun changeFocus(path: FocusPath?) {
        val current = currentFocusPath()
        if (current == path) return
        current?.applyFocus(false)
        path?.applyFocus(true)
    }

    override fun onMousePress(mx: Double, my: Double, button: Int, doubleClick: Boolean): Boolean {
        val child = children.firstOrNull { it.isMouseOver(mx, my) } ?: return false
        if (child.onMousePress(mx, my, button, doubleClick)) {
            if (child.acceptsFocusAfterInteraction) {
                changeFocus(FocusPath.Path(this, child.currentFocusPath() ?: FocusPath.Leaf(child)))
            }
            if (button == WidgetKeys.MOUSE_LEFT) dragging = true
            return true
        }
        return false
    }

    override fun onMouseRelease(mx: Double, my: Double, button: Int): Boolean {
        if (button == WidgetKeys.MOUSE_LEFT && dragging) {
            dragging = false
            return focusedChild?.onMouseRelease(mx, my, button) == true
        }
        return false
    }

    override fun onMouseDrag(mx: Double, my: Double, button: Int, dx: Double, dy: Double): Boolean {
        if (button == WidgetKeys.MOUSE_LEFT && dragging) {
            return focusedChild?.onMouseDrag(mx, my, button, dx, dy) == true
        }
        return false
    }

    override fun onMouseWheel(mx: Double, my: Double, horizontal: Double, vertical: Double): Boolean {
        val child = children.firstOrNull { it.isMouseOver(mx, my) } ?: return false
        return child.onMouseWheel(mx, my, horizontal, vertical)
    }

    override fun onKeyPress(event: WidgetKeyEvent): Boolean = focusedChild?.onKeyPress(event) == true
    override fun onKeyRelease(event: WidgetKeyEvent): Boolean = focusedChild?.onKeyRelease(event) == true
    override fun onCharTyped(codePoint: Int): Boolean = focusedChild?.onCharTyped(codePoint) == true
    override fun onComposition(text: String, selectionStart: Int, selectionLength: Int): Boolean =
        focusedChild?.onComposition(text, selectionStart, selectionLength) == true

    override fun nextFocusPath(event: FocusNavigationEvent): FocusPath? {
        focusedChild?.nextFocusPath(event)?.let { return FocusPath.Path(this, it) }
        return when (event) {
            is FocusNavigationEvent.Tab -> nextTabFocusPath(event)
            is FocusNavigationEvent.Initial -> nextTabFocusPath(FocusNavigationEvent.Tab(true))
            is FocusNavigationEvent.Arrow -> nextArrowFocusPath(event)
        }
    }

    fun nextTabFocusPath(event: FocusNavigationEvent.Tab): FocusPath? {
        val ordered = children.sortedBy { it.tabOrderGroup }
        val current = focusedChild
        val startIdx = if (current == null) {
            if (event.forward) 0 else ordered.lastIndex
        } else {
            val idx = ordered.indexOf(current)
            if (event.forward) idx + 1 else idx - 1
        }
        val step = if (event.forward) 1 else -1
        var i = startIdx
        while (i in ordered.indices) {
            val path = ordered[i].nextFocusPath(event)
            if (path != null) return FocusPath.Path(this, path)
            i += step
        }
        return null
    }

    fun nextArrowFocusPath(event: FocusNavigationEvent.Arrow): FocusPath? {
        val d = event.direction
        val current = focusedChild
        val strip = if (current != null) {
            current.focusBorderRect().borderStrip(d)
        } else {
            event.fromStrip ?: rect.borderStrip(d.opposite)
        }
        val others = children.filter { it !== current }
        val primary = others.filter { candidateQualifies(it.rect, strip, d) }.sortedWith(compareBy(arrowComparator(d)) { it.rect })
        val subEvent = FocusNavigationEvent.Arrow(d, strip)
        for (c in primary) {
            val path = c.nextFocusPath(subEvent)
            if (path != null) return FocusPath.Path(this, path)
        }
        val (rx, ry) = strip.directionSideCenter(d)
        val fallback = others.filter { fallbackQualifies(it.rect, rx, ry, d) }.sortedBy { fallbackDistance(it.rect, rx, ry, d) }
        for (c in fallback) {
            val path = c.nextFocusPath(subEvent)
            if (path != null) return FocusPath.Path(this, path)
        }
        return null
    }

    companion object {
        internal fun candidateQualifies(c: Rect, f: Rect, d: FocusDirection): Boolean {
            if (d.isVertical) {
                if (c.left > f.rightEdge || c.rightEdge < f.left) return false
            } else {
                if (c.top > f.bottomEdge || c.bottomEdge < f.top) return false
            }
            return when (d) {
                FocusDirection.DOWN -> c.top > f.top || (c.top == f.top && c.bottomEdge > f.bottomEdge)
                FocusDirection.UP -> c.bottomEdge < f.bottomEdge || (c.bottomEdge == f.bottomEdge && c.top < f.top)
                FocusDirection.RIGHT -> c.left > f.left || (c.left == f.left && c.rightEdge > f.rightEdge)
                FocusDirection.LEFT -> c.rightEdge < f.rightEdge || (c.rightEdge == f.rightEdge && c.left < f.left)
            }
        }

        internal fun arrowComparator(d: FocusDirection): Comparator<Rect> = Comparator { ra, rb ->
            val primary = when (d) {
                FocusDirection.DOWN -> ra.top.compareTo(rb.top)
                FocusDirection.UP -> rb.bottomEdge.compareTo(ra.bottomEdge)
                FocusDirection.RIGHT -> ra.left.compareTo(rb.left)
                FocusDirection.LEFT -> rb.rightEdge.compareTo(ra.rightEdge)
            }
            if (primary != 0) primary else if (d.isVertical) ra.left.compareTo(rb.left) else ra.top.compareTo(rb.top)
        }

        /** Squared distance from the strip's far side centre ([rx], [ry]) to the facing edge centre of [c]. */
        internal fun fallbackDistance(c: Rect, rx: Int, ry: Int, d: FocusDirection): Long {
            val (cx, cy) = c.opposingEdgeCenter(d)
            val dx = (cx - rx).toLong()
            val dy = (cy - ry).toLong()
            return dx * dx + dy * dy
        }

        internal fun fallbackQualifies(c: Rect, rx: Int, ry: Int, d: FocusDirection): Boolean {
            val (cx, cy) = c.opposingEdgeCenter(d)
            return when (d) {
                FocusDirection.DOWN -> cy > ry
                FocusDirection.UP -> cy < ry
                FocusDirection.RIGHT -> cx > rx
                FocusDirection.LEFT -> cx < rx
            }
        }
    }
}

open class WidgetScreen(
    override var rect: Rect = Rect(0, 0, 400, 300),
    var shouldCloseOnEsc: Boolean = true,
    var onCloseScreen: () -> Unit = {},
) : WidgetContainer {
    override val children: MutableList<WidgetNode> = mutableListOf()
    override var focusedChild: WidgetNode? = null
    override var dragging: Boolean = false
    override var visible: Boolean = true
    override var enabled: Boolean = true
    override var tabOrderGroup: Int = 0
    private var focused = false

    override fun isFocused() = focused
    override fun setFocused(focused: Boolean) { this.focused = focused }
    override fun isMouseOver(mx: Double, my: Double) = true

    fun applyInitialFocus(inputType: InputType) {
        if (!inputType.isKeyboard) {
            changeFocus(null)
            return
        }
        val path = nextFocusPath(FocusNavigationEvent.Tab(true))
        if (path != null) changeFocus(path)
    }

    override fun onKeyPress(event: WidgetKeyEvent): Boolean {
        if (event.physical == WidgetKeys.SC_ESCAPE && shouldCloseOnEsc) {
            onCloseScreen()
            return true
        }
        if (focusedChild?.onKeyPress(event) == true) return true
        val nav: FocusNavigationEvent = when (event.layout) {
            WidgetKeys.KC_TAB -> FocusNavigationEvent.Tab(!event.shift)
            WidgetKeys.KC_RIGHT -> FocusNavigationEvent.Arrow(FocusDirection.RIGHT)
            WidgetKeys.KC_LEFT -> FocusNavigationEvent.Arrow(FocusDirection.LEFT)
            WidgetKeys.KC_DOWN -> FocusNavigationEvent.Arrow(FocusDirection.DOWN)
            WidgetKeys.KC_UP -> FocusNavigationEvent.Arrow(FocusDirection.UP)
            else -> return false
        }
        var path = nextFocusPath(nav)
        if (path == null && nav is FocusNavigationEvent.Tab) {
            changeFocus(null)
            path = nextFocusPath(nav)
        }
        if (path != null) changeFocus(path)
        return false
    }
}
