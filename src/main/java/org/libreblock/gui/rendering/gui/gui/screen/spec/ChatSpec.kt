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

/** Chat screen input, history and suggestion geometry (spec ui/screens statements 52 to 58). */
object ChatSpec {
    const val MAX_LENGTH = 256
    const val HISTORY = 100
    const val MAX_ROWS = 10
    const val ROW_HEIGHT = 12
    const val FILL = 0xD0000000.toInt()
    const val SELECTED = 0xFFFFFF00.toInt()
    const val OTHER = 0xFFAAAAAA.toInt()
    const val USAGE = 0xFFAAAAAA.toInt()
    const val ERROR = 0xFFFFFFFF.toInt()
    const val RESTRICTION = 0xFFFF5555.toInt()

    /** The rest of the selected suggestion drawn after the cursor. */
    const val PREVIEW = 0xFF808080.toInt()
    private val WHITESPACE = Regex("\\s+")

    /** Text Enter sends (statement 53): trimmed, whitespace runs collapsed, cut to 256; null when nothing is sent. */
    fun normalize(text: String): String? = text.trim().replace(WHITESPACE, " ").take(MAX_LENGTH).ifEmpty { null }

    fun isCommand(text: String) = text.startsWith("/")

    /** Sent-message history walked with Up and Down (statement 52). */
    class History {
        val entries = ArrayList<String>()
        private var index = 0
        private var buffer = ""

        fun add(message: String) {
            if (entries.lastOrNull() != message) entries += message
            while (entries.size > HISTORY) entries.removeAt(0)
            reset()
        }

        fun reset() {
            index = entries.size
        }

        /** The text to show after Up, null when already at the oldest entry. */
        fun up(current: String): String? {
            if (index <= 0) return null
            if (index == entries.size) buffer = current
            return entries[--index]
        }

        /** The text to show after Down, null when already past the newest entry. */
        fun down(): String? {
            if (index >= entries.size) return null
            index++
            return if (index == entries.size) buffer else entries[index]
        }
    }

    data class SuggestionList(val left: Int, val width: Int, val top: Int, val rows: Int) {
        val bottom get() = top + rows * ROW_HEIGHT
        fun rowTop(row: Int) = top + row * ROW_HEIGHT
        fun textX() = left + 1
        fun textY(row: Int) = rowTop(row) + 2
    }

    /** Suggestion list geometry (statement 57) for replaced-range start [start] and widest suggestion [widest]. */
    fun suggestions(width: Int, height: Int, start: Int, widest: Int, count: Int): SuggestionList {
        val rows = minOf(count, MAX_ROWS)
        val left = start.coerceIn(0, maxOf(width - widest, 0)) - 1
        return SuggestionList(left, widest + 1, height - 15 - ROW_HEIGHT * rows, rows)
    }

    /** X positions of the white dots of a strip [width] wide starting at [left]. */
    fun stripDots(left: Int, width: Int) = (left until left + width step 2).toList()

    /** Which strips (above, below) carry dots for the first visible row [offset] of [count] suggestions. */
    fun hiddenRows(offset: Int, count: Int) = Pair(offset > 0, offset + MAX_ROWS < count)

    /** Keeps the selected row visible while moving the list window. */
    fun scrollTo(offset: Int, selected: Int, count: Int): Int = when {
        selected < offset -> selected
        selected >= offset + MAX_ROWS -> selected - MAX_ROWS + 1
        else -> offset
    }.coerceIn(0, maxOf(0, count - MAX_ROWS))

    /** The list after a wheel event of [amount] over it: whole rows, up for a positive amount. */
    fun wheel(offset: Int, amount: Double, count: Int) = (offset - amount).toInt().coerceIn(0, maxOf(0, count - MAX_ROWS))

    /** What the selected suggestion [text] adds to the [typed] part of its range, null when it does not continue it. */
    fun preview(text: String, typed: String) = if (text.length > typed.length && text.startsWith(typed)) text.substring(typed.length) else null

    /** Shown state, selection and window of the suggestion list (statements 56 and 57). */
    class Suggestions<T> {
        var items: List<T> = emptyList()
            private set
        var selected = 0
            private set
        var offset = 0
            private set
        private var wanted = false
        private var inserted = false
        private var spoken = -1

        /** Called with a chosen row that differs from the last one spoken (ui/narration 54). */
        var onChoose: (Int) -> Unit = {}

        val shown get() = wanted && items.isNotEmpty()
        val rows get() = minOf(items.size, MAX_ROWS)
        val active get() = if (shown) items.getOrNull(selected) else null

        /** New suggestions after a text change; they appear on their own only with [auto]. */
        fun set(items: List<T>, auto: Boolean) {
            wanted = auto
            update(items)
        }

        /** Suggestions that arrived later for the same text: shown as the list was wanted. */
        fun update(items: List<T>) {
            this.items = items
            selected = 0
            offset = 0
            inserted = false
            spoken = -1
        }

        /** Escape; returns whether a list was shown. A list shown again counts as new for narration. */
        fun hide() = shown.also {
            wanted = false
            spoken = -1
        }

        /** Tab: shows a hidden list and speaks its row, else returns the suggestion to insert, the next (or previous) row right after an insertion. */
        fun tab(backward: Boolean): T? {
            if (!shown) {
                wanted = true
                if (shown) choose(selected)
                return null
            }
            if (inserted) move(if (backward) -1 else 1)
            inserted = true
            return items[selected]
        }

        /** Up and Down, wrapping. */
        fun move(delta: Int) {
            if (shown) select(Math.floorMod(selected + delta, items.size))
        }

        /** The pointer over visible row [row]. */
        fun hover(row: Int) {
            if (shown && row in 0 until rows && offset + row != selected) select(offset + row)
        }

        /** A click on visible row [row] selects and inserts it. */
        fun click(row: Int): T? {
            if (!shown || row !in 0 until rows) return null
            select(offset + row)
            inserted = true
            return items[selected]
        }

        fun wheel(amount: Double) {
            if (shown) offset = wheel(offset, amount, items.size)
        }

        private fun select(index: Int) {
            selected = index
            offset = scrollTo(offset, index, items.size)
            inserted = false
            choose(index)
        }

        private fun choose(index: Int) {
            if (index == spoken) return
            spoken = index
            onChoose(index)
        }
    }

    /** Usage hint line [index] (statement 58): its top and box from p - 1 to p + w + 1. */
    fun usageY(height: Int, index: Int) = height - 27 - ROW_HEIGHT * index
    fun usageBox(position: Int, widest: Int) = Pair(position - 1, position + widest + 1)
}
