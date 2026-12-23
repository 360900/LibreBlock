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

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition

/** The blocks and block entities of a selected section and its 26 neighbors, copied when it is selected. */
class SectionSnapshot(
    val position: SectionPosition,
    val section: ChunkSection?,
    /** The 3x3x3 sections around [position], see [index] */
    private val sections: Array<ChunkSection?>,
    val neighbours: Array<ChunkSection?>,
) {
    fun state(x: Int, y: Int, z: Int): BlockState? {
        val dx = (x shr 4) - position.x
        val dy = (y shr 4) - position.y
        val dz = (z shr 4) - position.z
        if (dx !in -1..1 || dy !in -1..1 || dz !in -1..1) return null
        val snapshot = sections[index(dx, dy, dz)] ?: return null
        return snapshot.blocks[InSectionPosition(x and 0x0F, y and 0x0F, z and 0x0F)]
    }

    companion object {
        private fun index(dx: Int, dy: Int, dz: Int) = ((dy + 1) * 3 + dz + 1) * 3 + dx + 1

        fun of(world: World, position: SectionPosition): SectionSnapshot = of(world, listOf(position)).single()

        /** Copies the 27-section neighborhood of each position, sharing the copies of sections that several snapshots need. */
        fun of(world: World, positions: List<SectionPosition>): List<SectionSnapshot> = synchronized(world.chunks) {
            val copies = Long2ObjectOpenHashMap<ChunkSection>()
            fun copiedSection(target: SectionPosition): ChunkSection? {
                copies.get(target.raw)?.let { return it }
                val chunk = world.chunks[target.chunkPosition] ?: return null
                val source = chunk[target.y] ?: return null
                val copy = ChunkSection(target.y, chunk)
                if (!source.blocks.isEmpty) copy.blocks.copy(source.blocks)
                if (!source.entities.isEmpty) copy.entities.copy(source.entities)
                copies.put(target.raw, copy)
                return copy
            }
            positions.map { position ->
                val sections = arrayOfNulls<ChunkSection>(27)
                for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
                    sections[index(dx, dy, dz)] = copiedSection(SectionPosition(position.x + dx, position.y + dy, position.z + dz))
                }
                val neighbours = arrayOfNulls<ChunkSection>(Directions.SIZE)
                for (direction in Directions.VALUES) {
                    neighbours[direction.ordinal] = sections[index(direction.x, direction.y, direction.z)]
                }
                SectionSnapshot(position, sections[index(0, 0, 0)], sections, neighbours)
            }
        }
    }
}
