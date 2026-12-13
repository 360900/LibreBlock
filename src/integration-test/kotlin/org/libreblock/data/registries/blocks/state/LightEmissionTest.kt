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

    fun `test vectors`() {
        assertEquals(light("candle", "candles=3,lit=false"), 0)
        assertEquals((1..3).map { light("respawn_anchor", "charges=$it") }, listOf(3, 7, 11))
        assertEquals(listOf(light("trial_spawner", "trial_spawner_state=waiting_for_players"), light("trial_spawner", "trial_spawner_state=cooldown")), listOf(4, 0))
        assertEquals(light("glow_lichen", "down=true,up=false,north=false,east=false,south=false,west=false"), 7)
        assertEquals(light("glow_lichen", "down=false,up=false,north=false,east=false,south=false,west=false"), 0)
    }

    fun `every state matches the emission table`() {
        val wrong = BlockStateTable.blocks.flatMap { block ->
            block.states.mapNotNull { id ->
                val values = block.schema.values(id - block.base)
                val expected = expected(block.identifier.path, values)
                val actual = CreativeTestUtil.vanilla.blockState.forceGet(id)!!.luminance
                if (actual == expected) null else "${block.identifier}$values: $actual, expected $expected"
            }
        }
        assertEquals(wrong, emptyList<String>())
    }

    private companion object {
        val CONSTANT = mapOf(
            "lava" to 15, "fire" to 15, "soul_fire" to 10, "brown_mushroom" to 1, "torch" to 14, "wall_torch" to 14, "soul_torch" to 10, "soul_wall_torch" to 10,
            "copper_torch" to 14, "copper_wall_torch" to 14, "glowstone" to 15, "nether_portal" to 11, "jack_o_lantern" to 15, "enchanting_table" to 7, "brewing_stand" to 1,
            "lava_cauldron" to 15, "end_portal" to 15, "end_portal_frame" to 1, "dragon_egg" to 1, "ender_chest" to 7, "beacon" to 15, "sea_lantern" to 15, "end_rod" to 14,
            "end_gateway" to 15, "magma_block" to 3, "conduit" to 15, "lantern" to 15, "soul_lantern" to 10, "shroomlight" to 15, "crying_obsidian" to 10, "ice_crystal" to 4,
            "amethyst_cluster" to 5, "large_amethyst_bud" to 4, "medium_amethyst_bud" to 2, "small_amethyst_bud" to 1, "sculk_sensor" to 1, "calibrated_sculk_sensor" to 1,
            "sculk_catalyst" to 6, "ochre_froglight" to 15, "verdant_froglight" to 15, "pearlescent_froglight" to 15, "firefly_bush" to 2,
        ) + listOf("", "exposed_", "weathered_", "oxidized_").flatMap { listOf("${it}copper_lantern" to 15, "waxed_${it}copper_lantern" to 15) }
        val LIT = mapOf(
            "furnace" to 13, "smoker" to 13, "blast_furnace" to 13, "redstone_ore" to 9, "deepslate_redstone_ore" to 9, "redstone_torch" to 7, "redstone_wall_torch" to 7,
            "redstone_lamp" to 15, "campfire" to 15, "soul_campfire" to 10,
        ) + listOf("" to 15, "exposed_" to 12, "weathered_" to 8, "oxidized_" to 4).flatMap { (stage, light) -> listOf("${stage}copper_bulb" to light, "waxed_${stage}copper_bulb" to light) }
        val COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")
        val CANDLES = setOf("candle") + COLORS.map { "${it}_candle" }
        val CANDLE_CAKES = setOf("candle_cake") + COLORS.map { "${it}_candle_cake" }
        val FACES = listOf("north", "east", "south", "west", "up", "down")
        val SPAWNER = mapOf("inactive" to 0, "waiting_for_players" to 4, "active" to 8, "waiting_for_reward_ejection" to 8, "ejecting_reward" to 8, "cooldown" to 0)
        val VAULT = mapOf("inactive" to 6, "active" to 12, "unlocking" to 12, "ejecting" to 12)

        fun expected(block: String, values: Map<String, String>): Int {
            val lit = values["lit"] == "true"
            CONSTANT[block]?.let { return it }
            LIT[block]?.let { return if (lit) it else 0 }
            return when (block) {
                in CANDLE_CAKES -> if (lit) 3 else 0
                in CANDLES -> if (lit) 3 * values["candles"]!!.toInt() else 0
                "sea_pickle" -> if (values["waterlogged"] == "true") 3 + 3 * values["pickles"]!!.toInt() else 0
                "glow_lichen" -> if (FACES.any { values[it] == "true" }) 7 else 0
                "light" -> values["level"]!!.toInt()
                "respawn_anchor" -> values["charges"]!!.toInt() * 15 / 4
                "cave_vines", "cave_vines_plant" -> if (values["berries"] == "true") 14 else 0
                "trial_spawner" -> SPAWNER[values["trial_spawner_state"]]!!
                "vault" -> VAULT[values["vault_state"]]!!
                else -> 0
            }
        }
    }
}
