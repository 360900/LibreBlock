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

package org.libreblock.gui.rendering.sky.weather

import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The light of a weather column, read over the sampled block. */
@Test(groups = ["registries"])
class WeatherLightTest {

    private fun state(name: String, values: String = ""): BlockState {
        val block = BlockStateTable[minecraft(name)]!!
        val defaults = block.schema.values(block.default - block.base)
        val properties = defaults + values.split(",").filter { it.isNotEmpty() }.associate { it.substringBefore("=") to it.substringAfter("=") }
        return CreativeTestUtil.vanilla.blockState.forceGet(block.state(properties))!!
    }

    private fun light(state: BlockState?, block: Int, sky: Int) = WeatherRenderer.light(state, LightLevel(block, sky)).let { it.block to it.sky }

    fun `magma block column is full bright`() {
        assertEquals(light(state("magma_block"), 0, 4), 15 to 15)
        assertEquals(light(state("magma_block"), 9, 0), 15 to 15)
    }

    fun `active sculk sensor column is full bright`() {
        assertEquals(light(state("sculk_sensor", "sculk_sensor_phase=active"), 2, 0), 15 to 15)
        assertEquals(light(state("calibrated_sculk_sensor", "sculk_sensor_phase=active"), 0, 6), 15 to 15)
    }

    fun `inactive sculk sensor column raises block light to its emission`() {
        assertEquals(light(state("sculk_sensor", "sculk_sensor_phase=inactive"), 0, 7), 1 to 7)
        assertEquals(light(state("sculk_sensor", "sculk_sensor_phase=cooldown"), 0, 7), 1 to 7)
        assertEquals(light(state("sculk_sensor", "sculk_sensor_phase=inactive"), 5, 7), 5 to 7)
    }

    fun `non emissive columns keep the engine light`() {
        assertEquals(light(state("glowstone"), 3, 9), 15 to 9)
        assertEquals(light(state("stone"), 3, 9), 3 to 9)
        assertEquals(light(null, 3, 9), 3 to 9)
    }
}
