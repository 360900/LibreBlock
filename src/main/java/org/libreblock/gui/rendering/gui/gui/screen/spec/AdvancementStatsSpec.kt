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

import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.floor

/** Advancements window and statistics screen geometry and value formats (spec ui/screens statements 73 to 85). */
object AdvancementStatsSpec {
    const val WINDOW_WIDTH = 252
    const val WINDOW_HEIGHT = 140
    const val INSIDE_WIDTH = 234
    const val INSIDE_HEIGHT = 113
    const val TITLE_COLOR = 0xFF404040.toInt()
    const val WHEEL = 16
    const val FADE_IN = 0.06f
    const val FADE_MAX = 0.3f
    const val FADE_OUT = 0.12f
    const val MAX_TABS = 26

    fun window(width: Int, height: Int) = Point((width - WINDOW_WIDTH) / 2, (height - WINDOW_HEIGHT) / 2)
    fun inside(window: Point) = Point(window.x + 9, window.y + 18)
    fun title(window: Point) = Point(window.x + 8, window.y + 6)
    fun emptyText(window: Point) = Point(window.x + 126, window.y + 70)
    fun sadLabel(window: Point) = Point(window.x + 126, window.y + 122)

    enum class Side(val max: Int, val width: Int, val height: Int, val positions: List<String>) {
        ABOVE(8, 28, 32, listOf("left", "middle", "right")),
        BELOW(8, 28, 32, listOf("left", "middle", "right")),
        LEFT(5, 32, 28, listOf("top", "middle", "bottom")),
        RIGHT(5, 32, 28, listOf("top", "middle", "bottom")),
    }

    data class Tab(val side: Side, val k: Int, val x: Int, val y: Int, val icon: Point) {
        fun sprite(selected: Boolean): String {
            val position = when (k) {
                0 -> side.positions[0]
                side.max - 1 -> side.positions[2]
                else -> side.positions[1]
            }
            return "advancements/tab_${side.name.lowercase()}_$position" + if (selected) "_selected" else ""
        }
    }

    /** Tab rectangle of root [index] (statement 74), null past index 25. */
    fun tab(index: Int, window: Point): Tab? {
        val (side, k) = when (index) {
            in 0..7 -> Side.ABOVE to index
            in 8..15 -> Side.BELOW to index - 8
            in 16..20 -> Side.LEFT to index - 16
            in 21..25 -> Side.RIGHT to index - 21
            else -> return null
        }
        val (x, y, icon) = when (side) {
            Side.ABOVE -> Triple(window.x + 32 * k, window.y - 28, Point(6, 9))
            Side.BELOW -> Triple(window.x + 32 * k, window.y + 136, Point(6, 6))
            Side.LEFT -> Triple(window.x - 28, window.y + 28 * k, Point(10, 5))
            Side.RIGHT -> Triple(window.x + 248, window.y + 28 * k, Point(6, 5))
        }
        return Tab(side, k, x, y, Point(x + icon.x, y + icon.y))
    }

    fun widget(column: Float, row: Float) = Point(floor(column * 28).toInt(), floor(row * 27).toInt())

    data class Bounds(val minX: Int, val maxX: Int, val minY: Int, val maxY: Int)

    fun bounds(widgets: List<Point>) = Bounds(widgets.minOf { it.x }, widgets.maxOf { it.x + 28 }, widgets.minOf { it.y }, widgets.maxOf { it.y + 27 })

    fun initialScroll(bounds: Bounds) = Pair(117 - (bounds.maxX + bounds.minX) / 2, 56 - (bounds.maxY + bounds.minY) / 2)

    /** Scrolls one axis (statement 76): only when the bounds exceed the inside, clamped; invalid bounds are a packet error. */
    fun scroll(current: Double, delta: Double, min: Int, max: Int, inside: Int): Double {
        if (max - min <= inside) return current
        val low = -(max - inside).toDouble()
        require(low <= 0.0) { "Invalid advancement tab bounds $min..$max" }
        return (current + delta).coerceIn(low, 0.0)
    }

    /** Background tile origins (statement 77): fx rem 16 with the dividend's sign. */
    fun tileOrigin(scroll: Int) = scroll % 16

    fun fade(fade: Float, hovered: Boolean) = if (hovered) minOf(fade + FADE_IN, FADE_MAX) else maxOf(fade - FADE_OUT, 0.0f)
    fun fadeAlpha(fade: Float) = floor(fade * 255).toInt()

    fun frameSprite(type: String, done: Boolean) = "advancements/${type}_frame_" + if (done) "obtained" else "unobtained"

    /** Hover panel sizes (statement 79). */
    fun preferredWidth(titleWidth: Int, progressWidth: Int) = 29 + maxOf(titleWidth, 80) + progressWidth
    fun panelWidth(preferred: Int, widestDescription: Int) = maxOf(preferred, widestDescription) + 8
    fun titleBarHeight(titleLines: Int) = 9 * titleLines + 17
    fun opensLeft(windowLeft: Int, fx: Int, x: Int, panelWidth: Int, width: Int) = windowLeft + fx + x + panelWidth + 26 >= width
    fun barFill(fraction: Float, panelWidth: Int) = floor(fraction * panelWidth).toInt()

    const val TAB_BAR_HEIGHT = 24
    const val STATS_ROW_WIDTH = 280
    const val GENERAL_ROW = 14
    const val ITEMS_ROW = 22
    const val MOBS_ROW = 36
    const val ODD_ROW = 0xFFBABABA.toInt()

    /** Menu tab bar (statement 81): left edge and width of each of [count] tabs. */
    fun tabBar(width: Int, count: Int = 3): Pair<Int, Int> {
        val total = minOf(400, width) - 28
        return Pair(ScreenSpec.ceilEven((width - total) / 2.0f), ScreenSpec.ceilEven(total / count.toFloat()))
    }

    fun statsListHeight(height: Int) = height - TAB_BAR_HEIGHT - ScreenSpec.FOOTER
    fun statsRowLeft(width: Int) = width / 2 - STATS_ROW_WIDTH / 2
    fun itemColumnRight(contentLeft: Int, column: Int) = contentLeft + 75 + 40 * column
    fun itemHeader(contentLeft: Int, column: Int) = contentLeft + 57 + 40 * column
    fun sortMark(contentLeft: Int, column: Int) = contentLeft + 39 + 40 * column
    fun rowColor(row: Int) = if (row % 2 == 0) HudCanvas.WHITE else ODD_ROW

    private fun twoDecimals(value: Double) = BigDecimal(value).setScale(2, RoundingMode.HALF_EVEN).toPlainString()

    fun distance(centimeters: Int): String {
        val meters = centimeters / 100.0
        val kilometers = meters / 1000.0
        return when {
            kilometers > 0.5 -> twoDecimals(kilometers) + " km"
            meters > 0.5 -> twoDecimals(meters) + " m"
            else -> "$centimeters cm"
        }
    }

    fun time(ticks: Int): String {
        val seconds = ticks / 20.0
        val minutes = seconds / 60.0
        val hours = minutes / 60.0
        val days = hours / 24.0
        val years = days / 365.0
        return when {
            years > 0.5 -> twoDecimals(years) + " y"
            days > 0.5 -> twoDecimals(days) + " d"
            hours > 0.5 -> twoDecimals(hours) + " h"
            minutes > 0.5 -> twoDecimals(minutes) + " min"
            else -> "$seconds s"
        }
    }

    fun damage(value: Int) = twoDecimals(value * 0.1)
    fun default(value: Int): String = String.format(Locale.US, "%,d", value)
}
