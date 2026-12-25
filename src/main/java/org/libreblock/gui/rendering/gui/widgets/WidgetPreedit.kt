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

import kotlin.math.min

/** A converted system text-editing event (spec other/gaps-8 statements 7 and 8); offsets are UTF-16 units. */
data class Composition(val text: String, val blocks: List<Block>, val caret: Int) {
    data class Block(val begin: Int, val end: Int, val focused: Boolean)

    /** Statement 8: one block is underlined whole, of several only the focused one. */
    val underlined: List<Block> get() = if (blocks.size == 1) blocks else blocks.filter { it.focused }

    companion object {
        const val COLOR = 0xFF000000.toInt()

        /** Statement 7: null is "no composition"; a selection end that wraps the 32-bit range fails with an index error. */
        fun convert(text: String?, start: Int, length: Int): Composition? {
            if (text.isNullOrEmpty()) return null
            val count = text.codePointCount(0, text.length)
            val k = if (start < 0) count else min(start, count)
            val caret = text.offsetByCodePoints(0, k)
            val single = Composition(text, listOf(Block(0, text.length, true)), caret)
            if (length <= 0) return single
            val e = min(k + length, count)
            val end = text.offsetByCodePoints(0, e)
            if (e <= k) return single
            val blocks = ArrayList<Block>(3)
            if (k > 0) blocks += Block(0, caret, false)
            blocks += Block(caret, end, true)
            if (e < count) blocks += Block(end, text.length, false)
            return Composition(text, blocks, caret)
        }

        /** A pre-edit of the windowing library as code points and clause sizes: the focused clause is the selection, a single clause has none. */
        fun of(codePoints: IntArray, blockSizes: IntArray, focusedBlock: Int, caret: Int): Composition? {
            val text = String(codePoints, 0, codePoints.size)
            if (blockSizes.size <= 1 || focusedBlock !in blockSizes.indices) return convert(text, caret, 0)
            return convert(text, blockSizes.take(focusedBlock).sum(), blockSizes[focusedBlock])
        }
    }
}

/** Where a box takes the stored last composition from when it gains text input (statement 12.1). */
interface CompositionSource {
    /** The stored last composition of statement 9. */
    val stored: Composition?

    /** Statement 12 runs only while a screen is open. */
    val screenOpen: Boolean

    /** The box [gains] or loses text input, invalidating the area it reported. */
    fun textInputChanged(holder: CompositionHolder, gains: Boolean) = Unit
}

/** The composition a box holds and when it arrived, for the popup caret blink (statements 9 and 13). */
class CompositionHolder(private val clock: () -> Long) {
    var composition: Composition? = null
        private set
    var since = 0L
        private set

    /** Replaces the held composition; any previous popup is discarded, so the blink restarts. */
    fun receive(composition: Composition?) {
        this.composition = composition
        since = clock()
    }

    fun caretShown() = EditText.blink(clock() - since)
}
