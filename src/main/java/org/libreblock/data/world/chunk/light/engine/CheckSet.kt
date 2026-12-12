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

/** Queued check positions, iterated in the order of spec `light/engine` 2.2.1. */
class CheckSet {
    private var keys = LongArray(CAPACITY)
    private var zero = false
    var size = 0
        private set

    fun add(key: Long) {
        if (key == 0L) {
            if (zero) return
            zero = true
        } else {
            val mask = keys.size - 1
            var slot = mix(key).toInt() and mask
            while (true) {
                val current = keys[slot]
                if (current == 0L) break
                if (current == key) return
                slot = (slot + 1) and mask
            }
            keys[slot] = key
        }
        if (size++ >= keys.size / 2) rehash(keys.size * 2)
    }

    private fun rehash(capacity: Int) {
        val old = keys
        val next = LongArray(capacity)
        val mask = capacity - 1
        for (index in old.size - 1 downTo 0) {
            val key = old[index]
            if (key == 0L) continue
            var slot = mix(key).toInt() and mask
            while (next[slot] != 0L) slot = (slot + 1) and mask
            next[slot] = key
        }
        keys = next
    }

    fun toArray(): LongArray {
        val result = LongArray(size)
        var index = 0
        if (zero) result[index++] = 0L
        for (slot in keys.size - 1 downTo 0) {
            val key = keys[slot]
            if (key != 0L) result[index++] = key
        }
        return result
    }

    fun clear() {
        if (keys.size == CAPACITY) keys.fill(0L) else keys = LongArray(CAPACITY)
        zero = false
        size = 0
    }

    companion object {
        const val CAPACITY = 1024

        fun mix(key: Long): Long {
            val h = key * -0x61c8864680b583ebL
            val h1 = h xor (h ushr 32)
            return h1 xor (h1 ushr 16)
        }

        fun pack(x: Int, y: Int, z: Int): Long = ((x.toLong() and 0x3FFFFFF) shl 38) or ((z.toLong() and 0x3FFFFFF) shl 12) or (y.toLong() and 0xFFF)
        fun x(key: Long) = (key shr 38).toInt()
        fun y(key: Long) = (key shl 52 shr 52).toInt()
        fun z(key: Long) = (key shl 26 shr 38).toInt()
    }
}
