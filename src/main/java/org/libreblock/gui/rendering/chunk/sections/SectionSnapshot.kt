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

package org.libreblock.gui.rendering.chunk.sections

import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition

/** The blocks and block entities of a selected section and its 26 neighbors, copied when it is selected. */
class SectionSnapshot(
    val position: SectionPosition,
    val section: ChunkSection?,
    private val sections: Map<SectionPosition, ChunkSection>,
    val neighbours: Array<ChunkSection?>,
) {
    fun state(x: Int, y: Int, z: Int): BlockState? {
        if (x shr 4 !in position.x - 1..position.x + 1 || y shr 4 !in position.y - 1..position.y + 1 || z shr 4 !in position.z - 1..position.z + 1) return null
        val snapshot = sections[SectionPosition(x shr 4, y shr 4, z shr 4)] ?: return null
        return snapshot.blocks[InSectionPosition(x and 0x0F, y and 0x0F, z and 0x0F)]
    }

    companion object {
        fun of(world: World, position: SectionPosition): SectionSnapshot = of(world, listOf(position)).single()

        /** Copies the 27-section neighborhood of each position, sharing the copies of sections that several snapshots need. */
        fun of(world: World, positions: List<SectionPosition>): List<SectionSnapshot> = synchronized(world.chunks) {
            val sections = HashMap<SectionPosition, ChunkSection>()
            fun copiedSection(target: SectionPosition): ChunkSection? {
                sections[target]?.let { return it }
                val chunk = world.chunks[target.chunkPosition] ?: return null
                val source = chunk[target.y] ?: return null
                val copy = ChunkSection(target.y, chunk)
                if (!source.blocks.isEmpty) {
                    val blocks = arrayOfNulls<BlockState>(ChunkSize.BLOCKS_PER_SECTION)
                    source.blocks.forEach { at, state -> blocks[at.index] = state }
                    copy.blocks.setData(blocks)
                }
                if (!source.entities.isEmpty) {
                    val entities = arrayOfNulls<BlockEntity>(ChunkSize.BLOCKS_PER_SECTION)
                    source.entities.forEach { at, entity -> entities[at.index] = entity }
                    copy.entities.setData(entities)
                }
                sections[target] = copy
                return copy
            }
            positions.map { position ->
                for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
                    copiedSection(SectionPosition(position.x + dx, position.y + dy, position.z + dz))
                }
                val neighbours = arrayOfNulls<ChunkSection>(Directions.SIZE)
                for (direction in Directions.VALUES) {
                    neighbours[direction.ordinal] = sections[SectionPosition(position.x + direction.x, position.y + direction.y, position.z + direction.z)]
                }
                SectionSnapshot(position, sections[position], sections, neighbours)
            }
        }
    }
}
