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

package org.libreblock.gui.rendering.system.base.buffer.texel

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TexelAllocatorTest {

    @Test
    fun `allocates from the start`() {
        val allocator = TexelAllocator(100)
        assertEquals(0, allocator.allocate(10))
        assertEquals(10, allocator.allocate(20))
        assertEquals(30, allocator.used)
    }

    @Test
    fun `returns -1 when nothing fits`() {
        val allocator = TexelAllocator(100)
        allocator.allocate(60)
        assertEquals(-1, allocator.allocate(41))
        assertEquals(60, allocator.allocate(40))
    }

    @Test
    fun `picks the smallest free range that fits`() {
        val allocator = TexelAllocator(100)
        val a = allocator.allocate(30)
        allocator.allocate(5)
        val b = allocator.allocate(10)
        allocator.allocate(5)
        allocator.free(a, 30)
        allocator.free(b, 10)
        assertEquals(b, allocator.allocate(8))
        assertEquals(a, allocator.allocate(30))
    }

    @Test
    fun `freed neighbours merge`() {
        val allocator = TexelAllocator(90)
        val a = allocator.allocate(30)
        val b = allocator.allocate(30)
        val c = allocator.allocate(30)
        allocator.free(a, 30)
        allocator.free(c, 30)
        allocator.free(b, 30)
        assertEquals(0, allocator.used)
        assertEquals(0, allocator.allocate(90))
    }

    @Test
    fun `growing adds to the free end`() {
        val allocator = TexelAllocator(50)
        allocator.allocate(40)
        assertEquals(-1, allocator.allocate(30))
        allocator.grow(80)
        assertEquals(40, allocator.allocate(40))
        assertEquals(80, allocator.capacity)
    }

    @Test
    fun `double free fails`() {
        val allocator = TexelAllocator(50)
        val a = allocator.allocate(10)
        allocator.free(a, 10)
        assertThrows<IllegalStateException> { allocator.free(a, 10) }
    }

    @Test
    fun `random use never hands out overlapping ranges`() {
        val random = Random(7)
        val allocator = TexelAllocator(10_000)
        val live = HashMap<Int, Int>()
        repeat(20_000) {
            if (live.isNotEmpty() && random.nextInt(3) == 0) {
                val start = live.keys.elementAt(random.nextInt(live.size))
                allocator.free(start, live.remove(start)!!)
            } else {
                val size = 1 + random.nextInt(200)
                val start = allocator.allocate(size)
                if (start >= 0) live[start] = size
            }
            assertEquals(live.values.sum(), allocator.used)
        }
        val ranges = live.entries.sortedBy { it.key }
        for ((first, second) in ranges.zipWithNext()) assertTrue(first.key + first.value <= second.key)
        assertTrue(ranges.all { it.key + it.value <= allocator.capacity })
        for ((start, size) in live) allocator.free(start, size)
        assertEquals(0, allocator.allocate(10_000))
    }
}
