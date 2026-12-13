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

package org.libreblock.protocol.packets.s2c.play.block.chunk

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.chunk.ChunkSectionData
import org.libreblock.data.world.container.palette.PalettedArray
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksLoadingRecordTest {

    private fun chunkDataWithNonAirSections(stone: BlockState, nonAirIndices: Set<Int>, sectionCount: Int = 24): ChunkData {
        val sections = Array(sectionCount) { i ->
            if (i in nonAirIndices) {
                val blocks = arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION)
                blocks[InSectionPosition(0, 0, 0).index] = stone
                ChunkSectionData(nonAirCount = 1, fluidCount = 0, blocks = PalettedArray.of(blocks), biomes = null)
            } else {
                ChunkSectionData(nonAirCount = 0, fluidCount = 0, blocks = null, biomes = null)
            }
        }
        return ChunkData(sections = sections)
    }

    fun `fresh chunk records column added and all S sections empty or non-empty`() {
        val session = ChunkFormatTestUtil.session() // OVERWORLD: minY = -64 (layer -4), S = 24 (-4..19)
        val chunks = session.world.chunks
        chunks.setRadius(10)
        chunks.takeLoadingRecord()

        val stone = session.registries.blockState.forceGet(1)!!
        val pos = ChunkPosition(2, 3)
        chunks.update(pos, chunkDataWithNonAirSections(stone, setOf(0, 1, 2, 3)), false)

        val record = chunks.takeLoadingRecord()
        assertEquals(record.columnsAdded, setOf(pos))
        assertTrue(record.columnsRemoved.isEmpty())
        assertEquals(record.sectionsNonEmpty, (-4..-1).map { SectionPosition(2, it, 3) }.toSet())
        assertEquals(record.sectionsEmpty, (0..19).map { SectionPosition(2, it, 3) }.toSet())
        assertTrue(chunks.takeLoadingRecord().isEmpty())
    }

    fun `forget in same frame cancels added and marks all 24 sections empty`() {
        val session = ChunkFormatTestUtil.session()
        val chunks = session.world.chunks
        chunks.setRadius(10)
        chunks.takeLoadingRecord()

        val stone = session.registries.blockState.forceGet(1)!!
        val pos = ChunkPosition(2, 3)
        chunks.update(pos, chunkDataWithNonAirSections(stone, setOf(0, 1, 2, 3)), false)
        chunks.unload(pos)

        val record = chunks.takeLoadingRecord()
        assertTrue(record.columnsAdded.isEmpty())
        assertEquals(record.columnsRemoved, setOf(pos))
        assertTrue(record.sectionsNonEmpty.isEmpty())
        assertEquals(record.sectionsEmpty, (-4..19).map { SectionPosition(2, it, 3) }.toSet())
    }

    fun `chunk resent in place records only its 24 sections and no column entry`() {
        val session = ChunkFormatTestUtil.session()
        val chunks = session.world.chunks
        chunks.setRadius(10)

        val stone = session.registries.blockState.forceGet(1)!!
        val pos = ChunkPosition(2, 3)
        chunks.update(pos, chunkDataWithNonAirSections(stone, setOf(0, 1, 2, 3)), false)
        chunks.takeLoadingRecord()

        chunks.update(pos, chunkDataWithNonAirSections(stone, setOf(0, 5)), false)

        val record = chunks.takeLoadingRecord()
        assertTrue(record.columnsAdded.isEmpty())
        assertTrue(record.columnsRemoved.isEmpty())
        assertEquals(record.sectionsNonEmpty, setOf(SectionPosition(2, -4, 3), SectionPosition(2, 1, 3)))
        assertEquals(record.sectionsEmpty.size, 22)
        assertEquals(record.sectionsEmpty.size + record.sectionsNonEmpty.size, 24)
    }

    fun `radius change starts fresh record with kept chunks only and drops previous entries`() {
        val session = ChunkFormatTestUtil.session()
        val chunks = session.world.chunks
        chunks.setRadius(10) // r = 13

        val stone = session.registries.blockState.forceGet(1)!!
        val dropped = ChunkPosition(12, 0)
        val kept = ChunkPosition(0, 0)
        val removed = ChunkPosition(5, 5)
        chunks.update(dropped, chunkDataWithNonAirSections(stone, setOf(0)), false)
        chunks.update(kept, chunkDataWithNonAirSections(stone, setOf(1)), false)
        chunks.update(removed, chunkDataWithNonAirSections(stone, setOf(2)), false)
        chunks.takeLoadingRecord()

        chunks.unload(removed) // record now holds removed (5, 5)
        chunks.setRadius(5) // r = 8: keeps (0, 0), drops (12, 0)

        val record = chunks.takeLoadingRecord()
        assertEquals(record.columnsAdded, setOf(kept))
        assertTrue(record.columnsRemoved.isEmpty())
        assertEquals(record.sectionsNonEmpty, setOf(SectionPosition(0, -3, 0)))
        assertEquals(record.sectionsEmpty.size, 23)
    }

    fun `block change flipping emptiness records section only while in window`() {
        val session = ChunkFormatTestUtil.session()
        val chunks = session.world.chunks
        chunks.setRadius(2) // r = 5

        val stone = session.registries.blockState.forceGet(1)!!
        val pos = ChunkPosition(0, 0)
        chunks.update(pos, chunkDataWithNonAirSections(stone, emptySet()), false)
        chunks.takeLoadingRecord()

        session.world[BlockPosition(1, 0, 1)] = stone
        val r1 = chunks.takeLoadingRecord()
        assertEquals(r1.sectionsNonEmpty, setOf(SectionPosition(0, 0, 0)))
        assertTrue(r1.sectionsEmpty.isEmpty())

        session.world[BlockPosition(1, 0, 1)] = null
        val r2 = chunks.takeLoadingRecord()
        assertEquals(r2.sectionsEmpty, setOf(SectionPosition(0, 0, 0)))
        assertTrue(r2.sectionsNonEmpty.isEmpty())

        // outside window: no entry
        chunks.setCenter(ChunkPosition(20, 0))
        chunks.stored(pos)!![0]!!.set(InSectionPosition(1, 0, 1), stone)
        assertTrue(chunks.takeLoadingRecord().isEmpty())
    }
}
