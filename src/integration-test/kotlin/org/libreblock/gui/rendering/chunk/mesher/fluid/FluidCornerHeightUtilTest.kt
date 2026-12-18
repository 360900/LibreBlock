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

import de.bixilon.kutil.enums.AliasableEnum
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.fluid.FluidFlow
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["mesher"], dependsOnGroups = ["block", "fluid"])
class FluidCornerHeightUtilTest {

    private fun corners(blocks: Map<BlockPosition, BlockState>): FloatArray {
        val corners = FloatArray(4)
        FluidCornerHeightUtil.updateCornerHeights(blocks.lookup(), FluidContent.WATER_SOURCE, corners)
        return corners
    }

    fun `source surrounded by air`() {
        assertEquals(corners(mapOf(ORIGIN to WATER)), FloatArray(4) { 0.7407408f })
    }

    fun `diagonal not queried when both sides are air`() {
        val corners = corners(mapOf(ORIGIN to WATER, BlockPosition(1, 0, -1) to WATER, BlockPosition(1, 1, -1) to WATER))
        assertEquals(corners[FluidCornerHeightUtil.NE], 0.7407408f)
    }

    fun `source surrounded by stone`() {
        for (corner in corners(mapOf(ORIGIN to WATER) + sides(STONE))) assertEquals(corner, 0.8888889f, 1.0E-7f)
    }

    fun `water above`() {
        assertEquals(corners(mapOf(ORIGIN to WATER, UP to WATER)), FloatArray(4) { 1.0f })
    }

    fun `level 7 next to a source`() {
        val corners = corners(mapOf(ORIGIN to water(1), WEST to WATER, NORTH to STONE, BlockPosition(-1, 0, -1) to STONE))
        assertEquals(corners[FluidCornerHeightUtil.NW], 0.8787879f, 1.0E-7f)
    }

    fun `snow is forced not legacy solid`() {
        val corners = corners(mapOf(ORIGIN to WATER, NORTH to state("snow", "layers" to 8), WEST to STONE))
        assertEquals(corners[FluidCornerHeightUtil.NW], 0.8080808f, 1.0E-7f)
    }

    fun `cobweb is forced legacy solid`() {
        for (corner in corners(mapOf(ORIGIN to WATER) + sides(state("cobweb")))) assertEquals(corner, 0.8888889f, 1.0E-7f)
    }

    fun `powder snow has a dynamic shape`() {
        val corners = corners(mapOf(ORIGIN to WATER, NORTH to state("powder_snow"), WEST to STONE))
        assertEquals(corners[FluidCornerHeightUtil.NW], 0.8080808f, 1.0E-7f)
    }

    fun `legacy solid flag`() {
        with(FluidCornerHeightUtil) {
            assertEquals(state("oak_sign").isLegacySolid(), true)
            assertEquals(state("cobblestone_wall").isLegacySolid(), true)
            assertEquals(state("snow", "layers" to 8).isLegacySolid(), false)
            assertEquals(state("oak_slab", "type" to "bottom").isLegacySolid(), true)
            assertEquals(state("white_carpet").isLegacySolid(), false)
            assertEquals(state("oak_fence").isLegacySolid(), true)
            assertEquals(STONE.isLegacySolid(), true)
            assertEquals(null.isLegacySolid(), false)
        }
    }

    companion object {
        val ORIGIN = BlockPosition(0, 0, 0)
        val UP = BlockPosition(0, 1, 0)
        val DOWN = BlockPosition(0, -1, 0)
        val NORTH = BlockPosition(0, 0, -1)
        val SOUTH = BlockPosition(0, 0, 1)
        val WEST = BlockPosition(-1, 0, 0)
        val EAST = BlockPosition(1, 0, 0)

        fun state(id: String, vararg properties: Pair<String, Any>): BlockState {
            val states = IT.REGISTRIES.block["minecraft:$id"]!!.states
            val default = states.default
            return states.filter { state -> properties.all { (name, value) -> state.properties.entries.any { it.key.name == name && it.value.matches(value.toString()) } } }
                .minBy { state -> state.properties.count { (key, value) -> default.properties[key] != value } }
        }

        private fun Any.matches(value: String) = toString().equals(value, true) || (this is AliasableEnum && names.any { it.equals(value, true) })

        fun water(level: Int) = state("water", "level" to level)
        val WATER by lazy { water(0) }
        val STONE by lazy { state("stone") }

        fun sides(state: BlockState) = mapOf(NORTH to state, SOUTH to state, WEST to state, EAST to state)

        fun Map<BlockPosition, BlockState>.lookup() = FluidFlow.Blocks { x, y, z -> this[BlockPosition(x, y, z)] }
    }
}
