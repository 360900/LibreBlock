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

package org.libreblock.data.world.chunk.light.engine

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Random

/** Sky check order, spec `light/engine` 2.2.1. */
class CheckSetTest {

    /** The table of 2.2.1, written down literally with unsigned arithmetic. */
    private class Reference {
        var slots = arrayOfNulls<ULong>(1024)
        var zero = false
        var count = 0

        fun slot(key: ULong, size: Int): Int {
            val h0 = key * 0x9E3779B97F4A7C15UL
            val h1 = h0 xor (h0 / 4294967296UL)
            val h = h1 xor (h1 / 65536UL)
            return (h % size.toULong()).toInt()
        }

        fun insert(table: Array<ULong?>, key: ULong) {
            var slot = slot(key, table.size)
            while (table[slot] != null) slot = (slot + 1) % table.size
            table[slot] = key
        }

        fun add(key: Long) {
            if (key == 0L) {
                if (zero) return
                zero = true
            } else {
                if (key.toULong() in slots) return
                insert(slots, key.toULong())
            }
            count++
            if (count > slots.size / 2) {
                val next = arrayOfNulls<ULong>(slots.size * 2)
                for (index in slots.size - 1 downTo 0) slots[index]?.let { insert(next, it) }
                slots = next
            }
        }

        fun order(): LongArray {
            val result = ArrayList<Long>()
            if (zero) result += 0L
            for (index in slots.size - 1 downTo 0) slots[index]?.let { result += it.toLong() }
            return result.toLongArray()
        }
    }

    @Test
    fun `packing matches the block position layout`() {
        assertEquals(CheckSet.pack(0, 0, 0), 0L)
        assertEquals(CheckSet.pack(1, 0, 0), 1L shl 38)
        assertEquals(CheckSet.pack(0, 0, 1), 1L shl 12)
        assertEquals(CheckSet.pack(0, 1, 0), 1L)
        val key = CheckSet.pack(-1, -1, -1)
        assertEquals(key, -1L)
        assertEquals(CheckSet.x(key), -1)
        assertEquals(CheckSet.y(key), -1)
        assertEquals(CheckSet.z(key), -1)
        val other = CheckSet.pack(-30000000, 2047, 29999999)
        assertEquals(CheckSet.x(other), -30000000)
        assertEquals(CheckSet.y(other), 2047)
        assertEquals(CheckSet.z(other), 29999999)
    }

    @Test
    fun `key zero comes first`() {
        val set = CheckSet()
        set.add(CheckSet.pack(-1, -1, 1))
        set.add(CheckSet.pack(0, 0, 0))
        assertEquals(set.toArray()[0], 0L)
        assertEquals(set.size, 2)
    }

    @Test
    fun `positions queued twice are checked once`() {
        val set = CheckSet()
        set.add(CheckSet.pack(8, 8, 8))
        set.add(CheckSet.pack(8, 8, 8))
        set.add(0L)
        set.add(0L)
        assertEquals(set.size, 2)
    }

    @Test
    fun `order follows the reference table, growth included`() {
        val random = Random(4)
        for (count in intArrayOf(2, 30, 511, 512, 513, 1500)) {
            val set = CheckSet()
            val reference = Reference()
            repeat(count) {
                val key = CheckSet.pack(random.nextInt(64) - 32, random.nextInt(384) - 64, random.nextInt(64) - 32)
                set.add(key)
                reference.add(key)
            }
            assertArrayEquals(reference.order(), set.toArray())
        }
    }

    @Test
    fun `clearing trims the table`() {
        val set = CheckSet()
        repeat(2000) { set.add(CheckSet.pack(it, 0, 0)) }
        set.clear()
        assertEquals(set.size, 0)
        val reference = Reference()
        for (key in longArrayOf(CheckSet.pack(3, 1, 4), CheckSet.pack(-1, -1, 1), 0L, CheckSet.pack(15, 48, 0))) {
            set.add(key)
            reference.add(key)
        }
        assertArrayEquals(reference.order(), set.toArray())
    }
}
