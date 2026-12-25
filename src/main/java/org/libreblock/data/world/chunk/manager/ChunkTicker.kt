/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.chunk.manager

import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.world.chunk.ChunkSection
import java.util.concurrent.ConcurrentHashMap

class ChunkTicker(val manager: ChunkManager) {
    private val ticking = ArrayDeque<BlockEntity>()
    /** Every section that holds block entities; one that lost them or its chunk stays until [due] meets it. */
    private val occupied = ConcurrentHashMap.newKeySet<ChunkSection>()

    /** Ticks [entity] under the manager monitor if it is still placed; a tick nested in another runs after it. */
    internal fun tick(entity: BlockEntity) = synchronized(manager) {
        ticking.addLast(entity)
        if (ticking.size > 1) return
        try {
            while (ticking.isNotEmpty()) {
                tickPlaced(ticking.first())
                ticking.removeFirst()
            }
        } finally {
            ticking.clear()
        }
    }

    private fun tickPlaced(entity: BlockEntity) {
        val world = manager.world
        val position = entity.position
        if (!world.runsNormally || world.border.isOutside(position)) return
        val chunk = manager.placed(position.chunkPosition) ?: return
        val state = chunk[position.inChunkPosition] ?: return
        if (chunk.getBlockEntity(position.inChunkPosition) === entity && entity.accepts(state)) entity.tick()
    }

    /** [section] got a block entity; called by any thread, after the entity is stored. */
    internal fun track(section: ChunkSection) {
        occupied += section
    }

    /** All chunks are gone. */
    internal fun clear() = occupied.clear()

    /** The sections of the stored chunks that hold block entities. */
    fun due(): List<ChunkSection> {
        val due = ArrayList<ChunkSection>(occupied.size)
        for (section in occupied) {
            if (isDue(section)) {
                due += section
                continue
            }
            occupied -= section
            if (isDue(section)) occupied += section // got one between the check and the removal
        }
        return due
    }

    private fun isDue(section: ChunkSection) = section.entities.occupied && manager.placed(section.chunk.position) === section.chunk

    /** Ticks the block entities of all chunks in the order they were created. */
    fun tick() {
        val entities = ArrayList<BlockEntity>()
        for (section in due()) section.entities.collect(entities)
        entities.sortBy { it.order }
        for (entity in entities) tick(entity)
    }
}
