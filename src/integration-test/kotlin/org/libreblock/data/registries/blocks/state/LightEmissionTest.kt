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

package org.libreblock.data.registries.blocks.state

import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Spec `block/properties`, Light emission: the luminance of the loaded 26.4 block states. */
@Test(groups = ["registries"])
class LightEmissionTest {

    private fun light(name: String, values: String = ""): Int {
        val block = BlockStateTable[minecraft(name)]!!
        val defaults = block.schema.values(block.default - block.base)
        val properties = defaults + values.split(",").filter { it.isNotEmpty() }.associate { it.substringBefore("=") to it.substringAfter("=") }
        return CreativeTestUtil.vanilla.blockState.forceGet(block.state(properties))!!.luminance
    }

    fun `redstone lamp`() {
        assertEquals(light("redstone_lamp", "lit=true"), 15)
        assertEquals(light("redstone_lamp", "lit=false"), 0)
    }

    fun `copper bulbs`() {
        assertEquals(listOf("copper_bulb", "exposed_copper_bulb", "weathered_copper_bulb", "oxidized_copper_bulb").map { light(it, "lit=true") }, listOf(15, 12, 8, 4))
        assertEquals(light("waxed_weathered_copper_bulb", "lit=true"), 8)
        assertEquals(light("waxed_weathered_copper_bulb", "lit=false"), 0)
        assertEquals(light("copper_bulb", "lit=false,powered=true"), 0)
    }

    fun `state dependent`() {
        assertEquals(light("redstone_torch", "lit=true"), 7)
        assertEquals(light("redstone_wall_torch", "lit=false"), 0)
        assertEquals(light("redstone_ore", "lit=true"), 9)
        assertEquals(light("candle", "candles=3,lit=true"), 9)
        assertEquals(light("sea_pickle", "pickles=4,waterlogged=true"), 15)
        assertEquals(light("sea_pickle", "pickles=4,waterlogged=false"), 0)
        assertEquals((0..4).map { light("respawn_anchor", "charges=$it") }, listOf(0, 3, 7, 11, 15))
        assertEquals(light("light", "level=9"), 9)
        assertEquals(light("vault", "vault_state=unlocking"), 12)
        assertEquals(light("trial_spawner", "trial_spawner_state=cooldown"), 0)
    }

    fun constant() {
        assertEquals(light("sea_lantern"), 15)
        assertEquals(light("glowstone"), 15)
        assertEquals(light("sculk_sensor"), 1)
        assertEquals(light("stone"), 0)
        assertEquals(light("redstone_block"), 0)
    }
}
