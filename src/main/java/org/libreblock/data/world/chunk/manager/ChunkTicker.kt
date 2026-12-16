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

import de.bixilon.kutil.collections.iterator.AsyncIteration.async
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.pool.ThreadPool
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.world.chunk.ChunkUtil.isInViewDistance
import org.libreblock.data.world.positions.ChunkPosition

class ChunkTicker(val manager: ChunkManager) {
    private val ticking = ArrayDeque<BlockEntity>()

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
        val chunk = manager.chunks.unsafe[position.chunkPosition] ?: return
        val state = chunk[position.inChunkPosition] ?: return
        if (chunk.getBlockEntity(position.inChunkPosition) === entity && entity.accepts(state)) entity.tick()
    }

    fun tick(simulationDistance: Int, cameraPosition: ChunkPosition) {
        val chunks = manager.world.lock.acquired { manager.chunks.unsafe.values.filter { it.position.isInViewDistance(simulationDistance, cameraPosition) } }
        // Workers take the monitor, so its owner ticks inline.
        if (Thread.holdsLock(manager)) chunks.forEach { it.tick() } else chunks.async(priority = ThreadPool.Priorities.HIGH) { it.tick() }
    }
}
