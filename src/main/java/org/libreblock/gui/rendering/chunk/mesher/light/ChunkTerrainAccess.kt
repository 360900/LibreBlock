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

package org.libreblock.gui.rendering.chunk.mesher.light

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.gui.rendering.chunk.sections.SectionSnapshot

class ChunkTerrainAccess(
    val chunk: Chunk,
    private val snapshot: SectionSnapshot? = null,
) : TerrainLightAccess {
    private val world = chunk.world.dimension

    private fun chunk(x: Int, z: Int): Chunk? {
        val dx = (x shr 4) - chunk.position.x
        val dz = (z shr 4) - chunk.position.z
        if (dx == 0 && dz == 0) return chunk
        return chunk.neighbours.traceChunk(ChunkPosition(dx, dz))
    }

    override fun state(x: Int, y: Int, z: Int): BlockState? {
        if (y < world.minY || y > world.maxY) return null
        snapshot?.let { return it.state(x, y, z) }
        return chunk(x, z)?.get(InChunkPosition(x and 0x0F, y, z and 0x0F))
    }

    override fun light(x: Int, y: Int, z: Int): Int {
        val y = y.coerceIn(world.minY - 16, world.maxY + 16)
        return chunk(x, z)?.light?.get(InChunkPosition(x and 0x0F, y, z and 0x0F))?.index ?: 0
    }
}
