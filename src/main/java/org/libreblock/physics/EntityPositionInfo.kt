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

package org.libreblock.physics

import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.physics.entities.EntityPhysics

class EntityPositionInfo(
    val revision: Int,
    val chunkPosition: ChunkPosition,
    val eyePosition: BlockPosition,
    val position: BlockPosition,

    val chunk: Chunk?,
    val state: BlockState?,
    val velocityState: BlockState?,
) {
    val biome: Biome? get() {
        val chunk = chunk ?: return null
        return chunk.world.biomes.lookupAccessor(chunk, position.inChunkPosition)
    }

    companion object {
        const val VELOCITY_POSITION_OFFSET = 0.5000001
        val EMPTY = EntityPositionInfo(-1, ChunkPosition.EMPTY, BlockPosition.EMPTY, BlockPosition.EMPTY, null, null, null)


        fun of(physics: EntityPhysics<*>, previous: EntityPositionInfo = EMPTY): EntityPositionInfo {
            val position = physics.position
            val world = physics.entity.session.world

            // a server can send any position: not-a-number counts as block 0, everything outside as the outermost block
            val x = position.x.coerceIn(BlockPosition.MIN_X.toDouble(), BlockPosition.MAX_X.toDouble()).floor
            val z = position.z.coerceIn(BlockPosition.MIN_Z.toDouble(), BlockPosition.MAX_Z.toDouble()).floor
            val chunkPosition = BlockPosition(x, 0, z).chunkPosition

            val revision = world.chunks.revision
            val dx = chunkPosition.x - previous.chunkPosition.x
            val dz = chunkPosition.z - previous.chunkPosition.z
            var chunk = if (previous.revision == revision && dx in -1..1 && dz in -1..1) previous.chunk?.neighbours?.traceChunk(ChunkPosition(dx, dz)) else null

            if (chunk == null) {
                chunk = world.chunks.chunks[chunkPosition]
            }

            if (!position.y.isFinite() || position.y - VELOCITY_POSITION_OFFSET < BlockPosition.MIN_Y || position.y > BlockPosition.MAX_Y) {
                // invalid height; can easily happen when you fly around
                val blockPosition = BlockPosition(x, position.y.coerceIn(BlockPosition.MIN_Y.toDouble(), BlockPosition.MAX_Y.toDouble()).floor, z)

                return EntityPositionInfo(revision, chunkPosition, blockPosition, blockPosition, chunk, null, null)
            }


            val blockPosition = BlockPosition(x, position.y.floor, z)
            val eyePosition = BlockPosition(x, (position.y + physics.entity.eyeHeight).floor.clampY(), z)


            val block = chunk?.get(blockPosition.inChunkPosition)
            val velocityBlock = chunk?.get(blockPosition.with(y = (position.y - VELOCITY_POSITION_OFFSET).floor).inChunkPosition)

            return EntityPositionInfo(revision, chunkPosition, eyePosition, blockPosition, chunk, block, velocityBlock)
        }
    }
}
