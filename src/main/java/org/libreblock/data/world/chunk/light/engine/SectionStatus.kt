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

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.column

/**
 * Which sections are not empty, as one bit per section and column; tells which sections start or stop having a non-empty one among themselves and their 26 neighbours.
 * [select] looks the columns around one up once, all calls after it are plain arithmetic.
 */
class SectionStatus {
    private val columns = LongMap<LongArray>()
    /** The columns up to 2 away from the selected one, x first; null without a non-empty section. */
    private val around = arrayOfNulls<LongArray>(WIDTH * WIDTH)
    private val before = Array(NEAR * NEAR) { LongArray(WORDS) }
    private val after = LongArray(WORDS)
    private var sx = 0
    private var sz = 0

    fun clear() = columns.clear()

    operator fun get(sx: Int, sy: Int, sz: Int) = columns[column(sx, sz)]?.let { bit(it, sy) } == true

    /** Non-empty sections among the 26 neighbours. */
    fun count(sx: Int, sy: Int, sz: Int): Int {
        var count = 0
        for (dx in -1..1) for (dz in -1..1) for (dy in -1..1) if ((dx != 0 || dy != 0 || dz != 0) && this[sx + dx, sy + dy, sz + dz]) count++
        return count
    }

    fun select(sx: Int, sz: Int) {
        this.sx = sx
        this.sz = sz
        for (dx in 0 until WIDTH) for (dz in 0 until WIDTH) around[dx * WIDTH + dz] = columns[column(sx + dx - 2, sz + dz - 2)]
    }

    /** Whether the section [sy] of the selected column is not empty. */
    fun selected(sy: Int) = around[CENTER]?.let { bit(it, sy) } == true

    /** Changes the section [sy] of the selected column. [changed] gets each section whose neighbourhood lost its last or got its first non-empty one: the section itself, then the others with x outermost, then y, then z. */
    inline fun set(sy: Int, value: Boolean, changed: (sx: Int, sy: Int, sz: Int) -> Unit) {
        val changes = flip(sy, value)
        if (changes == 0) return
        if (changes and (1 shl SELF) != 0) changed(x(SELF), sy, z(SELF))
        for (index in 0 until 27) if (index != SELF && changes and (1 shl index) != 0) changed(x(index), sy + index / 3 % 3 - 1, z(index))
    }

    @PublishedApi internal fun x(index: Int) = sx + index / 9 - 1
    @PublishedApi internal fun z(index: Int) = sz + index % 3 - 1

    /** Bit ((dx + 1) · 3 + dy + 1) · 3 + dz + 1 for each section that changed. */
    @PublishedApi internal fun flip(sy: Int, value: Boolean): Int {
        val mask = around[CENTER] ?: LongArray(WORDS).also { if (value) { around[CENTER] = it; columns[column(sx, sz)] = it } }
        val index = sy + BASE
        if (value) mask[index shr 6] = mask[index shr 6] or (1L shl index) else mask[index shr 6] = mask[index shr 6] and (1L shl index).inv()
        var changes = 0
        for (dx in 0 until NEAR) for (dz in 0 until NEAR) {
            var window = 0 // the sections from sy − 2 to sy + 2, without the changed one
            for (x in dx..dx + 2) for (z in dz..dz + 2) {
                val column = x * WIDTH + z
                val sections = window(around[column] ?: continue, index)
                window = window or if (column == CENTER) sections and SELF_WINDOW.inv() else sections
            }
            for (dy in 0 until 3) if (window and (0b111 shl dy) == 0) changes = changes or (1 shl ((dx * 3 + dy) * 3 + dz))
        }
        if (!value && mask.all { it == 0L }) {
            around[CENTER] = null
            columns.remove(column(sx, sz))
        }
        return changes
    }

    /** Empties the column [sx], [sz]; [changed] gets the same sections as [set] for each of its sections, in any order. */
    inline fun clear(sx: Int, sz: Int, changed: (sx: Int, sy: Int, sz: Int) -> Unit) {
        if (!remove(sx, sz)) return
        for (index in 0 until 9) {
            val gone = gone(index)
            for (word in gone.indices) {
                var bits = gone[word]
                while (bits != 0L) {
                    changed(sx + index / 3 - 1, word * 64 + bits.countTrailingZeroBits() - BASE, sz + index % 3 - 1)
                    bits = bits and (bits - 1)
                }
            }
        }
    }

    @PublishedApi internal fun remove(sx: Int, sz: Int): Boolean {
        if (column(sx, sz) !in columns) return false
        select(sx, sz)
        for (index in before.indices) near(index, before[index])
        around[CENTER] = null
        columns.remove(column(sx, sz))
        return true
    }

    /** The sections of the column [index] that had their last non-empty neighbour in the removed one. */
    @PublishedApi internal fun gone(index: Int): LongArray {
        val gone = before[index]
        near(index, after)
        for (word in gone.indices) gone[word] = gone[word] and after[word].inv()
        return gone
    }

    /** Writes the sections of the near column [index] with a non-empty section in their neighbourhood. */
    private fun near(index: Int, target: LongArray) {
        target.fill(0L)
        for (x in index / NEAR..index / NEAR + 2) for (z in index % NEAR..index % NEAR + 2) {
            val mask = around[x * WIDTH + z] ?: continue
            for (word in target.indices) target[word] = target[word] or mask[word]
        }
        var below = 0L
        for (word in target.indices) {
            val bits = target[word]
            val above = if (word + 1 < WORDS) target[word + 1] else 0L
            target[word] = bits or (bits shl 1) or (below ushr 63) or (bits ushr 1) or (above shl 63)
            below = bits
        }
    }

    private fun window(mask: LongArray, index: Int): Int {
        val start = index - 2
        val shift = start and 63
        var bits = mask[start shr 6] ushr shift
        if (shift > 59) bits = bits or (mask[(start shr 6) + 1] shl (64 - shift))
        return bits.toInt() and 0b11111
    }

    private fun bit(mask: LongArray, sy: Int) = (sy + BASE).let { mask[it shr 6] and (1L shl it) != 0L }

    companion object {
        private const val WIDTH = 5
        private const val NEAR = 3
        private const val CENTER = 2 * WIDTH + 2
        private const val SELF_WINDOW = 0b100
        private const val WORDS = 5
        /** Bit of section 0: a world reaches from section −127 to 126 at most, its light sections one further. */
        @PublishedApi internal const val BASE = 160
        @PublishedApi internal const val SELF = 13
    }
}
