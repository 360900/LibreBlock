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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import org.libreblock.singleplayer.WorldSummary
import kotlin.math.floor

/** Geometry and decoration of the world list screens (spec ui/world-list statements 14 to 25, 33 and 47 to 58). */
object WorldListSpec {
    const val HEADER = 49
    const val FOOTER = 60
    const val ROW_WIDTH = 270
    const val ROW_HEIGHT = 36
    const val ROW_INSET = 2
    const val ICON = 32
    const val SEARCH_WIDTH = 200
    const val SEARCH_HEIGHT = 20
    const val NAME_LENGTH = 32
    const val STACK_GAP = 4
    const val WIDE = 150
    const val NARROW = 71
    const val COLUMN_GAP = 8
    const val ROW_GAP = 4
    const val GRID_WIDTH = 4 * NARROW + 3 * COLUMN_GAP
    const val GRID_HEIGHT = 2 * ScreenSpec.BUTTON_HEIGHT + ROW_GAP
    const val TEXT_LEFT = 35
    val LINE_TOPS = intArrayOf(1, 12, 21)
    const val CLAMP = 231
    const val HOVER_FILL = 0xA0909090.toInt()
    const val SECONDARY = 0xFF808080.toInt()
    const val TOOLTIP_WRAP = 175
    const val FRAME_MS = 300L
    val FRAMES = listOf("O o o", "o O o", "o o O", "o O o")
    const val LOADING_TOP = 11
    const val GOLD = 0xFFFFAA00.toInt()
    const val GRAY = 0xFFAAAAAA.toInt()
    const val GREEN = 0xFF55FF55.toInt()
    const val CHECKBOX_LABEL = 0xFFE0E0E0.toInt()
    const val DOWNGRADE_TITLE = ScreenSpec.WARNING_COLOR

    private fun roundHalfUp(value: Float) = floor(value + 0.5f).toInt()

    class Layout(val title: Point, val search: Point, val listTop: Int, val listHeight: Int, val rowLeft: Int, val scrollBar: Int, val buttons: List<Point>)

    /** Statements 14 and 15: title, search box, list and footer buttons (Play, Create, Edit, Delete, Re-Create, Back). */
    fun layout(width: Int, height: Int, titleWidth: Int): Layout {
        val stackWidth = maxOf(titleWidth, SEARCH_WIDTH)
        val stackHeight = ScreenSpec.FONT_HEIGHT + STACK_GAP + SEARCH_HEIGHT
        val stackLeft = ScreenSpec.frameX(width, stackWidth)
        val stackTop = roundHalfUp((HEADER - stackHeight) / 2.0f)
        val gridLeft = ScreenSpec.frameX(width, GRID_WIDTH)
        val gridTop = height - FOOTER + roundHalfUp((FOOTER - GRID_HEIGHT) / 2.0f)
        val second = gridTop + ScreenSpec.BUTTON_HEIGHT + ROW_GAP
        val column = NARROW + COLUMN_GAP
        val rowLeft = width / 2 - ROW_WIDTH / 2
        return Layout(
            Point(stackLeft + (stackWidth - titleWidth) / 2, stackTop),
            Point(stackLeft + (stackWidth - SEARCH_WIDTH) / 2, stackTop + ScreenSpec.FONT_HEIGHT + STACK_GAP),
            HEADER, height - HEADER - FOOTER, rowLeft, rowLeft + ROW_WIDTH + 8,
            listOf(Point(gridLeft, gridTop), Point(gridLeft + 2 * column, gridTop)) + List(4) { Point(gridLeft + it * column, second) },
        )
    }

    /** Row top relative to the list top. */
    fun rowTop(index: Int, scroll: Double) = ROW_INSET + ROW_HEIGHT * index - scroll.toInt()

    fun maxScroll(rows: Int, listHeight: Int) = maxOf(0, ROW_HEIGHT * rows + 2 * ROW_INSET - listHeight)

    /** Statement 18: the loading row's label top and dots top for a row whose top is [rowTop]. */
    fun loading(rowTop: Int) = Pair(rowTop + ROW_INSET + LOADING_TOP, rowTop + ROW_INSET + LOADING_TOP + ScreenSpec.FONT_HEIGHT)

    fun frame(millis: Long) = FRAMES[((millis / FRAME_MS) % FRAMES.size).toInt()]

    class Decoration(val sprites: List<String>, val tooltip: List<String> = emptyList(), val tooltipColor: Int = WorldSummary.RED, val wrapped: Boolean = false, val hand: Boolean = false)

    /** Statement 25: hover sprites, the icon tooltip keys and the pointing hand, [overIcon] being whether the pointer is inside the icon square. */
    fun decoration(summary: WorldSummary, overIcon: Boolean): Decoration {
        fun sprite(name: String) = "world_list/" + name + if (overIcon) "_highlighted" else ""
        if (summary.kind != WorldSummary.Kind.NORMAL) return Decoration(listOf(sprite("error"), sprite("marked_join")))
        val tooltip = when (summary.state) {
            WorldSummary.State.LOCKED -> "selectWorld.locked"
            WorldSummary.State.CONVERT -> "selectWorld.conversion.tooltip"
            WorldSummary.State.INCOMPATIBLE -> "selectWorld.incompatible.tooltip"
            WorldSummary.State.NORMAL -> null
        }
        if (tooltip != null) return Decoration(listOf(sprite("error")), if (overIcon) listOf(tooltip) else emptyList(), wrapped = true)
        return when (summary.backupStatus) {
            WorldSummary.BackupStatus.NONE -> Decoration(listOf(sprite("join")), hand = overIcon)
            WorldSummary.BackupStatus.DOWNGRADE -> Decoration(listOf(sprite("marked_join"), sprite("error")), if (overIcon) listOf("selectWorld.tooltip.fromNewerVersion1", "selectWorld.tooltip.fromNewerVersion2") else emptyList(), hand = overIcon)
            WorldSummary.BackupStatus.SNAPSHOT -> Decoration(listOf(sprite("marked_join"), sprite("warning")), if (overIcon) listOf("selectWorld.tooltip.snapshot1", "selectWorld.tooltip.snapshot2") else emptyList(), GOLD, hand = overIcon)
            WorldSummary.BackupStatus.FILE_FIXING -> Decoration(listOf(sprite("marked_join")), hand = overIcon)
        }
    }

    /** The entry narration: the selected world, then the locked and experimental notes, joined with ". ". */
    fun narration(select: String, locked: Boolean, experimental: Boolean, lockedText: String, experimentalText: String) = listOfNotNull(select, lockedText.takeIf { locked }, experimentalText.takeIf { experimental }).joinToString(". ")

    object Edit {
        const val WIDTH = 200
        const val GAP = 5
        const val HALF = 98
        const val ROW_GAP = 4
        const val HEIGHT = 9 * ScreenSpec.BUTTON_HEIGHT + ScreenSpec.FONT_HEIGHT + 9 * GAP
        const val TITLE_Y = 15

        class Column(val origin: Point, val label: Int, val name: Int, val buttons: List<Int>, val save: Point, val cancel: Point)

        /** Statement 33: the column and the tops of its children. */
        fun layout(width: Int, height: Int): Column {
            val x = (width - WIDTH) / 2
            val y = (height - HEIGHT) / 2
            val label = y + ScreenSpec.BUTTON_HEIGHT + GAP
            val name = label + ScreenSpec.FONT_HEIGHT + GAP
            val buttons = List(5) { name + (it + 1) * (ScreenSpec.BUTTON_HEIGHT + GAP) }
            val row = buttons.last() + 2 * (ScreenSpec.BUTTON_HEIGHT + GAP)
            return Column(Point(x, y), label, name, buttons, Point(x, row), Point(x + HALF + ROW_GAP, row))
        }
    }

    /** Statement 56: checkbox, first, skip and Cancel corners for a message of [lines] lines. */
    fun backupConfirm(width: Int, lines: Int): List<Point> {
        val t = ScreenSpec.FONT_HEIGHT * (lines + 1)
        return listOf(Point(width / 2 - 75, 76 + t), Point(width / 2 - 155, 100 + t), Point(width / 2 + 5, 100 + t), Point(width / 2 - 75, 124 + t))
    }

    const val BACKUP_TITLE = 50
    const val BACKUP_MESSAGE = 70

    object Recovery {
        const val GAP = 8
        const val BUTTON = 120
        const val ROW_GAP = 5

        class Column(val origin: Point, val width: Int, val height: Int, val title: Int, val message: Int, val issues: Int, val report: Point, val restore: Point, val back: Point)

        /** Statement 47 for a column [columnWidth] wide (its widest child). */
        fun layout(width: Int, height: Int, columnWidth: Int, messageLines: Int, issueLines: Int): Column {
            val total = ScreenSpec.FONT_HEIGHT + GAP + ScreenSpec.FONT_HEIGHT * messageLines + GAP + ScreenSpec.FONT_HEIGHT * issueLines + GAP + ScreenSpec.BUTTON_HEIGHT + GAP + ScreenSpec.BUTTON_HEIGHT
            val x = (width - columnWidth) / 2
            val y = (height - total) / 2
            val message = y + ScreenSpec.FONT_HEIGHT + GAP
            val issues = message + ScreenSpec.FONT_HEIGHT * messageLines + GAP
            val row = issues + ScreenSpec.FONT_HEIGHT * issueLines + GAP
            val rowLeft = x + (columnWidth - (2 * BUTTON + ROW_GAP)) / 2
            return Column(Point(x, y), columnWidth, total, y, message, issues, Point(rowLeft, row), Point(rowLeft + BUTTON + ROW_GAP, row), Point(x + (columnWidth - BUTTON) / 2, row + ScreenSpec.BUTTON_HEIGHT + GAP))
        }
    }

    /** Statement 53: the alert's button corner. */
    fun alertButton(width: Int, height: Int, lines: Int) = PackScreenSpec.alertButton(width, height, lines)

    const val ALERT_TITLE = 70
    const val ALERT_MESSAGE = 90

    object Error {
        const val TOP = 0xFF402020.toInt()
        const val BOTTOM = 0xFF501010.toInt()
        const val TITLE = 90
        const val MESSAGE = 110
        fun cancel(width: Int) = Point(width / 2 - 100, 140)
    }

    /** Statement 59: Safe Mode and Back corners. */
    fun dataPackFailure(width: Int, height: Int) = Pair(Point(width / 2 - 155, height / 6 + 96), Point(width / 2 + 5, height / 6 + 96))

    object Optimize {
        const val TITLE = 20
        const val STATUS = 0xFFA0A0A0.toInt()
        val INFO = intArrayOf(40, 52, 64)
        val COLORS = mapOf("minecraft:overworld" to 0xFF336622.toInt(), "minecraft:the_nether" to 0xFF664433.toInt(), "minecraft:the_end" to 0xFF778855.toInt())
        const val OTHER = 0xFFDDDDDD.toInt()

        class Layout(val x0: Int, val x1: Int, val y0: Int, val status: Int, val black: ScreenSpec.Rect, val counter: Int, val percentage: Int, val cancel: Point)

        /** The width of a bar for a progress fraction. */
        fun filled(progress: Float) = floor(progress.coerceIn(0.0f, 1.0f) * 300.0f).toInt()

        /** Statement 57. */
        fun layout(width: Int, height: Int): Layout {
            val x0 = width / 2 - 150
            val x1 = width / 2 + 150
            val y0 = height / 4 + 100
            return Layout(x0, x1, y0, y0 - 11, ScreenSpec.Rect(x0 - 1, y0 - 1, x1 + 1 - (x0 - 1), y0 + 11 - (y0 - 1)), y0 + 20, y0 + 1, Point(width / 2 - 100, height / 4 + 150))
        }
    }

    object Upgrade {
        const val TEXT = 0xFFA0A0A0.toInt()
        const val BAR = 0xFF00FF00.toInt()
        const val BAR_WIDTH = 200
        const val BAR_HEIGHT = 2

        /** The filled part of a bar for a progress fraction: round(progress × 200). */
        fun filled(progress: Float) = Math.round(progress.coerceIn(0.0f, 1.0f) * BAR_WIDTH)

        /** The percentage text value: floor(progress × 100). */
        fun percentage(progress: Float) = floor(progress.coerceIn(0.0f, 1.0f) * 100.0f).toInt()

        class Layout(val title: Int, val bar: Point, val converted: Int, val total: Int, val stage: Int, val type: Int, val typeBar: Int, val percentage: Int, val cancel: Point)

        /** Statement 58. */
        fun layout(width: Int, height: Int): Layout {
            val c = height / 2
            val t = c - 50
            return Layout(t, Point(width / 2 - 100, t + 12), t + 19, t + 31, t + 43, t + 77, t + 89, t + 96, Point((width - 200) / 2, c + 100))
        }
    }

    object Waiting {
        const val TITLE = 80
        const val DOTS = 120
        const val MESSAGE = 132
        const val WRAP = 360
        const val DOTS_COLOR = 0xFFA0A0A0.toInt()
    }
}
