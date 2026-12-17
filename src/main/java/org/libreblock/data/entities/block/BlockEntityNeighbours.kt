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

package org.libreblock.data.entities.block

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition

/** The block entity changed step (block/entities, Block entity changed step). */
object BlockEntityNeighbours {
    private val HORIZONTAL = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)

    fun changed(world: World, position: BlockPosition) {
        val level = BlockSurvival.WorldLevel(world)
        for (direction in HORIZONTAL) {
            val neighbour = position + direction
            if (world.chunks[neighbour.chunkPosition] == null) continue
            val state = world[neighbour]
            if (state?.block?.identifier?.path == "comparator") {
                world.reactToNeighbourChange(neighbour, state)
                continue
            }
            if (!with(BlockSurvival) { level.conductor(state, neighbour) }) continue
            val further = neighbour + direction
            val comparator = world[further] ?: continue
            if (comparator.block.identifier.path == "comparator") world.reactToNeighbourChange(further, comparator)
        }
    }
}
