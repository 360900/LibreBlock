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
package org.libreblock.data.world.chunk

import org.libreblock.data.Tickable
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.state.normalizeAir
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.section.SectionLight
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.container.biome.BiomeSectionDataProvider
import org.libreblock.data.world.container.block.BlockSectionDataProvider
import org.libreblock.data.world.container.entity.BlockEntityDataProvider
import org.libreblock.data.world.positions.*

/**
 * Collection of 16x16x16 blocks
 */
class ChunkSection(
    val height: SectionHeight,
    val chunk: Chunk,
) : Tickable {
    val blocks = BlockSectionDataProvider(chunk.lock, this)
    val biomes = BiomeSectionDataProvider(chunk.lock, this)
    val entities = BlockEntityDataProvider(chunk.lock, this)

    private var cachedLight: SectionLight? = null
    val light: SectionLight get() = cachedLight ?: chunk.light.section(height)!!.also { cachedLight = it }
    val neighbours = arrayOfNulls<ChunkSection>(Directions.SIZE)

    override fun tick() {
        entities.tick()
    }

    fun clear(defer: MutableList<() -> Unit>? = null) {
        blocks.clear()
        biomes.clear()
        entities.clear(defer)
    }

    operator fun set(position: InSectionPosition, state: BlockState?) {
        setBlock(position, state, false)
    }

    fun setBlock(position: InSectionPosition, state: BlockState?, playerCaused: Boolean = false): Boolean {
        val normalized = state.normalizeAir()
        val inChunk = InChunkPosition(position.x, this.height * ChunkSize.SECTION_HEIGHT_Y + position.y, position.z)
        val wasEmpty: Boolean
        val previous: BlockState?
        val isEmpty: Boolean
        // the light engine reads block states while it runs: the state and its light checks change together between two runs (light/engine 2.1, 7.1)
        chunk.lock.lock()
        try {
            synchronized(chunk.world.light) {
                wasEmpty = blocks.isEmpty
                if (wasEmpty && normalized.isAir()) return false
                previous = blocks.set(position, normalized)
                if (previous == normalized) return false
                isEmpty = blocks.isEmpty
                chunk.light.onBlockChange(inChunk, wasEmpty, isEmpty, previous, normalized)
            }
        } finally {
            chunk.lock.unlock()
        }
        if (wasEmpty != isEmpty) {
            chunk.world.chunks?.recordSectionEmptiness(chunk, height, isEmpty)
        }

        if (previous?.block != normalized?.block) {
            val keep = previous != null && normalized != null && BlockEntityTypes.keepsEntity(chunk.world.session.tags, previous, normalized)
            if (!keep) {
                entities[position]?.onRemoved()
                entities[position] = null
            }
        }
        entities.update(position)

        chunk.heightmaps.onBlockChange(inChunk)

        SingleBlockUpdate(chunk, BlockPosition.of(chunk.position, height, position), previous, normalized, playerCaused).fire(chunk.world.session)
        return true
    }

    fun traceBlock(offset: BlockPosition): BlockState? {
        val chunkOffset = offset.chunkPosition
        val height = offset.sectionHeight
        if (chunkOffset == ChunkPosition.EMPTY && height == 0) {
            return blocks[offset.inSectionPosition]
        }
        val chunk = this.chunk.neighbours.traceChunk(chunkOffset) ?: return null
        val position = offset.inChunkPosition.plusY(this.height * ChunkSize.SECTION_HEIGHT_Y)
        return chunk[position]
    }

    fun traceBlock(origin: InSectionPosition, offset: BlockPosition) = traceBlock(offset + origin)
    fun traceBlock(origin: InSectionPosition, direction: Directions) = traceBlock(BlockPosition(origin.x, origin.y, origin.z) + direction)

    override fun toString() = "ChunkSection(${chunk.position.x} $height ${chunk.position.z})"
}
