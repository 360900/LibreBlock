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

/** First in first out queue of wave entries: a packed cell and its entry bits. */
class LightQueue {
    private var positions = LongArray(256)
    private var entries = IntArray(256)
    private var head = 0
    var size = 0
        private set

    val empty get() = size == 0
    val position get() = positions[head]
    val entry get() = entries[head]

    fun add(position: Long, entry: Int) {
        if (size == positions.size) grow()
        val index = (head + size) and (positions.size - 1)
        positions[index] = position
        entries[index] = entry
        size++
    }

    fun poll() {
        head = (head + 1) and (positions.size - 1)
        size--
    }

    fun clear() {
        head = 0
        size = 0
    }

    private fun grow() {
        val capacity = positions.size * 2
        val positions = LongArray(capacity)
        val entries = IntArray(capacity)
        for (index in 0 until size) {
            val from = (head + index) and (this.positions.size - 1)
            positions[index] = this.positions[from]
            entries[index] = this.entries[from]
        }
        this.positions = positions
        this.entries = entries
        head = 0
    }

    companion object {
        const val ALL = 0x3F
        const val UP = 1 shl 1
        private const val EMISSION = 1 shl 10
        private const val SHAPELESS = 1 shl 11

        fun entry(level: Int, directions: Int, emission: Boolean = false, shapeless: Boolean = false): Int {
            var entry = level or (directions shl 4)
            if (emission) entry = entry or EMISSION
            if (shapeless) entry = entry or SHAPELESS
            return entry
        }

        fun level(entry: Int) = entry and 0x0F
        fun directions(entry: Int) = (entry shr 4) and ALL
        fun emission(entry: Int) = entry and EMISSION != 0
        fun shapeless(entry: Int) = entry and SHAPELESS != 0

        fun except(direction: Int) = ALL and (1 shl direction).inv()
    }
}
