/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.mesher.fluid

import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.LegacySolid
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.fluid.FluidFlow
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.FluidStates.height

/** Fluid corner heights, see spec `fluid/client-rendering` rules 13 and 14. Corners are ordered north-west, south-west, south-east, north-east. */
object FluidCornerHeightUtil {
    const val NW = 0
    const val SW = 1
    const val SE = 2
    const val NE = 3

    fun BlockState?.isLegacySolid(): Boolean {
        if (isAir()) return false
        stateFlags?.let { return it.legacySolid }
        return LegacySolid.forced(block.identifier) ?: (BlockStateFlags.FULL_COLLISION in flags)
    }

    /** The height input of the block at the offset ([x], 0, [z]) for [content]. */
    fun height(blocks: FluidFlow.Blocks, x: Int, z: Int, content: FluidContent): Float {
        val state = blocks[x, 0, z]
        val neighbour = state.fluidContent
        if (content.sameFluid(neighbour)) return if (content.sameFluid(blocks[x, 1, z].fluidContent)) 1.0f else neighbour.height
        return if (state.isLegacySolid()) -1.0f else 0.0f
    }

    fun updateCornerHeights(blocks: FluidFlow.Blocks, content: FluidContent, corners: FloatArray) {
        val self = height(blocks, 0, 0, content)
        if (self >= 1.0f) {
            corners.fill(1.0f)
            return
        }
        val north = height(blocks, 0, -1, content)
        val south = height(blocks, 0, 1, content)
        val west = height(blocks, -1, 0, content)
        val east = height(blocks, 1, 0, content)
        corners[NW] = corner(blocks, content, self, north, west, -1, -1)
        corners[SW] = corner(blocks, content, self, south, west, -1, 1)
        corners[SE] = corner(blocks, content, self, south, east, 1, 1)
        corners[NE] = corner(blocks, content, self, north, east, 1, -1)
    }

    private fun corner(blocks: FluidFlow.Blocks, content: FluidContent, self: Float, z: Float, x: Float, dx: Int, dz: Int): Float {
        if (x >= 1.0f || z >= 1.0f) return 1.0f
        val average = Average()
        if (x > 0.0f || z > 0.0f) {
            val diagonal = height(blocks, dx, dz, content)
            if (diagonal >= 1.0f) return 1.0f
            average += diagonal
        }
        average += self
        average += x
        average += z
        return average.sum / average.weight
    }

    private class Average {
        var sum = 0.0f
        var weight = 0.0f

        operator fun plusAssign(value: Float) {
            if (value >= 0.8f) {
                sum += value * 10.0f; weight += 10.0f
            } else if (value >= 0.0f) {
                sum += value; weight += 1.0f
            }
        }
    }
}
