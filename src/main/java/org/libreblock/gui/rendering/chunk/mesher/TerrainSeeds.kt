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

package org.libreblock.gui.rendering.chunk.mesher

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.building.DoorBlock
import org.libreblock.data.registries.blocks.types.building.plants.DoublePlant
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.property

object TerrainSeeds {
    private const val OFFSET_STEPS = 15.0f
    private const val OFFSET_CENTER = 7

    /** The position whose seed chooses the parts of [state] at [position] */
    fun seedPosition(state: BlockState, position: BlockPosition): BlockPosition {
        val block = state.block
        if (block is DoorBlock || block is DoublePlant) {
            return if (property(state, "half") == "upper") position.minusY() else position
        }
        if (block.identifier.path.endsWith("_bed") && property(state, "part") == "foot") {
            return when (property(state, "facing")) {
                "north" -> position.minusZ()
                "south" -> position.plusZ()
                "west" -> position.minusX()
                "east" -> position.plusX()
                else -> position
            }
        }
        return position
    }

    /** Quantizes a random offset component to 1/15 block, as stored in the mesh */
    fun quantize(offset: Float): Float {
        val stored = Math.round(offset * OFFSET_STEPS) + OFFSET_CENTER
        return (stored - OFFSET_CENTER) / OFFSET_STEPS
    }
}
