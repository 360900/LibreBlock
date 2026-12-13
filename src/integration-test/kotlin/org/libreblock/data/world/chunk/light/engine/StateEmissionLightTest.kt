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

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.state
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Spec `light/engine` 1.9 and 7.1 with the state-dependent emission of `block/properties`, Light emission. */
@Test(groups = ["light"])
class StateEmissionLightTest {

    private fun lit(id: String, lit: Boolean) = state(id).withProperties(BlockProperties.LIT to lit)

    private fun levels(state: BlockState): Pair<Int, Int> {
        val world = w()
        world[8, 8, 8] = state
        world.light.run()
        return Pair(world.light.block(8, 8, 8), world.light.block(9, 8, 8))
    }

    fun `lit states emit`() {
        assertEquals(levels(lit("redstone_lamp", true)), Pair(15, 14))
        assertEquals(levels(lit("weathered_copper_bulb", true)), Pair(8, 7))
        assertEquals(levels(lit("redstone_ore", true)), Pair(9, 8))
        assertEquals(levels(lit("furnace", true)), Pair(13, 12))
        assertEquals(levels(lit("soul_campfire", true)), Pair(10, 9))
        assertEquals(levels(lit("candle_cake", true)), Pair(3, 2))
    }

    fun `unlit states do not emit`() {
        for (id in listOf("redstone_lamp", "copper_bulb", "redstone_ore", "furnace", "campfire", "candle_cake", "redstone_torch")) assertEquals(levels(lit(id, false)), Pair(0, 0), id)
    }

    fun `candles sea pickles and respawn anchors`() {
        assertEquals(levels(lit("candle", true).withProperties(BlockProperties.CANDLES to 4)), Pair(12, 11))
        assertEquals(levels(lit("candle", false).withProperties(BlockProperties.CANDLES to 4)), Pair(0, 0))
        assertEquals(levels(state("sea_pickle").withProperties(BlockProperties.SEA_PICKLE_PICKLES to 4, BlockProperties.WATERLOGGED to true)), Pair(15, 14))
        assertEquals(levels(state("sea_pickle").withProperties(BlockProperties.SEA_PICKLE_PICKLES to 4, BlockProperties.WATERLOGGED to false)), Pair(0, 0))
        assertEquals(levels(state("respawn_anchor").withProperties(BlockProperties.RESPAWN_ANCHOR_CHARGES to 2)), Pair(7, 6))
    }

    fun `switching a lamp re-checks its light`() {
        val world = w()
        world[8, 8, 8] = lit("redstone_lamp", false)
        world.light.run()
        assertEquals(world.light.block(9, 8, 8), 0)
        world[8, 8, 8] = lit("redstone_lamp", true)
        world.light.run()
        assertEquals(world.light.block(9, 8, 8), 14)
        assertEquals(world.light.block(12, 8, 8), 11)
        world[8, 8, 8] = lit("redstone_lamp", false)
        world.light.run()
        for (x in 0..15) assertEquals(world.light.block(x, 8, 8), 0, "($x, 8, 8)")
    }
}
