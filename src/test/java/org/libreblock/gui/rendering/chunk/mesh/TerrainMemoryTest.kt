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

package org.libreblock.gui.rendering.chunk.mesh

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class TerrainMemoryTest {
    private val large = TerrainMemory.LARGE.toLong()
    private val bytes = large * 4

    @Test
    fun `a large mesh may take what is free, but not the reserve`() {
        assertEquals(large, TerrainMemory(reserve = 10L, free = { bytes + 10L }) { null }.large(large) { it })
        assertThrows<TerrainMemoryError> { TerrainMemory(reserve = 10L, free = { bytes + 9L }) { bytes + 9L }.large(large) { it } }
    }

    @Test
    fun `garbage is not in the way`() {
        var collections = 0
        val memory = TerrainMemory(reserve = 0L, free = { 0L }) { collections++; bytes }
        assertEquals(large, memory.large(large) { it })
        assertEquals(1, collections)
    }

    @Test
    fun `usual meshes are not checked`() {
        val memory = TerrainMemory(reserve = 0L, free = { throw AssertionError() }) { throw AssertionError() }
        assertTrue(intArrayOf(1, 2, 0, 0).contentEquals(memory.grow(intArrayOf(1, 2), 3, 1)))
        assertEquals(64, memory.grow(IntArray(0), 3, 64).size)
        val array = IntArray(5)
        assertSame(array, memory.grow(array, 5, 64))
    }

    @Test
    fun `a mesh that fits is not refused because twice its size does not`() {
        val memory = TerrainMemory(reserve = 0L, free = { 0L }) { bytes + bytes / 2 }
        assertEquals((large + 4) / 4 * 5, memory.grow(IntArray(TerrainMemory.LARGE), large + 4, 1).size.toLong())
        assertThrows<TerrainMemoryError> { memory.grow(FloatArray(TerrainMemory.LARGE), large * 2, 1) }
    }

    @Test
    fun `an allocation that fails anyway is one of the terrain`() {
        val memory = TerrainMemory(reserve = 0L, free = { 0L }) { null } // unknown
        assertThrows<TerrainMemoryError> { memory.large<Unit>(large) { throw OutOfMemoryError("heap") } }
    }

    @Test
    fun `a mesh larger than any array is one that does not fit`() {
        assertThrows<TerrainMemoryError> { TerrainMemory.heap.grow(IntArray(0), Int.MAX_VALUE + 1L, 1) }
        assertThrows<TerrainMemoryError> { TerrainMemory.heap.native(Int.MAX_VALUE + 1L) }
    }
}
