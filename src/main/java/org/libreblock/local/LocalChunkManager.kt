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

package org.libreblock.local

import org.libreblock.data.world.chunk.ChunkUtil.isInViewDistance
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.local.generator.ChunkBuilder
import org.libreblock.local.generator.ChunkGenerator
import org.libreblock.local.storage.WorldStorage
import org.libreblock.protocol.network.session.play.PlaySession

class LocalChunkManager(
    val session: PlaySession,
    val storage: WorldStorage,
    val generator: ChunkGenerator,
) {
    private var previous = ChunkPosition(-1, -1)

    /** The startup refresh runs on a pool thread and movement refreshes on the network thread; they share the storage slots, so they run one at a time. */
    @Synchronized
    fun update() {
        val position = session.player.physics.positionInfo.chunkPosition
        if (position == previous) return
        previous = position
        forceUpdate(position)
    }

    @Synchronized
    fun forceUpdate(position: ChunkPosition = session.player.physics.positionInfo.chunkPosition) {
        val distance = session.profiles.block.viewDistance

        // TODO: This is rather slow and only catches the player, but works
        unloadAll(position, distance)
        session.world.chunks.setCenter(position)
        session.world.chunks.setRadius(distance)
        load(position, distance)
    }


    private fun unloadAll(center: ChunkPosition, distance: Int) {
        session.world.lock.lock()
        val unload: MutableSet<ChunkPosition> = mutableSetOf()
        for ((position, _) in session.world.chunks.chunks.unsafe) {
            if (position.isInViewDistance(distance, center)) continue
            unload += position
        }
        session.world.lock.unlock()
        for (position in unload) {
            session.world.chunks.unload(position)
        }
    }

    private fun load(center: ChunkPosition, distance: Int) {
        for (x in center.x - distance..center.x + distance) {
            for (z in center.z - distance..center.z + distance) {
                val position = ChunkPosition(x, z)
                val chunk = session.world.chunks[position]
                if (chunk != null) continue

                val builder = ChunkBuilder(session.world, position)

                generator.generate(builder)

                session.world.chunks.update(position, builder.toData(), false)
            }
        }
    }
}
