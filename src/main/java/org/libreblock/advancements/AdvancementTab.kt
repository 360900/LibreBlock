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

package org.libreblock.advancements

import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.math.floor

class AdvancementWidget(val node: AdvancementNode) {
    var parent: AdvancementWidget? = null
    val x = floor(node.x * 28.0f).toInt()
    val y = floor(node.y * 27.0f).toInt()
    val children: MutableList<AdvancementWidget> = mutableListOf()
    val display = node.advancement.display!!

    fun visible(progress: AdvancementProgress?) = !display.hidden || progress?.done == true
}

/** One advancements screen tab: widgets, bounds, scrolling and hover fade (spec ui/advancements-stats statements 13 to 24). */
class AdvancementTab(val index: Int, val root: AdvancementNode) {
    val widgets: MutableMap<ResourceLocation, AdvancementWidget> = LinkedHashMap()
    val rootWidget: AdvancementWidget
    var minX = Int.MAX_VALUE
    var maxX = Int.MIN_VALUE
    var minY = Int.MAX_VALUE
    var maxY = Int.MIN_VALUE
    var scrollX = 0.0
    var scrollY = 0.0
    var centered = false
    var fade = 0.0f
        private set
    var hovered: AdvancementWidget? = null
        private set

    val display get() = root.advancement.display!!

    init {
        rootWidget = add(root)!!
    }

    fun add(node: AdvancementNode): AdvancementWidget? {
        if (node.advancement.display == null) return null
        val widget = AdvancementWidget(node)
        widgets[node.id] = widget
        minX = minOf(minX, widget.x)
        maxX = maxOf(maxX, widget.x + 28)
        minY = minOf(minY, widget.y)
        maxY = maxOf(maxY, widget.y + 27)
        return widget
    }

    /** Attaches every widget to its nearest displayed ancestor, which can come later in the tree order; one whose ancestor has no widget in this tab stays detached. */
    fun link() {
        for (widget in widgets.values) {
            var ancestor = widget.node.parent
            while (ancestor != null && ancestor.advancement.display == null) ancestor = ancestor.parent
            val parent = ancestor?.let { widgets[it.id] } ?: continue
            widget.parent = parent
            parent.children += widget
        }
    }

    fun copyView(other: AdvancementTab) {
        scrollX = other.scrollX
        scrollY = other.scrollY
        minX = other.minX
        minY = other.minY
        maxX = other.maxX
        maxY = other.maxY
        centered = other.centered
    }

    fun center() {
        if (centered) return
        scrollX = (117 - (maxX + minX) / 2).toDouble()
        scrollY = (56 - (maxY + minY) / 2).toDouble()
        centered = true
    }

    val horizontal get() = maxX - minX > WIDTH
    val vertical get() = maxY - minY > HEIGHT

    /** Bounds that would make the scroll clamp's lower limit exceed 0 (statement 18) are a protocol error. */
    fun checkBounds() {
        check(!(horizontal && maxX < WIDTH) && !(vertical && maxY < HEIGHT)) { "Invalid advancement tab bounds for $root: x $minX..$maxX, y $minY..$maxY" }
    }

    fun scroll(dx: Double, dy: Double) {
        if (horizontal) scrollX = (scrollX + dx).coerceIn(-(maxX - WIDTH).toDouble(), 0.0)
        if (vertical) scrollY = (scrollY + dy).coerceIn(-(maxY - HEIGHT).toDouble(), 0.0)
    }

    fun wheel(x: Double, y: Double) = scroll(-x * 16.0, y * 16.0)

    /** The cursor while dragging (statement 17), or null for no request. */
    val cursor: Cursor? get() = when {
        horizontal && vertical -> Cursor.RESIZE_ALL
        horizontal -> Cursor.RESIZE_HORIZONTAL
        vertical -> Cursor.RESIZE_VERTICAL
        else -> null
    }

    val sx get() = floor(scrollX).toInt()
    val sy get() = floor(scrollY).toInt()

    /** Per client tick hover test and fade (statements 23 and 24), with the pointer relative to the viewport. */
    fun tick(rx: Int, ry: Int, progress: (AdvancementNode) -> AdvancementProgress?) {
        val sx = sx
        val sy = sy
        val hovered = if (rx in 1 until WIDTH && ry in 1 until HEIGHT) widgets.values.firstOrNull {
            it.visible(progress(it.node)) && rx >= sx + it.x && rx <= sx + it.x + 26 && ry >= sy + it.y && ry <= sy + it.y + 26
        } else null
        if (hovered != null) {
            fade = (fade + 0.06f).coerceIn(0.0f, 0.3f)
        } else {
            fade = (fade - 0.12f).coerceIn(0.0f, 1.0f)
        }
        this.hovered = hovered
    }

    val fadeAlpha get() = floor(fade * 255.0f).toInt()

    enum class Cursor { RESIZE_ALL, RESIZE_HORIZONTAL, RESIZE_VERTICAL }

    /** A filled rectangle from (x0, y0) inclusive to (x1, y1) exclusive. */
    data class Fill(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /** A tab button around the window (statement 13). */
    data class Box(val x: Int, val y: Int, val width: Int, val height: Int, val iconX: Int, val iconY: Int, val sprite: String) {
        fun contains(mx: Float, my: Float) = mx > x && mx < x + width && my > y && my < y + height
    }

    companion object {
        const val WIDTH = 234
        const val HEIGHT = 113
        const val MAX_TABS = 26
        const val WINDOW_WIDTH = 252
        const val WINDOW_HEIGHT = 140

        fun windowLeft(guiWidth: Int) = (guiWidth - WINDOW_WIDTH) / 2
        fun windowTop(guiHeight: Int) = (guiHeight - WINDOW_HEIGHT) / 2

        fun box(index: Int, wl: Int, wt: Int, selected: Boolean): Box {
            val (k, max) = when {
                index < 8 -> Pair(index, 8)
                index < 16 -> Pair(index - 8, 8)
                index < 21 -> Pair(index - 16, 5)
                else -> Pair(index - 21, 5)
            }
            val position = when (k) {
                0 -> 0
                max - 1 -> 2
                else -> 1
            }
            val suffix = if (selected) "_selected" else ""
            return when {
                index < 8 -> Box(wl + 32 * k, wt - 28, 28, 32, 6, 9, "advancements/tab_above_${HORIZONTAL[position]}$suffix")
                index < 16 -> Box(wl + 32 * k, wt + 136, 28, 32, 6, 6, "advancements/tab_below_${HORIZONTAL[position]}$suffix")
                index < 21 -> Box(wl - 28, wt + 28 * k, 32, 28, 10, 5, "advancements/tab_left_${VERTICAL[position]}$suffix")
                else -> Box(wl + 248, wt + 28 * k, 32, 28, 6, 5, "advancements/tab_right_${VERTICAL[position]}$suffix")
            }
        }

        private val HORIZONTAL = arrayOf("left", "middle", "right")
        private val VERTICAL = arrayOf("top", "middle", "bottom")

        /** Builds the tabs of [tree], keeping the view of [previous] tabs of the same root (statement 9). */
        fun build(tree: AdvancementTree, previous: List<AdvancementTab>): List<AdvancementTab> {
            val tabs: MutableList<AdvancementTab> = mutableListOf()
            val byRoot: MutableMap<ResourceLocation, AdvancementTab> = HashMap()
            for (root in tree.roots) {
                if (root.advancement.display?.background == null || tabs.size >= MAX_TABS) continue
                val tab = AdvancementTab(tabs.size, root)
                previous.find { it.root.id == root.id }?.let { tab.copyView(it) }
                tabs += tab
                byRoot[root.id] = tab
            }
            for (node in tree.nodes.values) {
                if (node.parent == null) continue
                byRoot[node.root.id]?.add(node)
            }
            for (tab in tabs) {
                tab.link()
                tab.center()
            }
            return tabs
        }

        fun horizontal(a: Int, b: Int, y: Int) = Fill(minOf(a, b), y, maxOf(a, b) + 1, y + 1)

        fun vertical(x: Int, a: Int, b: Int): Fill? = when {
            a == b -> Fill(x, a, x + 1, a + 1)
            kotlin.math.abs(a - b) == 1 -> null
            else -> Fill(x, minOf(a, b) + 1, x + 1, maxOf(a, b))
        }

        /** Connection from a widget at (x, y) to its parent at (px, py), scrolled by (sx, sy) (statement 21). */
        fun lines(px: Int, py: Int, x: Int, y: Int, sx: Int, sy: Int, outline: Boolean): List<Fill> {
            val dx0 = sx + px + 13
            val mx0 = sx + px + 30
            val dy0 = sy + py + 13
            val cx0 = sx + x + 13
            val cy0 = sy + y + 13
            if (!outline) return listOfNotNull(horizontal(mx0, dx0, dy0), horizontal(cx0, mx0, cy0), vertical(mx0, cy0, dy0))
            return listOfNotNull(
                horizontal(mx0, dx0, dy0 - 1), horizontal(mx0 + 1, dx0, dy0), horizontal(mx0, dx0, dy0 + 1),
                horizontal(cx0, mx0 - 1, cy0 - 1), horizontal(cx0, mx0 - 1, cy0), horizontal(cx0, mx0 - 1, cy0 + 1),
                vertical(mx0 - 1, cy0, dy0), vertical(mx0 + 1, cy0, dy0),
            )
        }

        /** Top-left corners of the background tiles inside the viewport (statement 19). */
        fun tiles(sx: Int, sy: Int): List<Pair<Int, Int>> {
            val left = sx % 16
            val top = sy % 16
            return (-1..15).flatMap { tx -> (-1..8).map { ty -> Pair(left + 16 * tx, top + 16 * ty) } }
        }
    }
}
