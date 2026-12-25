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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random

/** Light storage maps and sets keyed by packed positions. */
class LongMapTest {

    private fun LongMap<Int>.entries() = HashMap<Long, Int>().also { result -> forEach { key, value -> result[key] = value } }

    @Test
    fun `a copy keeps its entries when the original changes`() {
        val set = LongSet()
        for (key in 0L until 100L) set += key * 3
        val copy = set.copy()
        set -= 0L
        set -= 3L
        set += 1000L
        copy += 2000L
        assertEquals((0L until 100L).map { it * 3 }.toSet() + 2000L, copy.toSet())
        assertEquals((2L until 100L).map { it * 3 }.toSet() + 1000L, set.toSet())
    }

    private fun random(seed: Long, keys: LongArray, operations: Int) {
        val random = Random(seed)
        val map = LongMap<Int>()
        val set = LongSet()
        val concurrent = ConcurrentLongMap<Int>()
        val reference = HashMap<Long, Int>()
        repeat(operations) {
            val key = keys[random.nextInt(keys.size)]
            val present = key in reference
            when (random.nextInt(4)) {
                0, 1 -> {
                    val value = random.nextInt()
                    assertEquals(reference.put(key, value), map.put(key, value))
                    assertEquals(!present, set.add(key))
                    concurrent[key] = value
                }
                2 -> {
                    assertEquals(reference.remove(key), map.remove(key))
                    assertEquals(present, set.remove(key))
                    concurrent.remove(key)
                }
                else -> {
                    assertEquals(reference[key], map[key])
                    assertEquals(key in reference, key in map)
                    assertEquals(key in reference, key in set)
                    assertEquals(reference[key], concurrent[key])
                }
            }
            assertEquals(reference.size, map.size)
            assertEquals(reference.size, set.size)
            assertEquals(reference.size, concurrent.size)
        }
        assertEquals(reference, map.entries())
        assertEquals(reference.keys, map.keys.toSet())
        assertEquals(reference.keys, set.toSet())
        for (key in keys) assertEquals(reference[key], concurrent[key])
    }

    @Test
    fun `random operations on section keys match a hash map`() {
        val keys = ArrayList<Long>()
        for (x in -3..3) for (y in -5..20) for (z in -3..3) keys += LightStorage.key(x + 1250, y, z - 937)
        for (x in -3..3) for (y in -1..1) for (z in -3..3) keys += LightStorage.key(x, y, z)
        random(1, keys.toLongArray(), 200_000)
    }

    @Test
    fun `random operations on column keys match a hash map`() {
        val keys = ArrayList<Long>()
        for (x in -12..12) for (z in -12..12) keys += LightStorage.column(x, z)
        random(2, keys.toLongArray(), 100_000)
    }

    @Test
    fun `colliding probe runs survive removal in every order`() {
        val keys = LongArray(64) { LightStorage.column(it, it) }
        val random = Random(3)
        repeat(50) {
            val map = LongMap<Int>(4)
            for ((index, key) in keys.withIndex()) map[key] = index
            val order = keys.indices.shuffled(random)
            for ((removed, index) in order.withIndex()) {
                assertEquals(index, map.remove(keys[index]))
                assertNull(map.remove(keys[index]))
                for (other in order.subList(removed + 1, order.size)) assertEquals(other, map[keys[other]])
            }
            assertTrue(map.isEmpty())
        }
    }

    @Test
    fun `key 0 is a key like any other`() {
        val map = LongMap<String>()
        assertFalse(0L in map)
        assertNull(map.put(0L, "a"))
        assertEquals("a", map.put(0L, "b"))
        map[LightStorage.key(1, 0, 0)] = "c"
        assertEquals(2, map.size)
        assertEquals("b", map[0L])
        assertEquals(setOf(0L, LightStorage.key(1, 0, 0)), map.keys.toSet())
        assertEquals("b", map.remove(0L))
        assertNull(map[0L])
        assertEquals(1, map.size)

        val set = LongSet()
        assertTrue(set.add(0L))
        assertFalse(set.add(0L))
        set += 0L
        assertEquals(1, set.size)
        set -= 0L
        assertTrue(set.isEmpty())
    }

    @Test
    fun `clear empties and keeps working`() {
        val map = LongMap<Int>()
        for (index in 0 until 1000) map[LightStorage.key(index, 0, 0)] = index
        map[0L] = -1
        map.clear()
        assertTrue(map.isEmpty())
        assertNull(map[0L])
        for (index in 0 until 1000) assertNull(map[LightStorage.key(index, 0, 0)])
        map[LightStorage.key(5, 0, 0)] = 5
        assertEquals(mapOf(LightStorage.key(5, 0, 0) to 5), map.entries())
    }

    @Test
    fun `iteration of a grown table sees every remaining key`() {
        val map = LongMap<Int>()
        for (index in 0 until 4096) map[LightStorage.key(index, 0, 0)] = index
        for (index in 0 until 4096) if (index % 1000 != 999) map.remove(LightStorage.key(index, 0, 0))
        map[0L] = -1
        assertEquals(mapOf(0L to -1) + (999..3999 step 1000).associate { LightStorage.key(it, 0, 0) to it }, map.entries())
        map.clear()
        var visited = 0
        map.forEach { _, _ -> visited++ }
        assertEquals(0, visited)
    }

    @Test
    fun `a table grown once does not stay large for small uses`() {
        val map = LongMap<Int>()
        for (x in 0 until 100000) map[LightStorage.key(x, 0, 0)] = x
        map.clear()
        repeat(8) {
            map[0L] = -1
            for (x in 1..9) map[LightStorage.key(x, 0, 0)] = x
            assertEquals((1..9).associateBy { LightStorage.key(it, 0, 0) } + (0L to -1), map.entries())
            map.clear()
            assertEquals(emptyMap<Long, Int>(), map.entries())
        }
        assertTrue(map.table.size <= 1024)
        assertEquals(map.table.size, map.items.size)
    }

    @Test
    fun `add all merges sets`() {
        val a = LongSet()
        val b = LongSet()
        for (x in 0..9) a += LightStorage.key(x, 0, 0)
        for (x in 5..14) b += LightStorage.key(x, 0, 0)
        b += 0L
        a.addAll(b)
        assertEquals((0..14).map { LightStorage.key(it, 0, 0) }.toSet() + 0L, a.toSet())
    }

    /** Columns hash as x xor z under [Long.hashCode], so a square of loaded columns fills few buckets; the mix spreads them like random keys. */
    @Test
    fun `mixed column keys of a square spread over the table`() {
        val keys = ArrayList<Long>()
        for (x in -12..12) for (z in -12..12) keys += LightStorage.column(x, z)
        fun buckets(hash: (Long) -> Int) = keys.map { hash(it) and 1023 }.toSet().size
        assertTrue(buckets { it.hashCode().let { h -> h xor (h ushr 16) } } <= 32)
        assertTrue(buckets { CheckSet.mix(it).toInt() } >= 400)
        assertTrue(buckets { CheckSet.mix(it).hashCode().let { h -> h xor (h ushr 16) } } >= 400)
    }

    /** Section keys keep x only in bits 10 and up of [Long.hashCode]: small tables put sections of one row in one bucket. */
    @Test
    fun `mixed section keys of a region spread over a small table`() {
        val keys = ArrayList<Long>()
        for (x in -12..12) for (y in -5..20) for (z in -1..1) keys += LightStorage.key(x + 1250, y, z - 937)
        fun longest(hash: (Long) -> Int) = keys.groupingBy { hash(it) and 2047 }.eachCount().values.max()
        assertTrue(longest { it.hashCode().let { h -> h xor (h ushr 16) } } >= 8)
        assertTrue(longest { CheckSet.mix(it).toInt() } < 8)
    }
}
