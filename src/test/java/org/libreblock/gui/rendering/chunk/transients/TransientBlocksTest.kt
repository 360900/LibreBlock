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

package org.libreblock.gui.rendering.chunk.transients

import org.junit.jupiter.api.Test
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of spec other/gaps-8 Part 6 (arrival at monotonic t). */
class TransientBlocksTest {
    private val t = 1_000_000L
    private val ms = 1_000_000L
    private val position = BlockPosition(1, 64, 1)

    private fun blocks(arrival: Long = t * ms): TransientBlocks {
        val blocks = TransientBlocks()
        blocks.add(position, null, arrival)
        return blocks
    }

    @Test
    fun `drawn for one second from the drain frame`() {
        val blocks = blocks()
        blocks.drain(t + 5) { null }
        assertEquals(1, blocks.frame(t + 1004).size)
        assertEquals(0, blocks.frame(t + 1005).size)
    }

    @Test
    fun `older compile keeps the entry`() {
        val blocks = blocks()
        blocks.drain(t) { null }
        blocks.remove(position.sectionPosition, (t - 10) * ms)
        assertEquals(1, blocks.frame(t + 50).size)
    }

    @Test
    fun `newer compile removes the entry`() {
        val blocks = blocks()
        blocks.drain(t) { null }
        blocks.remove(position.sectionPosition, (t + 20) * ms)
        assertEquals(0, blocks.frame(t + 60).size)
    }

    @Test
    fun `a replacement keeps its slot and stops the walk`() {
        val a = BlockPosition(0, 0, 0)
        val b = BlockPosition(32, 0, 0)
        val blocks = TransientBlocks()
        blocks.add(a, null, 100)
        blocks.add(b, null, 200)
        blocks.add(a, null, 300)
        blocks.drain(0) { null }
        blocks.remove(b.sectionPosition, 250)
        assertEquals(listOf(a, b), blocks.frame(1).map { it.position })
        assertEquals(listOf(300L, 200L), blocks.frame(1).map { it.arrival })
    }

    @Test
    fun `an empty mesh removes nothing`() {
        val blocks = blocks()
        blocks.drain(t) { null }
        blocks.remove(position.sectionPosition, 0L)
        assertEquals(1, blocks.frame(t).size)
    }

    @Test
    fun `a pending removal keeps the layer drawn until a frame took it`() {
        val blocks = TransientBlocks()
        repeat(1000) { blocks.remove(BlockPosition(it * 16, 0, 0).sectionPosition, 0L) }
        assertFalse(blocks.empty)
        assertEquals(0, blocks.frame(t).size)
        assertTrue(blocks.empty)
    }

    @Test
    fun `no distance test`() {
        val far = BlockPosition(500, 64, 0)
        val blocks = TransientBlocks()
        blocks.add(far, null, 1)
        blocks.drain(0) { null }
        assertEquals(listOf(far), blocks.frame(0).map { it.position })
    }
}
