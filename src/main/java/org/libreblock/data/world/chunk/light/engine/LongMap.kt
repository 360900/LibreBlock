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

import org.libreblock.data.world.chunk.light.engine.CheckSet.Companion.mix

/**
 * Map from packed positions to values without boxing: linear probing from the [mix] of the key, so positions that differ only in high bits do not share slots as they do under [Long.hashCode].
 * Iteration order is unspecified and stops after the last entry, so a table grown once costs nothing while empty; the map must not be changed while it is iterated.
 */
class LongMap<V : Any>(capacity: Int = 16) {
    @PublishedApi internal var table = LongArray(capacity)
    @PublishedApi internal var items = arrayOfNulls<Any>(capacity)
    @PublishedApi internal var zero: V? = null
    var size = 0
        private set

    init {
        require(capacity >= 2 && capacity and (capacity - 1) == 0)
    }

    fun isEmpty() = size == 0

    /** A map with the same entries, without hashing them again. */
    fun copy(): LongMap<V> {
        val copy = LongMap<V>(2)
        copy.table = table.clone()
        copy.items = items.clone()
        copy.zero = zero
        copy.size = size
        return copy
    }

    /** The slot of [key], or −(insertion slot) − 1 if absent; [key] is not 0. */
    private fun find(key: Long): Int {
        val mask = table.size - 1
        var slot = mix(key).toInt() and mask
        while (true) {
            val current = table[slot]
            if (current == key) return slot
            if (current == 0L) return -slot - 1
            slot = (slot + 1) and mask
        }
    }

    @Suppress("UNCHECKED_CAST")
    operator fun get(key: Long): V? {
        if (key == 0L) return zero
        val slot = find(key)
        return if (slot < 0) null else items[slot] as V
    }

    operator fun contains(key: Long) = if (key == 0L) zero != null else find(key) >= 0

    operator fun set(key: Long, value: V) {
        put(key, value)
    }

    @Suppress("UNCHECKED_CAST")
    fun put(key: Long, value: V): V? {
        if (key == 0L) {
            val previous = zero
            zero = value
            if (previous == null) size++
            return previous
        }
        val slot = find(key)
        if (slot >= 0) {
            val previous = items[slot]
            items[slot] = value
            return previous as V
        }
        table[-slot - 1] = key
        items[-slot - 1] = value
        if (++size > table.size / 2) rehash(table.size * 2)
        return null
    }

    @Suppress("UNCHECKED_CAST")
    fun remove(key: Long): V? {
        if (key == 0L) {
            val previous = zero ?: return null
            zero = null
            size--
            return previous
        }
        if (size == 0) return null // a table grown once is slow to look at
        val slot = find(key)
        if (slot < 0) return null
        val previous = items[slot]
        shift(slot)
        size--
        return previous as V
    }

    /** Backward shift deletion: moves later entries of the probe run into the freed [slot]. */
    private fun shift(slot: Int) {
        val mask = table.size - 1
        var last = slot
        while (true) {
            var next = (last + 1) and mask
            var current: Long
            while (true) {
                current = table[next]
                if (current == 0L) {
                    table[last] = 0L
                    items[last] = null
                    return
                }
                val home = mix(current).toInt() and mask
                if (if (last <= next) last >= home || home > next else home in (next + 1)..last) break
                next = (next + 1) and mask
            }
            table[last] = current
            items[last] = items[next]
            last = next
        }
    }

    private fun rehash(capacity: Int) {
        val table = table
        val items = items
        this.table = LongArray(capacity)
        this.items = arrayOfNulls(capacity)
        val mask = capacity - 1
        for (index in table.indices) {
            val key = table[index]
            if (key == 0L) continue
            var slot = mix(key).toInt() and mask
            while (this.table[slot] != 0L) slot = (slot + 1) and mask
            this.table[slot] = key
            this.items[slot] = items[index]
        }
    }

    fun clear() {
        if (size == 0) return
        if (table.size > SHRINK_ABOVE && size < table.size / 16) { // one large use must not make every later clear slow
            table = LongArray(table.size / 4)
            items = arrayOfNulls(table.size)
        } else {
            table.fill(0L)
            items.fill(null)
        }
        zero = null
        size = 0
    }

    /** The keys at this moment. */
    val keys: LongArray
        get() {
            val result = LongArray(size)
            var index = 0
            forEach { key, _ -> result[index++] = key }
            return result
        }

    @Suppress("UNCHECKED_CAST")
    inline fun forEach(action: (key: Long, value: V) -> Unit) {
        var left = size
        zero?.let { action(0L, it); left-- }
        val table = table
        val items = items
        var index = 0
        while (left > 0) {
            val key = table[index]
            if (key != 0L) {
                action(key, items[index] as V)
                left--
            }
            index++
        }
    }

    private companion object {
        const val SHRINK_ABOVE = 1024
    }
}
