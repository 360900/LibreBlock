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

package org.libreblock.data.world.iterator

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition

/** Reads blocks next to each other without looking up their chunk every time. For one short use: it does not see chunks that load or unload meanwhile. */
class ChunkCursor(private val world: World) {
    private var position = ChunkPosition.EMPTY
    private var chunk: Chunk? = null
    private var read = false

    operator fun get(position: BlockPosition): BlockState? {
        val chunkPosition = position.chunkPosition
        if (!read || chunkPosition != this.position) {
            chunk = world.chunks[chunkPosition]
            this.position = chunkPosition
            read = true
        }
        return chunk?.get(position.inChunkPosition)
    }
}
