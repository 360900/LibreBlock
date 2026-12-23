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
package org.libreblock.data.dialog

import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import kotlin.math.floor
import kotlin.math.sign

/** Screen-independent rules of spec ui/dialogs. */
object DialogLogic {
    const val HEADER_HEIGHT = 33
    const val FOOTER_HEIGHT = 33
    const val EMPTY_FOOTER_HEIGHT = 5
    const val CONTENT_TOP_MARGIN = 30
    const val BODY_SPACING = 10
    const val HEADER_SPACING = 10
    const val FOOTER_SPACING = 8
    const val GRID_SPACING = 2
    const val BUTTON_HEIGHT = 20
    const val WARNING_SIZE = 20
    const val SCROLL_RESERVE = 10
    const val SCROLLBAR_WIDTH = 6
    const val SCROLLBAR_GAP = 4
    const val SCROLL_RATE = 10
    const val MIN_THUMB_HEIGHT = 32
    const val LINE_HEIGHT = 9
    const val MESSAGE_PADDING = 4
    const val MAX_MULTILINE_HEIGHT = 512
    const val UNLIMITED = Int.MAX_VALUE
    const val PII_COLOR = 0xFFFF0000.toInt()
    const val COUNTER_COLOR = 0xFFA0A0A0.toInt()
    const val WAITING_REVEAL_TICKS = 20
    const val WAITING_ACTIVE_TICKS = 100

    private val PII = Regex("\\S*\\w@\\w\\S*\\.\\S+")

    data class InputValue(val template: String, val tag: Any)

    fun rangeInitial(range: DialogInputControl.NumberRange): Float = range.initial ?: ((range.start + range.end) / 2.0f)

    fun rangePosition(range: DialogInputControl.NumberRange, value: Float): Float {
        if (range.start == range.end) return 0.5f
        return (value - range.start) / (range.end - range.start)
    }

    fun rangeValue(range: DialogInputControl.NumberRange, slider: Double): Float {
        val raw = range.start + slider.toFloat() * (range.end - range.start)
        val step = range.step ?: return raw
        val initial = rangeInitial(range)
        val steps = Math.round((raw - initial) / step)
        val candidate = initial + steps * step
        val position = rangePosition(range, candidate)
        if (position >= 0.0f && position <= 1.0f) return candidate
        return initial + (steps - steps.sign) * step
    }

    fun formatRange(value: Float): String {
        val truncated = value.toInt()
        if (truncated.toFloat() == value) return truncated.toString()
        return value.toString()
    }

    fun sliderPosition(mouseX: Double, widgetX: Double, width: Int): Double = ((mouseX - (widgetX + 4)) / (width - 8)).coerceIn(0.0, 1.0)

    fun sliderStep(width: Int): Double = 1.0 / (width - 8)

    fun escape(value: String): String {
        val builder = StringBuilder(value.length)
        for (char in value) {
            when (char) {
                '"' -> builder.append("\\\"")
                '\'' -> builder.append("\\'")
                '\\' -> builder.append("\\\\")
                '\b' -> builder.append("\\b")
                '\t' -> builder.append("\\t")
                '\n' -> builder.append("\\n")
                '\u000C' -> builder.append("\\f")
                '\r' -> builder.append("\\r")
                else -> if (char < ' ') builder.append("\\x").append("%02X".format(char.code)) else builder.append(char)
            }
        }
        return builder.toString()
    }

    fun textValue(text: String) = InputValue(escape(text), text)

    fun toggleValue(control: DialogInputControl.Toggle, checked: Boolean) = InputValue(if (checked) control.onTrue else control.onFalse, (if (checked) 1 else 0).toByte())

    fun optionValue(option: DialogOption) = InputValue(option.id, option.id)

    fun numberValue(value: Float) = InputValue(formatRange(value), value)

    fun optionDisplay(option: DialogOption): ChatComponent = option.display ?: TextComponent(option.id)

    fun initialOption(control: DialogInputControl.SingleOption): Int = control.options.indexOfFirst { it.initial }.coerceAtLeast(0)

    fun cycle(index: Int, size: Int, delta: Int): Int = Math.floorMod(index + delta, size)

    fun multilineHeight(multiline: DialogInputControl.Text.Multiline): Int {
        multiline.height?.let { return it }
        return minOf(LINE_HEIGHT.toLong() * (multiline.maxLines ?: 4) + 8, MAX_MULTILINE_HEIGHT.toLong()).toInt()
    }

    /** Wrapped lines of [text] measured by [wrapped], plus one for a trailing newline. */
    fun lineCount(text: String, wrapped: (String) -> Int): Int = if (text.endsWith("\n")) wrapped(text.dropLast(1)) + 1 else wrapped(text)

    fun messageHeight(lines: Int) = LINE_HEIGHT * lines + 2 * MESSAGE_PADDING

    fun isPii(text: String) = PII.containsMatchIn(text)

    /** The e-mail warning of a text input: checked on edits only, never cleared once shown. */
    class PiiWarning {
        var shown = false
            private set

        fun update(text: String): Boolean {
            if (!shown && isPii(text)) shown = true
            return shown
        }
    }

    /** Collects input values by key; a later input with the same key wins. */
    fun values(inputs: List<Pair<String, InputValue>>): Map<String, InputValue> {
        val values = LinkedHashMap<String, InputValue>()
        for ((key, value) in inputs) values[key] = value
        return values
    }

    /** Evaluates a dynamic action against the input values, returning a static one. */
    fun resolve(action: DialogAction, values: Map<String, InputValue>): DialogAction = when (action) {
        is DialogAction.DynamicRunCommand -> DialogAction.RunCommand(action.template.instantiate(values.mapValues { it.value.template }))
        is DialogAction.DynamicCustom -> {
            val payload = LinkedHashMap<String, Any?>()
            action.additions?.forEach { (key, value) -> payload[key.toString()] = value }
            for ((key, value) in values) payload[key] = value.tag
            DialogAction.Custom(action.id, payload)
        }

        else -> action
    }

    fun stripCommand(command: String) = command.removePrefix("/")

    /** Statement 7: a non-pausing dialog (and the waiting screen, statement 34) is closed to no screen inside a nether portal. */
    fun closesInPortal(pause: Boolean, inPortal: Boolean) = !pause && inPortal

    fun footerHeight(dialog: Dialog): Int = when (val type = dialog.type) {
        is DialogType.Notice, is DialogType.Confirmation -> FOOTER_HEIGHT
        is DialogType.MultiAction -> if (type.exit != null) FOOTER_HEIGHT else EMPTY_FOOTER_HEIGHT
        is DialogType.ServerLinks -> if (type.exit != null) FOOTER_HEIGHT else EMPTY_FOOTER_HEIGHT
        is DialogType.DialogList -> if (type.exit != null) FOOTER_HEIGHT else EMPTY_FOOTER_HEIGHT
    }

    data class Grid(val width: Int, val height: Int, val positions: List<Pair<Int, Int>>, val rows: List<List<Int>>)

    /** Packs buttons of the given widths into [columns] columns; the remainder is a centred row spanning all columns, which widens each to its share. */
    fun grid(widths: List<Int>, columns: Int): Grid {
        val count = widths.size
        val full = count / columns * columns
        val columnWidths = IntArray(if (full == 0) 0 else columns)
        for (index in 0 until full) {
            val column = index % columns
            columnWidths[column] = maxOf(columnWidths[column], widths[index])
        }
        val rest = (full until count).toList()
        val restWidth = if (rest.isEmpty()) 0 else rest.sumOf { widths[it] } + GRID_SPACING * (rest.size - 1)
        val spread = if (rest.isEmpty()) 0 else maxOf(0L, restWidth - GRID_SPACING * (columns - 1L)).toInt()
        val remainder = (spread % columns).toLong()
        for (column in columnWidths.indices) {
            val share = spread / columns + ((column + 1) * remainder / columns - column * remainder / columns).toInt()
            columnWidths[column] = maxOf(columnWidths[column], share)
        }
        val columnsWidth = if (full == 0) spread.toLong() else columnWidths.sumOf { it.toLong() }
        val width = if (count == 0) 0 else (columnsWidth + GRID_SPACING * (columns - 1L)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val rows = ArrayList<List<Int>>()
        val positions = ArrayList<Pair<Int, Int>>(count)
        for (index in 0 until full) {
            val row = index / columns
            val column = index % columns
            if (column == 0) rows += (index until index + columns).toList()
            var x = 0
            for (previous in 0 until column) x += columnWidths[previous] + GRID_SPACING
            positions += Pair(x + (columnWidths[column] - widths[index]) / 2, row * (BUTTON_HEIGHT + GRID_SPACING))
        }
        if (rest.isNotEmpty()) {
            rows += rest
            var x = (width - restWidth) / 2
            val y = (full / columns) * (BUTTON_HEIGHT + GRID_SPACING)
            for (index in rest) {
                positions += Pair(x, y)
                x += widths[index] + GRID_SPACING
            }
        }
        val height = if (rows.isEmpty()) 0 else rows.size * BUTTON_HEIGHT + (rows.size - 1) * GRID_SPACING
        return Grid(width, height, positions, rows)
    }

    data class Layout(val available: Int, val view: Int, val contentY: Int, val maxScroll: Int) {
        val scrollable: Boolean get() = maxScroll > 0
    }

    fun layout(screenHeight: Int, footerHeight: Int, bodyHeight: Int): Layout {
        val available = screenHeight - HEADER_HEIGHT - footerHeight
        val view = minOf(bodyHeight, available)
        val y = minOf(HEADER_HEIGHT + CONTENT_TOP_MARGIN, screenHeight - footerHeight - view)
        return Layout(available, view, y, maxOf(0, bodyHeight - view))
    }

    fun thumbHeight(view: Int, body: Int): Int = (view.toLong() * view / body).toInt().coerceIn(MIN_THUMB_HEIGHT, maxOf(view - 8, MIN_THUMB_HEIGHT))

    fun thumbY(viewY: Int, view: Int, body: Int, scroll: Double, maxScroll: Int): Int {
        val thumb = thumbHeight(view, body)
        return viewY + maxOf(0, (floor(scroll).toLong() * (view - thumb) / maxScroll).toInt())
    }

    /** Scroll offset that brings a focused child (top..bottom, body coordinates) into the viewport. */
    fun scrollTo(scroll: Double, top: Int, bottom: Int, view: Int, maxScroll: Int): Double {
        val viewTop = scroll
        val viewBottom = scroll + view
        val next = when {
            top < viewTop -> scroll + (top - viewTop) - SCROLL_RATE
            bottom > viewBottom -> scroll + (bottom - viewBottom) + SCROLL_RATE
            else -> return scroll
        }
        return next.coerceIn(0.0, maxScroll.toDouble())
    }

    fun warningPosition(x: Int, y: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        if (x in 0..screenWidth - WARNING_SIZE && y in 0..screenHeight - WARNING_SIZE) return Pair(x, y)
        return Pair(maxOf(0, screenWidth - 40), minOf(5, screenHeight))
    }

    /** Header row: title then the warning button, centred (never left of 0), 10 px apart. Returns the title x and the warning button x. */
    fun header(screenWidth: Int, titleWidth: Int): Pair<Int, Int> {
        val width = titleWidth + HEADER_SPACING + WARNING_SIZE
        val x = maxOf(0, (screenWidth - width) / 2)
        return Pair(x, x + titleWidth + HEADER_SPACING)
    }

    data class Waiting(val visible: Boolean, val active: Boolean, val countdown: Int)

    fun waiting(ticks: Int): Waiting {
        val seconds = ticks / 20
        return when {
            seconds == 0 -> Waiting(false, false, 0)
            seconds < 5 -> Waiting(true, false, 5 - seconds)
            else -> Waiting(true, true, 0)
        }
    }
}
