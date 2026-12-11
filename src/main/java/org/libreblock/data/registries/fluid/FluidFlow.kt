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

package org.libreblock.data.registries.fluid

import de.bixilon.kmath.vec.vec3.d.MVec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.FluidStates.fluidKind
import org.libreblock.data.registries.fluid.FluidStates.height
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.math.sqrt

/** The flow vector of a fluid state, see spec `fluid/client-rendering` rule 19. */
object FluidFlow {
    val BLOCKS_FLUID_FLOW = minecraft("blocks_fluid_flow")
    private val HORIZONTAL = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)
    private val ICE = setOf(minecraft("ice"), minecraft("frosted_ice"), minecraft("brittle_ice"))
    private const val EPSILON = 1.0E-5f

    /** Block states around the fluid, by offset from it. */
    fun interface Blocks {
        operator fun get(x: Int, y: Int, z: Int): BlockState?
    }

    fun flow(content: FluidContent, blocks: Blocks, blocksFlow: (BlockState) -> Boolean, result: MVec3d) {
        result.x = 0.0; result.y = 0.0; result.z = 0.0
        if (content.empty) return
        val height = content.height
        var x = 0.0
        var z = 0.0
        for (direction in HORIZONTAL) {
            val dx = direction.vector.x
            val dz = direction.vector.z
            val neighbour = blocks[dx, 0, dz]
            val fluid = neighbour.fluidContent
            if (!fluid.empty && fluid.kind != content.kind) continue
            val own = fluid.height
            var delta = 0.0f
            if (own == 0.0f) {
                if (neighbour == null || !blocksFlow(neighbour)) {
                    val below = blocks[dx, -1, dz].fluidContent
                    if ((below.empty || below.kind == content.kind) && below.height > 0.0f) delta = height - (below.height - MAX_HEIGHT)
                }
            } else if (own > 0.0f) {
                delta = height - own
            }
            if (delta != 0.0f) {
                x += dx * delta
                z += dz * delta
            }
        }
        result.x = x; result.z = z
        if (content.falling) {
            for (direction in HORIZONTAL) {
                val dx = direction.vector.x
                val dz = direction.vector.z
                if (!isWall(content, blocks[dx, 0, dz], direction) && !isWall(content, blocks[dx, 1, dz], direction)) continue
                normalize(result)
                result.y -= 6.0
                break
            }
        }
        normalize(result)
    }

    private fun isWall(content: FluidContent, state: BlockState?, direction: Directions): Boolean {
        if (state == null || state.fluidKind == content.kind) return false
        if (state.block.identifier in ICE) return false
        return state.stateFlags?.isFaceSturdy(direction) ?: (BlockStateFlags.FULL_COLLISION in state.flags)
    }

    private fun normalize(vector: MVec3d) {
        val length = sqrt(vector.x * vector.x + vector.y * vector.y + vector.z * vector.z)
        if (length < EPSILON.toDouble()) {
            vector.x = 0.0; vector.y = 0.0; vector.z = 0.0
            return
        }
        vector.x /= length; vector.y /= length; vector.z /= length
    }

    const val MAX_HEIGHT = 8 / 9.0f
}
