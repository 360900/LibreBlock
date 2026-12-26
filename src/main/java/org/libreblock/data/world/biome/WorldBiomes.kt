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

package org.libreblock.data.world.biome

import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.World
import org.libreblock.data.world.biome.accessor.BiomeAccessor
import org.libreblock.data.world.biome.accessor.SourceBiomeAccessor
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.gui.rendering.tint.sampler.BiomeTintCache

class WorldBiomes(val world: World) {
    val accessor: BiomeAccessor = SourceBiomeAccessor
    val tints = BiomeTintCache()

    operator fun get(position: BlockPosition): Biome? {
        val chunk = world.chunks[position.chunkPosition] ?: return world.session.registries.biome[PLAINS]
        val dimension = world.dimension
        val y = position.y.coerceIn(dimension.minY, dimension.maxY)
        return get(chunk, position.with(y = y).inChunkPosition)
    }

    fun get(chunk: Chunk, position: InChunkPosition): Biome? = accessor.get(chunk, position) ?: world.session.registries.biome[PLAINS]

    /** [get], reporting a malformed entry as a packet handling error instead of throwing into render or tick code. */
    fun lookup(position: BlockPosition): Biome? = try {
        get(position)
    } catch (error: NullPointerException) {
        world.failLookup(error)
        null
    }

    /** [lookup] at any height: [y] is clamped before it is packed into a position, which holds 12 bits of it. */
    fun lookup(x: Int, y: Int, z: Int): Biome? {
        val dimension = world.dimension
        return lookup(BlockPosition(x, y.coerceIn(dimension.minY, dimension.maxY), z))
    }

    fun lookup(chunk: Chunk, position: InChunkPosition): Biome? = try {
        get(chunk, position)
    } catch (error: NullPointerException) {
        world.failLookup(error)
        null
    }

    fun lookupAccessor(chunk: Chunk, position: InChunkPosition): Biome? = try {
        accessor.get(chunk, position)
    } catch (error: NullPointerException) {
        world.failLookup(error)
        null
    }

    /** Drops the block tint caches of the 3 × 3 chunks around [position] (world/biome-blending 1.4 and 1.5). */
    fun invalidateTints(position: ChunkPosition) = tints.invalidate(position.x, position.z)

    fun clearTints() = tints.invalidate()

    fun resetCache() = world.lock.locked {
        world.chunks.forEach { chunk ->
            resetCache(chunk)
        }
    }

    fun resetCache(position: ChunkPosition) {
        val chunk = world.chunks.stored(position) ?: return
        resetCache(chunk)
    }

    private fun resetCache(chunk: Chunk) {
        chunk.sections.forEach { section ->
            section.biomes.clear()
        }
    }

    private companion object {
        val PLAINS = minecraft("plains")
    }
}
