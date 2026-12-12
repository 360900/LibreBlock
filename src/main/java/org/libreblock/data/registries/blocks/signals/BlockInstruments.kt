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

import org.libreblock.data.registries.blocks.state.BlockState

/** The note block instrument of every block and the `instrument` rule, see spec `block/signals-pushable` Part B. */
object BlockInstruments {
    const val HARP = "harp"
    private val COLORS = "white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black".split(' ')
    private val WOODS = "oak spruce birch jungle acacia cherry dark_oak pale_oak mangrove poplar bamboo crimson warped".split(' ')
    private val TREES = WOODS.take(10)
    private val STAGES = listOf("", "exposed_", "weathered_", "oxidized_")

    /** Head table. */
    val HEADS = mapOf(
        "zombie_head" to "zombie", "skeleton_skull" to "skeleton", "creeper_head" to "creeper", "dragon_head" to "dragon",
        "wither_skeleton_skull" to "wither_skeleton", "piglin_head" to "piglin", "player_head" to "custom_head",
    )

    /** Instrument table: block path to instrument; every other block has harp or a head instrument. */
    val BLOCKS: Map<String, String> = HashMap<String, String>().apply {
        fun add(instrument: String, names: String) = names.split(' ').forEach { check(put(it, instrument) == null) { it } }
        fun each(instrument: String, values: List<String>, names: String) = values.forEach { add(instrument, names.replace("%", it)) }
        add("basedrum", "stone stone_stairs stone_slab smooth_stone smooth_stone_slab cobblestone cobblestone_stairs cobblestone_slab cobblestone_wall mossy_cobblestone mossy_cobblestone_stairs mossy_cobblestone_slab mossy_cobblestone_wall bedrock")
        each("basedrum", listOf("granite", "diorite", "andesite"), "% %_stairs %_slab %_wall polished_% polished_%_stairs polished_%_slab")
        add("basedrum", "stone_bricks stone_brick_stairs stone_brick_slab stone_brick_wall mossy_stone_bricks mossy_stone_brick_stairs mossy_stone_brick_slab mossy_stone_brick_wall cracked_stone_bricks chiseled_stone_bricks")
        add("basedrum", "bricks brick_stairs brick_slab brick_wall mud_bricks mud_brick_stairs mud_brick_slab mud_brick_wall")
        each("basedrum", listOf("sandstone", "red_sandstone"), "% %_stairs %_slab %_wall chiseled_% cut_% cut_%_slab smooth_% smooth_%_stairs smooth_%_slab")
        add("basedrum", "petrified_oak_slab quartz_block quartz_stairs quartz_slab chiseled_quartz_block quartz_pillar quartz_bricks smooth_quartz smooth_quartz_stairs smooth_quartz_slab")
        add("basedrum", "netherrack nether_bricks nether_brick_stairs nether_brick_slab nether_brick_wall nether_brick_fence chiseled_nether_bricks cracked_nether_bricks red_nether_bricks red_nether_brick_stairs red_nether_brick_slab red_nether_brick_wall")
        add("basedrum", "basalt polished_basalt smooth_basalt magma_block warped_nylium crimson_nylium obsidian crying_obsidian respawn_anchor")
        add("basedrum", "blackstone blackstone_stairs blackstone_slab blackstone_wall gilded_blackstone polished_blackstone polished_blackstone_stairs polished_blackstone_slab polished_blackstone_wall polished_blackstone_pressure_plate")
        add("basedrum", "polished_blackstone_bricks polished_blackstone_brick_stairs polished_blackstone_brick_slab polished_blackstone_brick_wall cracked_polished_blackstone_bricks chiseled_polished_blackstone")
        add("basedrum", "end_stone end_stone_bricks end_stone_brick_stairs end_stone_brick_slab end_stone_brick_wall end_portal_frame purpur_block purpur_stairs purpur_slab purpur_pillar")
        add("basedrum", "prismarine prismarine_stairs prismarine_slab prismarine_wall prismarine_bricks prismarine_brick_stairs prismarine_brick_slab dark_prismarine dark_prismarine_stairs dark_prismarine_slab")
        add("basedrum", "resin_block resin_bricks resin_brick_stairs resin_brick_slab resin_brick_wall chiseled_resin_bricks terracotta")
        each("basedrum", COLORS, "%_terracotta %_glazed_terracotta %_concrete %_concrete_stairs %_concrete_slab")
        add("basedrum", "tuff tuff_stairs tuff_slab tuff_wall polished_tuff polished_tuff_stairs polished_tuff_slab polished_tuff_wall chiseled_tuff tuff_bricks tuff_brick_stairs tuff_brick_slab tuff_brick_wall chiseled_tuff_bricks")
        each("basedrum", listOf("sulfur", "cinnabar"), "% %_stairs %_slab %_wall polished_% polished_%_stairs polished_%_slab polished_%_wall %_bricks %_brick_stairs %_brick_slab %_brick_wall chiseled_%")
        add("basedrum", "potent_sulfur sulfur_spike calcite calcite_pillar calcite_stairs calcite_slab calcite_wall polished_calcite polished_calcite_stairs polished_calcite_slab polished_calcite_wall")
        add("basedrum", "polished_calcite_bricks polished_calcite_brick_stairs polished_calcite_brick_slab polished_calcite_brick_wall dripstone_block pointed_dripstone")
        add("basedrum", "deepslate cobbled_deepslate cobbled_deepslate_stairs cobbled_deepslate_slab cobbled_deepslate_wall polished_deepslate polished_deepslate_stairs polished_deepslate_slab polished_deepslate_wall")
        add("basedrum", "deepslate_tiles deepslate_tile_stairs deepslate_tile_slab deepslate_tile_wall deepslate_bricks deepslate_brick_stairs deepslate_brick_slab deepslate_brick_wall")
        add("basedrum", "chiseled_deepslate cracked_deepslate_bricks cracked_deepslate_tiles reinforced_deepslate")
        each("basedrum", listOf("coal", "iron", "copper", "gold", "redstone", "emerald", "lapis", "diamond"), "%_ore deepslate_%_ore")
        add("basedrum", "nether_gold_ore nether_quartz_ore raw_iron_block raw_copper_block raw_gold_block coal_block")
        add("basedrum", "dispenser dropper furnace smoker blast_furnace stonecutter observer spawner trial_spawner vault enchanting_table ender_chest creaking_heart stone_pressure_plate")
        each("basedrum", listOf("tube", "brain", "bubble", "fire", "horn"), "%_coral_block dead_%_coral_block dead_%_coral dead_%_coral_fan dead_%_coral_wall_fan")
        each("bass", WOODS, "%_planks %_stairs %_slab %_fence %_fence_gate %_door %_trapdoor %_pressure_plate %_sign %_wall_sign %_hanging_sign %_wall_hanging_sign %_shelf")
        add("bass", "bamboo_mosaic bamboo_mosaic_stairs bamboo_mosaic_slab bamboo_block stripped_bamboo_block mangrove_roots")
        each("bass", TREES, "%_log stripped_%_log %_wood stripped_%_wood")
        each("bass", listOf("crimson", "warped"), "%_stem stripped_%_stem %_hyphae stripped_%_hyphae")
        add("bass", "note_block bookshelf chiseled_bookshelf chest trapped_chest crafting_table jukebox daylight_detector loom barrel cartography_table fletching_table lectern smithing_table")
        add("bass", "campfire soul_campfire composter bee_nest beehive brown_mushroom_block red_mushroom_block mushroom_stem")
        each("bass", COLORS, "%_banner %_wall_banner")
        add("snare", "sand red_sand suspicious_sand gravel suspicious_gravel heavy_core")
        each("snare", COLORS, "%_concrete_powder")
        add("hat", "glass tinted_glass glass_pane beacon sea_lantern conduit")
        each("hat", COLORS, "%_stained_glass %_stained_glass_pane")
        each("guitar", COLORS, "%_wool %_wool_stairs %_wool_slab")
        add("chime", "packed_ice packed_ice_bricks packed_ice_brick_stairs packed_ice_brick_slab packed_ice_brick_wall chiseled_packed_ice brittle_ice ice_crystal icicle")
        add("bell", "gold_block")
        add("iron_xylophone", "iron_block")
        add("xylophone", "bone_block")
        add("flute", "clay")
        add("cow_bell", "soul_sand")
        add("pling", "glowstone")
        add("didgeridoo", "pumpkin")
        add("bit", "emerald_block")
        add("banjo", "hay_block")
        for (stage in STAGES) for (wax in listOf("", "waxed_")) {
            val copper = if (stage.isEmpty()) "copper_block" else "${stage}copper"
            add("trumpet" + stage.dropLast(1).let { if (it.isEmpty()) it else "_$it" }, "$copper ${stage}cut_copper ${stage}chiseled_copper ${stage}cut_copper_stairs ${stage}cut_copper_slab".split(' ').joinToString(" ") { wax + it })
        }
    }

    private fun path(state: BlockState?) = state?.block?.identifier?.takeIf { it.namespace == "minecraft" }?.path

    /** The fixed instrument of the block of [state] (statements 17 and 18). */
    fun of(state: BlockState?): String = path(state)?.let { HEADS[it] ?: BLOCKS[it] } ?: HARP

    /** The `instrument` of a note block between the blocks [above] and [below] (statement 19). */
    fun at(above: BlockState?, below: BlockState?): String = HEADS[path(above)] ?: of(below).takeIf { it !in HEADS.values } ?: HARP
}
