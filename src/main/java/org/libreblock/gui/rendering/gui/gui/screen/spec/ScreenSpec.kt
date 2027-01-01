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

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.physics.VanillaMath
import java.time.LocalDate
import java.time.Month
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Pure layout and timing values of the non-container screens (spec ui/screens). */
object ScreenSpec {
    data class Point(val x: Int, val y: Int)
    data class Rect(val x: Int, val y: Int, val width: Int, val height: Int) {
        val right get() = x + width
        val bottom get() = y + height
    }

    const val HEADER = 33
    const val FOOTER = 33
    const val CONTENT_MARGIN = 30
    const val MENU_TILE = 32
    const val BUTTON_WIDTH = 150
    const val BUTTON_HEIGHT = 20
    const val IN_GAME_TOP = 0xC0101010.toInt()
    const val IN_GAME_BOTTOM = 0xD0101010.toInt()
    const val DEATH_TOP = 0x60500000
    const val DEATH_BOTTOM = 0xA0803030.toInt()
    const val WARNING_COLOR = 0xFFDF5050.toInt()
    const val FONT_HEIGHT = 9

    /** Frame alignment on x (statement 2). */
    fun alignX(available: Int, child: Int, alignment: Float = 0.5f) = ((available - child) * alignment).toInt()

    /** The left edge of a child centred in a header, content or footer area: one wider than the screen starts at its left edge. */
    fun frameX(available: Int, child: Int) = max(alignX(available, child), 0)

    /** The left edge of a child centred in a vertical stack that is at least [stack] wide and itself centred in its area. */
    fun stackX(available: Int, stack: Int, child: Int): Int {
        val width = max(stack, child)
        return frameX(available, width) + alignX(width, child)
    }

    /** Frame alignment on y, rounded half up (statement 2). */
    fun alignY(available: Int, child: Int, alignment: Float = 0.5f) = floor((available - child) * alignment + 0.5f).toInt()

    /** Smallest even integer not below [value]. */
    fun ceilEven(value: Float): Int {
        val ceil = ceil(value).toInt()
        return if (ceil % 2 == 0) ceil else ceil + 1
    }

    /** Header-and-footer layout (statement 3). */
    class HeaderFooter(val width: Int, val height: Int, val header: Int = HEADER, val footer: Int = FOOTER) {
        fun headerY(childHeight: Int) = alignY(header, childHeight)
        fun footerY(childHeight: Int) = height - footer + alignY(footer, childHeight)
        fun centerX(childWidth: Int) = frameX(width, childWidth)
        fun contentTop(contentHeight: Int) = min(header + CONTENT_MARGIN, height - footer - contentHeight)
        val titleY get() = headerY(FONT_HEIGHT)
        val footerButtonY get() = footerY(BUTTON_HEIGHT)
        val contentHeight get() = height - header - footer
    }

    /** Linear interpolation of 0xAARRGGBB [top] to [bottom] at [fraction], each channel truncated. */
    fun mix(top: Int, bottom: Int, fraction: Float): Int {
        var color = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            val a = top ushr shift and 0xFF
            val b = bottom ushr shift and 0xFF
            color = color or ((a + (b - a) * fraction).toInt().coerceIn(0, 255) shl shift)
        }
        return color
    }

    /** Centred text at (x, y): its left edge (statement 20 preamble). */
    fun centeredLeft(x: Int, textWidth: Int) = x - textWidth / 2

    /** Whether Escape with the debug key held opens the menu-less pause screen (statement 8). */
    fun pauseShowsMenu(reallyPausable: Boolean, debugKeyHeld: Boolean) = !(reallyPausable && debugKeyHeld)

    object Title {
        const val LOGO_WIDTH = 256
        const val LOGO_Y = 30
        const val LOGO_SCALE = 3
        const val LOGO_ICON = 17
        const val LOGO_GAP = 3
        const val LOGO_CAP = 7
        const val LOGO_BUTTON_GAP = 34
        const val LOGO_OUTLINE = 0xFF10201E.toInt()
        const val TITLE_TEXT = "LibreBlock"
        const val FADE_MS = 2000L
        const val SPLASH_COLOR = 0xFFFFFF00.toInt()
        const val SPLASH_ANGLE = -20.0f
        const val SPLASH_Y = 69.0f
        const val SPLASH_MAX_PULSE = 1.8f
        const val SPLASH_MARGIN = 2.0f
        const val ICON_SIZE = 20
        const val SMALL_ICON = 15
        const val REMOVED_SPLASH_HASH = 125780783

        data class Buttons(val first: Point, val second: Point, val realms: Point?, val iconsY: Int, val icons: List<Int>, val options: Point, val quit: Point)
        data class BrandLogo(val icon: Rect, val text: Point, val scale: Int, val right: Int, val baseline: Int)

        fun top(height: Int) = height / 4 + 48

        /** Title screen widget corners (statements 13 to 16). */
        fun buttons(width: Int, height: Int, demo: Boolean = false): Buttons {
            val t = top(height)
            val x = width / 2 - 100
            val r = if (demo) t + 24 else t + 48
            return Buttons(
                Point(x, t), Point(x, t + 24), if (demo) null else Point(x, t + 48),
                r + 24, listOf(width / 2 - 22, width / 2 + 2),
                Point(x, r + 48), Point(width / 2 + 2, r + 48),
            )
        }

        fun logo(width: Int) = Point(width / 2 - 128, LOGO_Y)

        /**
         * LibreBlock's pixel cube icon and wordmark, both at [LOGO_SCALE] GUI pixels per pixel, centred on x. The icon's bottom row and the
         * wordmark's cap baseline share one line [LOGO_BUTTON_GAP] above the first button row. [textWidth] is the scaled wordmark width.
         */
        fun brandLogo(width: Int, height: Int, textWidth: Int): BrandLogo {
            val icon = LOGO_ICON * LOGO_SCALE
            val gap = LOGO_GAP * LOGO_SCALE
            val x = (width - icon - gap - textWidth) / 2
            val baseline = top(height) - LOGO_BUTTON_GAP
            return BrandLogo(Rect(x, baseline - icon, icon, icon), Point(x + icon + gap, baseline - LOGO_CAP * LOGO_SCALE), LOGO_SCALE, x + icon + gap + textWidth, baseline)
        }

        fun splashAnchorX(width: Int) = width / 2.0f + 123.0f

        /** Bounds (left, top, right, bottom) around the anchor of a splash [textWidth] wide, 8 high plus its shadow, rotated and at full pulse. */
        fun splashBounds(textWidth: Int): FloatArray {
            val scale = splashScale(0L, textWidth)
            val radians = SPLASH_ANGLE * PI.toFloat() / 180.0f
            val cos = cos(radians)
            val sin = sin(radians)
            val bounds = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
            for (x in floatArrayOf(-textWidth / 2.0f, textWidth / 2.0f)) for (y in floatArrayOf(-8.0f, 1.0f)) {
                val gx = scale * (x * cos - y * sin)
                val gy = scale * (x * sin + y * cos)
                bounds[0] = min(bounds[0], gx); bounds[1] = min(bounds[1], gy)
                bounds[2] = maxOf(bounds[2], gx); bounds[3] = maxOf(bounds[3], gy)
            }
            return bounds
        }

        /**
         * The splash anchor: the splash's bounds start at the wordmark's right edge with the middle of its left end on the baseline. A splash
         * too wide for that sits against the right screen margin with its top edge on the line through the wordmark's lower-right corner,
         * below-right of the glyphs. Either way it is pulled in to stay on screen and above the buttons.
         */
        fun splashAnchor(width: Int, height: Int, logo: BrandLogo, textWidth: Int): Pair<Float, Float> {
            val (minX, minY, maxX, maxY) = splashBounds(textWidth).toList()
            val scale = splashScale(0L, textWidth)
            val radians = -SPLASH_ANGLE * PI.toFloat() / 180.0f
            val cos = cos(radians)
            val sin = sin(radians)
            val limit = width - SPLASH_MARGIN - maxX
            var x = logo.right - minX
            var y = logo.baseline - scale * (sin * textWidth / 2.0f - 3.5f * cos)
            if (x > limit) {
                x = limit
                y = logo.baseline + (8.0f * scale - sin * (x - logo.right)) / cos
            }
            return Pair(x.coerceAtLeast(SPLASH_MARGIN - minX), min(y, top(height) - SPLASH_MARGIN - maxY).coerceAtLeast(SPLASH_MARGIN - minY))
        }

        fun version(height: Int) = Point(2, height - 10)
        fun copyright(width: Int, height: Int, textWidth: Int) = Point(width - textWidth - 2, height - 10)

        /** Splash scale with the game's sine table (spec ui/title-loading statement 9). */
        fun splashScale(millis: Long, textWidth: Int): Float {
            val pulse = abs(VanillaMath.sin((millis % 1000L) / 1000.0f * (PI * 2.0).toFloat()) * 0.1f)
            return (SPLASH_MAX_PULSE - pulse) * 100.0f / (textWidth + 32)
        }

        fun fade(elapsed: Long) = (elapsed / FADE_MS.toFloat()).coerceIn(0.0f, 1.0f)

        /** Widget alpha of the fading title screen (statement 18). */
        fun widgetAlpha(elapsed: Long) = ((fade(elapsed) - 0.5f) * 2.0f).coerceIn(0.0f, 1.0f)

        fun splashLines(text: String) = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it.hashCode() != REMOVED_SPLASH_HASH }.toList()

        /** The splash text (statement 20), null without lines; the date and username lines are LibreBlock's own. */
        fun splash(date: LocalDate, lines: List<String>, user: String?, random: Random): String? {
            fun text(key: String, vararg data: Any?) = IntegratedLanguage.ownText(key, *data).message
            when {
                date.month == Month.DECEMBER && date.dayOfMonth == 24 -> return text("splash.holidays")
                date.month == Month.JANUARY && date.dayOfMonth == 1 -> return text("splash.new_year")
                date.month == Month.OCTOBER && date.dayOfMonth == 31 -> return text("splash.halloween")
            }
            if (lines.isEmpty()) return null
            if (user != null && random.nextInt(lines.size) == 42) return text("splash.player_here", user.uppercase())
            return lines[random.nextInt(lines.size)]
        }
    }

    /** A grid cell (statement 2): [span] columns from [column], padded. */
    data class Cell(
        val row: Int, val column: Int, val width: Int, val height: Int,
        val span: Int = 1, val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0,
    )

    class Grid(cells: List<Cell>) {
        val columns: IntArray
        val rows: IntArray
        val positions: List<Point>

        init {
            val columnCount = cells.maxOf { it.column + it.span }
            val rowCount = cells.maxOf { it.row + 1 }
            columns = IntArray(columnCount)
            rows = IntArray(rowCount)
            for (cell in cells) {
                rows[cell.row] = maxOf(rows[cell.row], cell.height + cell.top + cell.bottom)
                if (cell.span == 1) columns[cell.column] = maxOf(columns[cell.column], cell.width + cell.left + cell.right)
            }
            for (cell in cells) {
                if (cell.span == 1) continue
                val total = (cell.column until cell.column + cell.span).sumOf { columns[it] }
                val missing = cell.width + cell.left + cell.right - total
                if (missing > 0) columns[cell.column + cell.span - 1] += missing
            }
            positions = cells.map { cell ->
                val x = (0 until cell.column).sumOf { columns[it] }
                val y = (0 until cell.row).sumOf { rows[it] }
                val width = (cell.column until cell.column + cell.span).sumOf { columns[it] }
                Point(
                    x + cell.left + alignX(width - cell.left - cell.right, cell.width),
                    y + cell.top + alignY(rows[cell.row] - cell.top - cell.bottom, cell.height),
                )
            }
        }

        val width get() = columns.sum()
        val height get() = rows.sum()
    }

    object Pause {
        const val GRID_WIDTH = 212
        const val TITLE_MENU_Y = 40
        const val TITLE_PLAIN_Y = 10
        const val ICON_ROW_WIDTH = 68

        enum class Row { BACK, ADVANCEMENTS, ICONS, CUSTOM, OPTIONS, DISCONNECT }

        data class Layout(val origin: Point, val height: Int, val widgets: Map<Row, List<Point>>) {
            /** The three icon button corners of the icon row. */
            val icons get() = widgets[Row.ICONS]!!.first().let { start -> List(3) { Point(start.x + 24 * it, start.y) } }
        }

        /** Pause menu grid (statement 22). */
        fun layout(width: Int, height: Int, custom: Boolean, world: Boolean): Layout {
            val cells = ArrayList<Pair<Row, Cell>>()
            var row = 0
            fun wide(kind: Row, top: Int = 4, cellWidth: Int = 204, cellHeight: Int = 20) = cells.add(kind to Cell(row++, 0, cellWidth, cellHeight, 2, 4, top, 4, 0))
            fun pair(kind: Row) {
                cells += kind to Cell(row, 0, 98, 20, 1, 4, 4, 4, 0)
                cells += kind to Cell(row++, 1, 98, 20, 1, 4, 4, 4, 0)
            }
            wide(Row.BACK, top = 50)
            pair(Row.ADVANCEMENTS)
            wide(Row.ICONS, cellWidth = ICON_ROW_WIDTH)
            if (custom) wide(Row.CUSTOM)
            if (world) pair(Row.OPTIONS)
            wide(Row.DISCONNECT)
            val grid = Grid(cells.map { it.second })
            val origin = Point(alignX(width, grid.width), alignX(height, grid.height, 0.25f))
            val widgets = LinkedHashMap<Row, MutableList<Point>>()
            for ((index, entry) in cells.withIndex()) {
                val position = grid.positions[index]
                widgets.getOrPut(entry.first) { ArrayList() } += Point(origin.x + position.x, origin.y + position.y)
            }
            return Layout(origin, grid.height, widgets)
        }
    }

    object Death {
        const val TITLE_Y = 60
        const val CAUSE_Y = 85
        const val SCORE_Y = 100
        const val BUTTON_DELAY = 20

        /** GUI x of the centre of the scale-2 death title (statement 24). */
        fun titleCenter(width: Int) = 2 * (width / 2 / 2)
        fun respawn(width: Int, height: Int) = Point(width / 2 - 100, height / 4 + 72)
        fun titleScreen(width: Int, height: Int) = Point(width / 2 - 100, height / 4 + 96)
    }

    object Confirm {
        const val SPACING = 8
        const val MAX_LINES = 15
        const val BUTTON_GAP = 4
        const val BUTTON_TOP = 16

        /** Vertical stack of a confirmation screen (statement 27): title y, message y, button y. */
        fun layout(width: Int, height: Int, messageLines: Int): Triple<Int, Int, Point> {
            val lines = min(messageLines, MAX_LINES)
            val total = FONT_HEIGHT + SPACING + lines * FONT_HEIGHT + SPACING + BUTTON_TOP + BUTTON_HEIGHT
            val top = alignX(height, total)
            val message = top + FONT_HEIGHT + SPACING
            val buttons = message + lines * FONT_HEIGHT + SPACING + BUTTON_TOP
            return Triple(top, message, Point(alignX(width, 2 * BUTTON_WIDTH + BUTTON_GAP), buttons))
        }
    }

    object Connect {
        fun status(height: Int) = height / 2 - 50
        fun cancel(width: Int, height: Int) = Point(width / 2 - 100, height / 4 + 132)
        const val NARRATION_MS = 2000L
    }

    object Disconnected {
        const val TITLE_PADDING = 10
        const val BUTTON_PADDING = 2
        const val BUTTON_WIDTH = 200
    }

    object Terrain {
        const val BAR_WIDTH = 200
        const val BAR_COLOR = 0xFF00FF00.toInt()
        const val SMOOTHING = 0.2f
        const val TIMEOUT_MS = 30_000L
        const val NEW_WORLD_MS = 500L

        /** Top-left corner of the chunk status map of radius [radius] (statement 30). */
        fun map(width: Int, height: Int, radius: Int) = Point(width / 2 - (2 * radius + 1), height / 2 - (2 * radius + 1))
        fun textTop(height: Int, radius: Int?) = if (radius == null) height / 2 - 50 else height / 2 - 2 * radius - 27
        fun bar(width: Int, textTop: Int) = Point(width / 2 - 100, textTop + 12)
        fun barFill(smoothed: Float) = (smoothed * BAR_WIDTH).roundToInt()
        fun smooth(smoothed: Float, progress: Float) = smoothed + (progress - smoothed) * SMOOTHING

        val STATUS_COLORS = mapOf(
            "empty" to 0x545454, "structure_starts" to 0x999999, "structure_references" to 0x5F6191, "noise_biomes" to 0x80B252,
            "biomes" to 0x226622, "terrain" to 0x303572, "features" to 0x21C600, "initialize_light" to 0xCCCCCC,
            "light" to 0xFFE0A0, "spawn" to 0xF26060, "full" to 0xFFFFFF,
        )

        fun statusColor(status: String?) = (0xFF shl 24) or (STATUS_COLORS[status] ?: 0x000000)

        /** Readiness check of the terrain screen (statement 32). */
        fun ready(chunksLoadStarted: Boolean, sinceLoadStart: Long, outsideBuildHeight: Boolean, spectator: Boolean, dead: Boolean, cameraSectionVisible: Boolean): Boolean {
            if (!chunksLoadStarted) return false
            return sinceLoadStart >= TIMEOUT_MS || outsideBuildHeight || spectator || dead || cameraSectionVisible
        }
    }

    object Overlay {
        const val RED = 0xFFEF323D.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val FADE_IN_MS = 500.0f
        const val RETENTION = 0.85f

        data class Logo(val left: Point, val right: Point, val halfWidth: Int, val height: Int)

        /** Resource loading logo halves (statement 33). */
        fun logo(width: Int, height: Int): Logo {
            val l = min(width * 0.75f, height.toFloat()) * 0.25f
            val halfHeight = (l * 0.5f).toInt()
            val halfWidth = (2.0f * l).toInt()
            val y = (height * 0.5f).toInt() - halfHeight
            val center = (width * 0.5f).toInt()
            return Logo(Point(center - halfWidth, y), Point(center, y), halfWidth, l.toInt())
        }

        /** Centered LibreBlock cube icon slot on the loading screen. */
        fun icon(width: Int, height: Int): Rect {
            val size = (min(width * 0.75f, height.toFloat()) * 0.25f).toInt()
            return Rect((width - size) / 2, (height - size) / 2, size, size)
        }

        /** Progress bar outline rectangle: left, top, right, bottom. */
        fun bar(width: Int, height: Int): Rect {
            val halfWidth = logo(width, height).halfWidth
            val y = (height * 0.8325f).toInt()
            return Rect(width / 2 - halfWidth, y - 5, 2 * halfWidth, 10)
        }

        fun barFill(bar: Rect, progress: Float) = bar.x + ceil((bar.width - 2) * progress).toInt()

        fun progress(displayed: Float, real: Float, deltaTicks: Float) = displayed + (real - displayed) * (1.0f - Math.pow(RETENTION.toDouble(), deltaTicks.toDouble()).toFloat())

        /** Background alpha 0..255 and logo alpha while fading out, [seconds] since the fade-out started. */
        fun fadeOut(seconds: Float): Pair<Int, Float>? {
            if (seconds >= 2.0f) return null
            if (seconds < 1.0f) return Pair(255, 1.0f)
            return Pair(ceil((1.0f - (seconds - 1.0f)) * 255.0f).toInt().coerceIn(0, 255), (1.0f - (seconds - 1.0f)).coerceIn(0.0f, 1.0f))
        }

        fun fadeIn(millis: Long): Pair<Int, Float> {
            val t = millis / FADE_IN_MS
            return Pair(ceil(t.coerceIn(0.15f, 1.0f) * 255.0f).toInt(), t.coerceIn(0.0f, 1.0f))
        }

        fun barAlpha(fadeOut: Float) = ((1.0f - fadeOut) * 255.0f).roundToInt().coerceIn(0, 255)
    }
}
