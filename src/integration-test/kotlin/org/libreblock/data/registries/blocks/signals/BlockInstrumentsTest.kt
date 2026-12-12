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

package org.libreblock.data.registries.blocks.signals

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** block/signals-pushable test vectors, Part B. */
@Test(groups = ["block"])
class BlockInstrumentsTest {
    private val registries: Registries get() = CreativeTestUtil.vanilla

    private fun s(name: String?): BlockState? = name?.let { registries.block[minecraft(it)]!!.states.default }

    private fun below(vararg expected: Pair<String?, String>) {
        for ((block, instrument) in expected) assertEquals(BlockInstruments.at(null, s(block)), instrument, "below $block")
    }

    fun `block below`() {
        below("stone" to "basedrum", "oak_planks" to "bass", "sand" to "snare", "glass" to "hat", "white_wool" to "guitar")
        below("gold_block" to "bell", "iron_block" to "iron_xylophone", "bone_block" to "xylophone", "clay" to "flute", "soul_sand" to "cow_bell")
        below("glowstone" to "pling", "pumpkin" to "didgeridoo", "emerald_block" to "bit", "hay_block" to "banjo", "packed_ice" to "chime")
        below(null to "harp", "air" to "harp", "void_air" to "harp", "dirt" to "harp", "ice" to "harp", "carved_pumpkin" to "harp", "redstone_block" to "harp", "diamond_block" to "harp")
        below("copper_block" to "trumpet", "waxed_exposed_cut_copper_slab" to "trumpet_exposed", "weathered_chiseled_copper" to "trumpet_weathered", "oxidized_copper" to "trumpet_oxidized")
        below("copper_ore" to "basedrum", "copper_door" to "harp", "lightning_rod" to "harp", "copper_grate" to "harp")
        below("oak_button" to "harp", "oak_pressure_plate" to "bass", "stone_pressure_plate" to "basedrum", "polished_blackstone_button" to "harp")
        below("petrified_oak_slab" to "basedrum", "oak_slab" to "bass", "tuff_brick_wall" to "basedrum", "mossy_cobblestone_wall" to "basedrum", "snow_bricks" to "harp")
        below("white_concrete" to "basedrum", "white_concrete_powder" to "snare", "white_concrete_slab" to "basedrum", "tinted_glass" to "hat", "heavy_core" to "snare")
        below("tube_coral_block" to "basedrum", "tube_coral_fan" to "harp", "dead_tube_coral_fan" to "basedrum", "mangrove_roots" to "bass", "muddy_mangrove_roots" to "harp")
        below("infested_stone" to "harp", "note_block" to "bass", "beacon" to "hat", "brittle_ice" to "chime", "icicle" to "chime")
    }

    fun heads() {
        assertEquals(BlockInstruments.at(s("zombie_head"), s("stone")), "zombie")
        assertEquals(BlockInstruments.at(s("player_head"), s("oak_planks")), "custom_head")
        assertEquals(BlockInstruments.at(s("zombie_wall_head"), s("stone")), "basedrum")
        assertEquals(BlockInstruments.at(null, s("skeleton_skull")), "harp")
        assertEquals(BlockInstruments.at(s("creeper_head"), s("dragon_head")), "creeper")
        assertEquals(BlockInstruments.at(s("stone"), s("oak_planks")), "bass")
        assertEquals(BlockInstruments.at(s("gold_block"), null), "harp")
        val heads = mapOf(
            "zombie_head" to "zombie", "skeleton_skull" to "skeleton", "creeper_head" to "creeper", "dragon_head" to "dragon",
            "wither_skeleton_skull" to "wither_skeleton", "piglin_head" to "piglin", "player_head" to "custom_head",
        )
        assertEquals(BlockInstruments.HEADS, heads)
        for ((head, instrument) in heads) {
            assertEquals(BlockInstruments.of(s(head)), instrument)
            assertEquals(BlockInstruments.at(s(head), s("stone")), instrument)
            assertEquals(BlockInstruments.at(null, s(head)), "harp")
        }
        for (wall in listOf("zombie_wall_head", "skeleton_wall_skull", "creeper_wall_head", "dragon_wall_head", "wither_skeleton_wall_skull", "piglin_wall_head", "player_wall_head")) {
            assertEquals(BlockInstruments.of(s(wall)), "harp")
        }
    }

    fun `harp blocks`() {
        val harp = listOf(
            "ice", "blue_ice", "frosted_ice", "snow_block", "snow_bricks", "snow_brick_stairs", "snow_brick_slab", "snow_brick_wall", "packed_mud", "mud", "dirt", "lapis_block", "diamond_block",
            "redstone_block", "netherite_block", "amethyst_block", "soul_soil", "melon", "carved_pumpkin", "jack_o_lantern", "tnt", "target", "muddy_mangrove_roots", "oak_leaves",
            "infested_cobblestone", "stone_button", "light_weighted_pressure_plate", "heavy_weighted_pressure_plate", "piston", "sticky_piston", "hopper", "cauldron", "anvil", "iron_door",
            "iron_trapdoor", "iron_bars", "copper_trapdoor", "copper_bulb", "copper_chest", "copper_bars", "copper_chain", "copper_lantern", "tube_coral", "tube_coral_fan",
            "nether_wart_block", "warped_wart_block", "shroomlight", "honeycomb_block", "ochre_froglight", "sculk", "sculk_sensor",
        )
        for (block in harp) assertEquals(BlockInstruments.of(s(block)), "harp", block)
    }

    /** The row counts of the Instrument table; every listed id is a 26.4 block. */
    fun `table counts`() {
        val counts = BlockInstruments.BLOCKS.values.groupingBy { it }.eachCount()
        val expected = mapOf(
            "basedrum" to 366, "bass" to 277, "snare" to 22, "hat" to 38, "guitar" to 48, "chime" to 9, "bell" to 1, "iron_xylophone" to 1, "xylophone" to 1, "flute" to 1, "cow_bell" to 1,
            "pling" to 1, "didgeridoo" to 1, "bit" to 1, "banjo" to 1, "trumpet" to 10, "trumpet_exposed" to 10, "trumpet_weathered" to 10, "trumpet_oxidized" to 10,
        )
        assertEquals(counts, expected)
        assertEquals(BlockInstruments.BLOCKS.size + BlockInstruments.HEADS.size, 816)
        val missing = (BlockInstruments.BLOCKS.keys + BlockInstruments.HEADS.keys).filter { registries.block[minecraft(it)] == null }
        assertEquals(missing, emptyList<String>())
        val values = (BlockInstruments.BLOCKS.values + BlockInstruments.HEADS.values + BlockInstruments.HARP).toSet()
        assertEquals(values.size, 27)
        val note = registries.block[minecraft("note_block")]!!.states.default
        val property = note.properties.keys.first { it.name == "instrument" }
        assertEquals(values.filter { (note.block.states as PropertyStateManager).value(property, it) == null }, emptyList<String>())
    }
}
