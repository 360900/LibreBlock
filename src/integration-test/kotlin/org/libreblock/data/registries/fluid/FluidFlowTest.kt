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
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.EAST
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.NORTH
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.ORIGIN
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.SOUTH
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.STONE
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.WATER
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.WEST
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.lookup
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.state
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.water
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["fluid_rendering"], dependsOnGroups = ["block", "fluid"])
class FluidFlowTest {
    private val falling by lazy { water(8) }

    private fun flow(blocks: Map<BlockPosition, BlockState>, origin: BlockPosition = ORIGIN): List<Double> {
        val shifted = blocks.mapKeys { BlockPosition(it.key.x - origin.x, it.key.y - origin.y, it.key.z - origin.z) }
        val result = MVec3d()
        FluidFlow.flow(blocks[origin]!!.fluidContent, shifted.lookup(), { it.block.identifier.path.endsWith("_sign") }, result)
        return listOf(result.x, result.y, result.z)
    }

    private fun floor(positions: List<BlockPosition>) = positions.associate { BlockPosition(it.x, it.y - 1, it.z) to STONE }

    fun `level 7 next to a source`() {
        assertEquals(flow(mapOf(ORIGIN to water(1), WEST to WATER) + floor(listOf(ORIGIN, NORTH, SOUTH, EAST, WEST))), listOf(1.0, 0.0, 0.0))
    }

    fun `drop off`() {
        val source = BlockPosition(0, 1, 0)
        val blocks = mapOf(source to WATER, BlockPosition(1, 0, 0) to falling, BlockPosition(0, 1, -1) to STONE, BlockPosition(0, 1, 1) to STONE, BlockPosition(-1, 1, 0) to STONE)
        assertEquals(flow(blocks, source), listOf(1.0, 0.0, 0.0))
    }

    fun `sign blocks the drop off`() {
        val source = BlockPosition(0, 1, 0)
        val blocks = mapOf(source to WATER, BlockPosition(1, 1, 0) to state("oak_sign", "waterlogged" to false), BlockPosition(1, 0, 0) to falling, BlockPosition(0, 1, -1) to STONE, BlockPosition(0, 1, 1) to STONE, BlockPosition(-1, 1, 0) to STONE)
        assertEquals(flow(blocks, source), listOf(0.0, 0.0, 0.0))
    }

    fun `falling next to a wall`() {
        val result = flow(mapOf(ORIGIN to falling, EAST to water(1), NORTH to STONE))
        assertEquals(result[0], 0.164399, 1.0E-6)
        assertEquals(result[1], -0.986394, 1.0E-6)
        assertEquals(result[2], 0.0)
    }

    fun `ice is no wall`() {
        assertEquals(flow(mapOf(ORIGIN to falling, EAST to water(1), NORTH to state("ice"))), listOf(1.0, 0.0, 0.0))
    }

    fun `packed ice is a wall`() {
        assertEquals(flow(mapOf(ORIGIN to falling, NORTH to state("packed_ice")))[1], -1.0)
    }

    fun `falling without horizontal flow`() {
        assertEquals(flow(mapOf(ORIGIN to falling, NORTH to STONE)), listOf(0.0, -1.0, 0.0))
    }

    fun `fluid states`() {
        assertEquals(WATER.fluidContent.level, 8)
        assertEquals(WATER.fluidContent.source, true)
        assertEquals(water(1).fluidContent.level, 7)
        assertEquals(falling.fluidContent.falling, true)
        assertEquals(state("oak_slab", "waterlogged" to true).fluidContent, org.libreblock.data.registries.blocks.flags.FluidContent.WATER_SOURCE)
        with(FluidStates) { assertEquals(WATER.fluidContent.height, 0.8888889f) }
    }
}
