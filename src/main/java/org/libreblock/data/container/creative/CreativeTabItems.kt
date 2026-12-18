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

package org.libreblock.data.container.creative

import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.container.creative.CreativeVisibility.PARENT
import org.libreblock.data.container.creative.CreativeVisibility.SEARCH
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.protocol.buffers.codec.Codecs

/** The contents of every category tab in order (ui/creative-inventory rules 13 to 30). */
object CreativeTabItems {
    val NATURAL_COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")
    val GAMEPLAY_COLORS = listOf("white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime", "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink")
    val WOODS = listOf("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar")
    val TIERS = listOf("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite")
    private val ARMOR = listOf("leather", "copper", "chainmail", "iron", "golden", "diamond", "netherite")
    private val WOODEN = listOf("planks", "stairs", "slab", "fence", "fence_gate", "door", "trapdoor", "pressure_plate", "button")
    private val CORALS = listOf("tube", "brain", "bubble", "fire", "horn")

    private fun set(base: String, colors: List<String> = GAMEPLAY_COLORS) = colors.map { "${it}_$base" }

    fun copper(base: String): List<String> {
        if (base == "copper_block") return listOf("copper_block", "exposed_copper", "weathered_copper", "oxidized_copper", "waxed_copper_block", "waxed_exposed_copper", "waxed_weathered_copper", "waxed_oxidized_copper")
        return listOf(base, "exposed_$base", "weathered_$base", "oxidized_$base", "waxed_$base", "waxed_exposed_$base", "waxed_weathered_$base", "waxed_oxidized_$base")
    }

    private val COMPONENT_BLOCK_STATE = minecraft("block_state")
    private val COMPONENT_PAINTING = minecraft("painting/variant")
    private val COMPONENT_BANNER_PATTERNS = minecraft("banner_patterns")
    private val COMPONENT_TOOLTIP_DISPLAY = minecraft("tooltip_display")
    private val COMPONENT_ITEM_NAME = minecraft("item_name")
    private val COMPONENT_RARITY = minecraft("rarity")
    private val COMPONENT_FIREWORKS = minecraft("fireworks")
    private val COMPONENT_POTION_CONTENTS = minecraft("potion_contents")
    private val COMPONENT_STEW_EFFECTS = minecraft("suspicious_stew_effects")
    private val COMPONENT_OMINOUS_BOTTLE = minecraft("ominous_bottle_amplifier")
    private val COMPONENT_INSTRUMENT = minecraft("instrument")
    private val COMPONENT_STORED_ENCHANTMENTS = minecraft("stored_enchantments")

    private val PAINTING_VARIANT = minecraft("painting_variant")
    private val BANNER_PATTERN = minecraft("banner_pattern")
    private val INSTRUMENT = minecraft("instrument")
    private val ENCHANTMENT = minecraft("enchantment")
    private val PLACEABLE = minecraft("placeable")
    private val GOAT_HORNS = minecraft("goat_horns")

    /** Rule 25: pattern and dye color (natural order index) of each ominous banner layer. */
    private val OMINOUS_BANNER = listOf(
        "rhombus" to "cyan", "stripe_bottom" to "light_gray", "stripe_center" to "gray", "border" to "light_gray",
        "stripe_middle" to "black", "half_horizontal" to "light_gray", "circle" to "light_gray", "border" to "black",
    )

    /** Rule 28: stew flowers and their effect, duration in seconds. */
    val STEW_FLOWERS = mapOf(
        "dandelion" to ("saturation" to 0.35f), "golden_dandelion" to ("saturation" to 0.35f), "blue_orchid" to ("saturation" to 0.35f),
        "open_eyeblossom" to ("blindness" to 11.0f), "azure_bluet" to ("blindness" to 11.0f),
        "closed_eyeblossom" to ("nausea" to 7.0f),
        "poppy" to ("night_vision" to 5.0f), "torchflower" to ("night_vision" to 5.0f),
        "allium" to ("fire_resistance" to 3.0f),
        "red_tulip" to ("weakness" to 7.0f), "orange_tulip" to ("weakness" to 7.0f), "white_tulip" to ("weakness" to 7.0f), "pink_tulip" to ("weakness" to 7.0f),
        "oxeye_daisy" to ("regeneration" to 7.0f),
        "cornflower" to ("jump_boost" to 5.0f),
        "lily_of_the_valley" to ("poison" to 11.0f),
        "wither_rose" to ("wither" to 7.0f),
    )

    fun stewTicks(seconds: Float) = kotlin.math.floor(seconds * 20.0f).toInt()

    fun fill(tab: CreativeTabs, output: CreativeTabOutput) = with(output) {
        when (tab) {
            CreativeTabs.BUILDING_BLOCKS -> buildingBlocks()
            CreativeTabs.COLORED_BLOCKS -> coloredBlocks()
            CreativeTabs.NATURAL_BLOCKS -> naturalBlocks()
            CreativeTabs.FUNCTIONAL_BLOCKS -> functionalBlocks()
            CreativeTabs.REDSTONE_BLOCKS -> redstoneBlocks()
            CreativeTabs.TOOLS_AND_UTILITIES -> tools()
            CreativeTabs.COMBAT -> combat()
            CreativeTabs.FOOD_AND_DRINKS -> food()
            CreativeTabs.INGREDIENTS -> ingredients()
            CreativeTabs.SPAWN_EGGS -> spawnEggs()
            CreativeTabs.OP_BLOCKS -> if (parameters.hasPermissions) opBlocks()
            else -> Unit
        }
    }

    private fun CreativeTabOutput.buildingBlocks() {
        for (wood in WOODS) +(listOf("${wood}_log", "${wood}_wood", "stripped_${wood}_log", "stripped_${wood}_wood") + WOODEN.map { "${wood}_$it" })
        +listOf("bamboo_block", "stripped_bamboo_block", "bamboo_planks", "bamboo_mosaic", "bamboo_stairs", "bamboo_mosaic_stairs", "bamboo_slab", "bamboo_mosaic_slab", "bamboo_fence", "bamboo_fence_gate", "bamboo_door", "bamboo_trapdoor", "bamboo_pressure_plate", "bamboo_button")
        for (nether in listOf("crimson", "warped")) +(listOf("${nether}_stem", "${nether}_hyphae", "stripped_${nether}_stem", "stripped_${nether}_hyphae") + WOODEN.map { "${nether}_$it" })
        +listOf(
            "stone", "stone_stairs", "stone_slab", "stone_pressure_plate", "stone_button", "cobblestone", "cobblestone_stairs", "cobblestone_slab", "cobblestone_wall", "mossy_cobblestone", "mossy_cobblestone_stairs", "mossy_cobblestone_slab", "mossy_cobblestone_wall",
            "smooth_stone", "smooth_stone_slab", "stone_bricks", "cracked_stone_bricks", "stone_brick_stairs", "stone_brick_slab", "stone_brick_wall", "chiseled_stone_bricks", "mossy_stone_bricks", "mossy_stone_brick_stairs", "mossy_stone_brick_slab", "mossy_stone_brick_wall",
        )
        for (stone in listOf("granite", "diorite", "andesite")) +listOf(stone, "${stone}_stairs", "${stone}_slab", "${stone}_wall", "polished_$stone", "polished_${stone}_stairs", "polished_${stone}_slab")
        +listOf(
            "deepslate", "cobbled_deepslate", "cobbled_deepslate_stairs", "cobbled_deepslate_slab", "cobbled_deepslate_wall", "chiseled_deepslate", "polished_deepslate", "polished_deepslate_stairs", "polished_deepslate_slab", "polished_deepslate_wall",
            "deepslate_bricks", "cracked_deepslate_bricks", "deepslate_brick_stairs", "deepslate_brick_slab", "deepslate_brick_wall", "deepslate_tiles", "cracked_deepslate_tiles", "deepslate_tile_stairs", "deepslate_tile_slab", "deepslate_tile_wall", "reinforced_deepslate",
            "tuff", "tuff_stairs", "tuff_slab", "tuff_wall", "chiseled_tuff", "polished_tuff", "polished_tuff_stairs", "polished_tuff_slab", "polished_tuff_wall", "tuff_bricks", "tuff_brick_stairs", "tuff_brick_slab", "tuff_brick_wall", "chiseled_tuff_bricks",
            "bricks", "brick_stairs", "brick_slab", "brick_wall", "packed_mud", "mud_bricks", "mud_brick_stairs", "mud_brick_slab", "mud_brick_wall", "resin_bricks", "resin_brick_stairs", "resin_brick_slab", "resin_brick_wall", "chiseled_resin_bricks",
            "sandstone", "sandstone_stairs", "sandstone_slab", "sandstone_wall", "chiseled_sandstone", "smooth_sandstone", "smooth_sandstone_stairs", "smooth_sandstone_slab", "cut_sandstone", "cut_sandstone_slab",
            "red_sandstone", "red_sandstone_stairs", "red_sandstone_slab", "red_sandstone_wall", "chiseled_red_sandstone", "smooth_red_sandstone", "smooth_red_sandstone_stairs", "smooth_red_sandstone_slab", "cut_red_sandstone", "cut_red_sandstone_slab",
        )
        for (stone in listOf("cinnabar", "sulfur")) +listOf(stone, "${stone}_stairs", "${stone}_slab", "${stone}_wall", "chiseled_$stone", "polished_$stone", "polished_${stone}_stairs", "polished_${stone}_slab", "polished_${stone}_wall", "${stone}_bricks", "${stone}_brick_stairs", "${stone}_brick_slab", "${stone}_brick_wall")
        +listOf(
            "packed_ice", "packed_ice_bricks", "packed_ice_brick_stairs", "packed_ice_brick_slab", "packed_ice_brick_wall", "chiseled_packed_ice", "snow", "snow_block", "snow_bricks", "snow_brick_stairs", "snow_brick_slab", "snow_brick_wall",
            "calcite", "calcite_pillar", "calcite_stairs", "calcite_slab", "calcite_wall", "polished_calcite", "polished_calcite_stairs", "polished_calcite_slab", "polished_calcite_wall", "polished_calcite_bricks", "polished_calcite_brick_stairs", "polished_calcite_brick_slab", "polished_calcite_brick_wall",
            "sea_lantern", "prismarine", "prismarine_stairs", "prismarine_slab", "prismarine_wall", "prismarine_bricks", "prismarine_brick_stairs", "prismarine_brick_slab", "dark_prismarine", "dark_prismarine_stairs", "dark_prismarine_slab",
            "netherrack", "nether_bricks", "cracked_nether_bricks", "nether_brick_stairs", "nether_brick_slab", "nether_brick_wall", "nether_brick_fence", "chiseled_nether_bricks", "red_nether_bricks", "red_nether_brick_stairs", "red_nether_brick_slab", "red_nether_brick_wall", "basalt", "smooth_basalt", "polished_basalt",
            "blackstone", "gilded_blackstone", "blackstone_stairs", "blackstone_slab", "blackstone_wall", "chiseled_polished_blackstone", "polished_blackstone", "polished_blackstone_stairs", "polished_blackstone_slab", "polished_blackstone_wall", "polished_blackstone_pressure_plate", "polished_blackstone_button",
            "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "polished_blackstone_brick_stairs", "polished_blackstone_brick_slab", "polished_blackstone_brick_wall",
            "end_stone", "end_stone_bricks", "end_stone_brick_stairs", "end_stone_brick_slab", "end_stone_brick_wall", "purpur_block", "purpur_pillar", "purpur_stairs", "purpur_slab",
            "coal_block", "emerald_block", "lapis_block", "amethyst_block", "redstone_block", "quartz_block", "quartz_stairs", "quartz_slab", "chiseled_quartz_block", "quartz_bricks", "quartz_pillar", "smooth_quartz", "smooth_quartz_stairs", "smooth_quartz_slab",
            "iron_block", "iron_bars", "iron_door", "iron_trapdoor", "heavy_weighted_pressure_plate", "iron_chain", "gold_block", "light_weighted_pressure_plate", "diamond_block", "netherite_block",
        )
        val families = listOf("copper_block", "chiseled_copper", "copper_grate", "cut_copper", "cut_copper_stairs", "cut_copper_slab", "copper_bars", "copper_door", "copper_trapdoor", "copper_bulb", "copper_chain").map { copper(it) }
        for (family in families) +family.subList(0, 4)
        for (family in families) +family.subList(4, 8)
    }

    private fun CreativeTabOutput.coloredBlocks() {
        for (base in listOf("wool", "wool_stairs", "wool_slab", "carpet")) +set(base)
        +"terracotta"
        for (base in listOf("terracotta", "concrete", "concrete_stairs", "concrete_slab", "concrete_powder", "glazed_terracotta")) +set(base)
        +listOf("glass", "tinted_glass"); +set("stained_glass")
        +"glass_pane"; +set("stained_glass_pane")
        +"shulker_box"; +set("shulker_box"); +set("bed"); +set("cushion")
        +"candle"; +set("candle"); +set("banner")
    }

    private fun CreativeTabOutput.naturalBlocks() {
        +listOf(
            "grass_block", "podzol", "mycelium", "dirt_path", "dirt", "coarse_dirt", "rooted_dirt", "farmland", "mud", "clay", "gravel", "sand", "sandstone", "red_sand", "red_sandstone",
            "ice", "packed_ice", "blue_ice", "brittle_ice", "icicle", "ice_crystal", "snow_block", "snow", "moss_block", "moss_carpet", "pale_moss_block", "pale_moss_carpet", "pale_hanging_moss",
            "stone", "deepslate", "granite", "diorite", "andesite", "calcite", "tuff", "dripstone_block", "pointed_dripstone", "prismarine", "cinnabar", "sulfur", "sulfur_spike", "potent_sulfur",
            "magma_block", "obsidian", "crying_obsidian", "netherrack", "crimson_nylium", "warped_nylium", "soul_sand", "soul_soil", "bone_block", "blackstone", "basalt", "smooth_basalt", "end_stone",
            "coal_ore", "deepslate_coal_ore", "emerald_ore", "deepslate_emerald_ore", "lapis_ore", "deepslate_lapis_ore", "redstone_ore", "deepslate_redstone_ore", "iron_ore", "deepslate_iron_ore",
            "copper_ore", "deepslate_copper_ore", "gold_ore", "deepslate_gold_ore", "diamond_ore", "deepslate_diamond_ore", "nether_gold_ore", "nether_quartz_ore", "ancient_debris",
            "raw_iron_block", "raw_copper_block", "raw_gold_block", "glowstone", "amethyst_block", "budding_amethyst", "small_amethyst_bud", "medium_amethyst_bud", "large_amethyst_bud", "amethyst_cluster",
            "oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log", "dark_oak_log", "mangrove_log", "mangrove_roots", "muddy_mangrove_roots", "cherry_log", "pale_oak_log", "poplar_log", "mushroom_stem", "crimson_stem", "warped_stem",
            "oak_leaves", "spruce_leaves", "birch_leaves", "jungle_leaves", "acacia_leaves", "dark_oak_leaves", "mangrove_leaves", "cherry_leaves", "pale_oak_leaves", "red_poplar_leaves", "orange_poplar_leaves", "yellow_poplar_leaves", "azalea_leaves", "flowering_azalea_leaves",
            "brown_mushroom_block", "red_mushroom_block", "nether_wart_block", "warped_wart_block", "shroomlight",
            "oak_sapling", "spruce_sapling", "birch_sapling", "jungle_sapling", "acacia_sapling", "dark_oak_sapling", "mangrove_propagule", "cherry_sapling", "pale_oak_sapling", "poplar_sapling", "azalea", "flowering_azalea",
            "brown_mushroom", "red_mushroom", "shelf_mushroom", "crimson_fungus", "warped_fungus", "short_grass", "fern", "short_dry_grass", "bush", "red_shrub", "dead_bush",
            "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "torchflower", "cactus_flower", "closed_eyeblossom", "open_eyeblossom", "wither_rose",
            "pink_petals", "wildflowers", "leaf_litter", "spore_blossom", "firefly_bush", "bamboo", "sugar_cane", "cactus", "vine", "glow_lichen", "hanging_roots", "tall_grass", "large_fern", "tall_dry_grass",
            "sunflower", "lilac", "rose_bush", "peony", "pitcher_plant", "big_dripleaf", "small_dripleaf", "crimson_roots", "warped_roots", "nether_sprouts", "weeping_vines", "twisting_vines", "chorus_plant", "chorus_flower",
            "frogspawn", "turtle_egg", "sniffer_egg", "dried_ghast", "wheat_seeds", "cocoa_beans", "pumpkin_seeds", "melon_seeds", "beetroot_seeds", "torchflower_seeds", "pitcher_pod", "glow_berries", "sweet_berries", "nether_wart",
            "lily_pad", "seagrass", "sea_pickle", "kelp", "dried_kelp_block",
        )
        for (pattern in listOf("%s_coral_block", "dead_%s_coral_block", "%s_coral", "dead_%s_coral", "%s_coral_fan", "dead_%s_coral_fan")) +CORALS.map { pattern.format(it) }
        +listOf(
            "sponge", "wet_sponge", "melon", "pumpkin", "carved_pumpkin", "jack_o_lantern", "hay_block", "bee_nest", "honeycomb_block", "slime_block", "honey_block", "resin_block",
            "ochre_froglight", "verdant_froglight", "pearlescent_froglight", "sculk", "sculk_vein", "sculk_catalyst", "sculk_shrieker", "sculk_sensor", "cobweb", "bedrock",
        )
    }

    private fun CreativeTabOutput.functionalBlocks() {
        +listOf("torch", "soul_torch", "copper_torch", "redstone_torch", "lantern", "soul_lantern"); +copper("copper_lantern")
        +"iron_chain"; +copper("copper_chain")
        +listOf("end_rod", "sea_lantern", "redstone_lamp"); +copper("copper_bulb")
        +listOf(
            "glowstone", "shroomlight", "ochre_froglight", "verdant_froglight", "pearlescent_froglight", "crying_obsidian", "glow_lichen", "magma_block", "crafting_table", "stonecutter", "cartography_table", "fletching_table",
            "smithing_table", "grindstone", "loom", "furnace", "smoker", "blast_furnace", "campfire", "soul_campfire", "anvil", "chipped_anvil", "damaged_anvil", "composter", "note_block", "jukebox", "enchanting_table",
            "end_crystal", "brewing_stand", "cauldron", "bell", "beacon", "conduit", "lodestone", "ladder", "scaffolding", "bee_nest", "beehive", "suspicious_sand", "suspicious_gravel",
        )
        +copper("lightning_rod")
        +listOf("flower_pot", "decorated_pot", "armor_stand", "item_frame", "glow_item_frame", "painting")
        paintings(true)
        +listOf("bookshelf", "chiseled_bookshelf"); +WOODS.map { "${it}_shelf" }; +listOf("bamboo_shelf", "crimson_shelf", "warped_shelf", "lectern", "tinted_glass")
        for (wood in WOODS + listOf("bamboo", "crimson", "warped")) +listOf("${wood}_sign", "${wood}_hanging_sign")
        +"chest"; +copper("copper_chest"); +listOf("barrel", "ender_chest", "shulker_box"); +set("shulker_box"); +"respawn_anchor"; +set("bed"); +"straw_bed"; +"candle"; +set("candle"); +set("banner")
        ominousBanner()
        +listOf("skeleton_skull", "wither_skeleton_skull", "player_head", "zombie_head", "creeper_head", "piglin_head", "dragon_head", "dragon_egg", "end_portal_frame", "vault", "ender_eye")
        +copper("copper_golem_statue")
        +listOf("infested_stone", "infested_cobblestone", "infested_stone_bricks", "infested_mossy_stone_bricks", "infested_cracked_stone_bricks", "infested_chiseled_stone_bricks", "infested_deepslate")
    }

    private fun CreativeTabOutput.redstoneBlocks() = +listOf(
        "redstone", "redstone_torch", "redstone_block", "repeater", "comparator", "target", "waxed_copper_bulb", "waxed_exposed_copper_bulb", "waxed_weathered_copper_bulb", "waxed_oxidized_copper_bulb",
        "lever", "oak_button", "stone_button", "oak_pressure_plate", "stone_pressure_plate", "light_weighted_pressure_plate", "heavy_weighted_pressure_plate", "sculk_sensor", "calibrated_sculk_sensor", "sculk_shrieker",
        "amethyst_block", "white_wool", "tripwire_hook", "string", "lectern", "daylight_detector", "waxed_lightning_rod", "piston", "sticky_piston", "slime_block", "honey_block", "dispenser", "dropper", "crafter", "hopper",
        "chest", "waxed_copper_chest", "barrel", "chiseled_bookshelf", "oak_shelf", "furnace", "trapped_chest", "jukebox", "decorated_pot", "observer", "note_block", "composter", "cauldron",
        "rail", "powered_rail", "detector_rail", "activator_rail", "minecart", "hopper_minecart", "chest_minecart", "furnace_minecart", "tnt_minecart", "oak_chest_boat", "bamboo_chest_raft",
        "oak_door", "iron_door", "oak_fence_gate", "oak_trapdoor", "iron_trapdoor", "tnt", "redstone_lamp", "bell", "big_dripleaf", "armor_stand", "redstone_ore",
    )

    private fun CreativeTabOutput.tools() {
        for (tier in TIERS) +listOf("shovel", "pickaxe", "axe", "hoe").map { "${tier}_$it" }
        +listOf(
            "bucket", "water_bucket", "cod_bucket", "salmon_bucket", "tropical_fish_bucket", "pufferfish_bucket", "axolotl_bucket", "tadpole_bucket", "sulfur_cube_bucket", "lava_bucket", "powder_snow_bucket", "milk_bucket",
            "fishing_rod", "flint_and_steel", "fire_charge", "bone_meal", "shears", "brush", "name_tag", "lead", "bundle",
        )
        +set("bundle", NATURAL_COLORS)
        +listOf("compass", "recovery_compass", "clock", "spyglass", "map", "writable_book", "wind_charge", "ender_pearl", "ender_eye", "elytra")
        fireworks()
        +"saddle"; +set("harness", NATURAL_COLORS); +listOf("carrot_on_a_stick", "warped_fungus_on_a_stick")
        for (wood in WOODS) +listOf("${wood}_boat", "${wood}_chest_boat")
        +listOf("bamboo_raft", "bamboo_chest_raft", "rail", "powered_rail", "detector_rail", "activator_rail", "minecart", "hopper_minecart", "chest_minecart", "furnace_minecart", "tnt_minecart")
        goatHorns()
        +listOf("13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal", "strad", "ward", "11", "creator_music_box", "wait", "creator", "precipice", "otherside", "relic", "5", "pigstep", "tears", "lava_chicken", "bounce", "flurry").map { "music_disc_$it" }
    }

    private fun CreativeTabOutput.combat() {
        +TIERS.map { "${it}_sword" }; +TIERS.map { "${it}_spear" }; +TIERS.map { "${it}_axe" }
        +listOf("trident", "mace", "shield")
        for (material in ARMOR) +listOf("helmet", "chestplate", "leggings", "boots").map { "${material}_$it" }
        +listOf(
            "turtle_helmet", "leather_horse_armor", "copper_horse_armor", "iron_horse_armor", "golden_horse_armor", "diamond_horse_armor", "netherite_horse_armor", "wolf_armor",
            "copper_nautilus_armor", "iron_nautilus_armor", "golden_nautilus_armor", "diamond_nautilus_armor", "netherite_nautilus_armor", "totem_of_undying", "tnt", "end_crystal",
            "snowball", "ice_ball", "egg", "brown_egg", "blue_egg", "wind_charge", "bow", "crossbow",
        )
        fireworks()
        +listOf("arrow", "spectral_arrow")
        potions("tipped_arrow")
    }

    private fun CreativeTabOutput.food() {
        +listOf(
            "apple", "golden_apple", "enchanted_golden_apple", "melon_slice", "sweet_berries", "glow_berries", "chorus_fruit", "carrot", "golden_carrot", "potato", "baked_potato", "poisonous_potato", "beetroot", "golden_dandelion", "dried_kelp",
            "beef", "cooked_beef", "porkchop", "cooked_porkchop", "mutton", "cooked_mutton", "chicken", "cooked_chicken", "rabbit", "cooked_rabbit", "cod", "cooked_cod", "salmon", "cooked_salmon", "tropical_fish", "pufferfish",
            "bread", "cookie", "cake", "pumpkin_pie", "rotten_flesh", "spider_eye", "mushroom_stew", "beetroot_soup", "rabbit_stew",
        )
        stews()
        +listOf("milk_bucket", "honey_bottle")
        for (amplifier in 0..4) accept("ominous_bottle", mapOf(COMPONENT_OMINOUS_BOTTLE to amplifier))
        for (item in listOf("potion", "splash_potion", "lingering_potion")) potions(item)
    }

    private fun CreativeTabOutput.ingredients() {
        +listOf(
            "coal", "charcoal", "emerald", "lapis_lazuli", "amethyst_shard", "quartz", "raw_copper", "raw_iron", "raw_gold", "diamond", "ancient_debris", "copper_nugget", "iron_nugget", "gold_nugget",
            "copper_ingot", "iron_ingot", "gold_ingot", "netherite_scrap", "netherite_ingot", "stick", "flint", "wheat", "bone", "bone_meal", "string", "feather", "snowball", "ice_ball", "egg", "brown_egg", "blue_egg",
            "leather", "rabbit_hide", "honeycomb", "resin_clump", "ink_sac", "glow_ink_sac", "turtle_scute", "armadillo_scute", "slime_ball", "clay_ball", "prismarine_shard", "prismarine_crystals", "nautilus_shell", "heart_of_the_sea",
            "fire_charge", "blaze_rod", "breeze_rod", "heavy_core", "nether_star", "ender_pearl", "ender_eye", "shulker_shell", "popped_chorus_fruit", "echo_shard", "disc_fragment_5",
        )
        +set("dye", NATURAL_COLORS)
        +listOf(
            "bowl", "brick", "nether_brick", "resin_brick", "paper", "book", "firework_star", "glass_bottle", "nether_wart", "redstone", "glowstone_dust", "gunpowder", "dragon_breath", "fermented_spider_eye", "blaze_powder",
            "sugar", "rabbit_foot", "glistering_melon_slice", "spider_eye", "pufferfish", "magma_cream", "golden_carrot", "ghast_tear", "turtle_helmet", "phantom_membrane",
        )
        +listOf("field_masoned", "bordure_indented", "flower", "creeper", "skull", "mojang", "globe", "piglin", "flow", "guster").map { "${it}_banner_pattern" }
        +listOf("angler", "archer", "arms_up", "blade", "brewer", "burn", "danger", "explorer", "flow", "friend", "guster", "heart", "heartbreak", "howl", "miner", "mourner", "plenty", "prize", "scrape", "sheaf", "shelter", "skull", "snort").map { "${it}_pottery_sherd" }
        +"netherite_upgrade_smithing_template"
        +listOf("sentry", "vex", "wild", "coast", "dune", "wayfinder", "raiser", "shaper", "host", "ward", "silence", "tide", "snout", "rib", "eye", "spire", "flow", "bolt").map { "${it}_armor_trim_smithing_template" }
        +listOf("experience_bottle", "trial_key", "ominous_trial_key")
        enchantedBooks()
    }

    private fun CreativeTabOutput.spawnEggs() {
        +listOf("spawner", "trial_spawner", "creaking_heart")
        +listOf(
            "chicken", "cow", "pig", "sheep", "camel", "donkey", "horse", "mule", "cat", "parrot", "wolf", "armadillo", "bat", "bee", "fox", "goat", "llama", "ocelot", "panda", "polar_bear", "rabbit", "axolotl",
            "cod", "dolphin", "frog", "glow_squid", "nautilus", "pufferfish", "salmon", "squid", "tadpole", "tropical_fish", "turtle", "allay", "mooshroom", "sniffer", "sulfur_cube",
            "copper_golem", "iron_golem", "snow_golem", "trader_llama", "villager", "wandering_trader", "bogged", "camel_husk", "drowned", "frostbite", "husk", "parched", "skeleton", "skeleton_horse", "stray",
            "zombie", "zombie_horse", "zombie_nautilus", "zombie_villager", "cave_spider", "spider", "breeze", "creaking", "creeper", "elder_guardian", "guardian", "phantom", "silverfish", "slime", "warden", "witch",
            "evoker", "pillager", "ravager", "vex", "vindicator", "blaze", "ghast", "happy_ghast", "hoglin", "magma_cube", "piglin", "piglin_brute", "strider", "wither_skeleton", "zoglin", "zombified_piglin", "enderman", "endermite", "shulker",
        ).map { "${it}_spawn_egg" }
    }

    private fun CreativeTabOutput.opBlocks() {
        +listOf("command_block", "chain_command_block", "repeating_command_block", "command_block_minecart", "jigsaw", "structure_block", "structure_void", "barrier", "debug_stick", "test_instance_block")
        for (mode in listOf("start", "log", "fail", "accept")) accept("test_block", mapOf(COMPONENT_BLOCK_STATE to blockState("mode", mode)))
        for (level in 15 downTo 0) accept("light", mapOf(COMPONENT_BLOCK_STATE to blockState("level", level.toString())))
        paintings(false)
    }

    private fun blockState(name: String, value: String) = listOf(mapOf("name" to name, "value" to value))

    private fun CreativeTabOutput.synced(registry: ResourceLocation) = registries.synced[registry]

    private fun CreativeTabOutput.tag(registry: ResourceLocation, tag: ResourceLocation) = parameters.tags.ids[registry]?.get(tag)

    /** Rule 24. */
    private fun CreativeTabOutput.paintings(placeable: Boolean) {
        val variants = synced(PAINTING_VARIANT) ?: return
        val tag = tag(PAINTING_VARIANT, PLACEABLE)?.toSet() ?: emptySet()
        val selected = variants.indices.filter { (it in tag) == placeable }.map { id ->
            val element = variants[id].second
            Triple(id, element?.get("width")?.toInt() ?: 1, element?.get("height")?.toInt() ?: 1)
        }.sortedWith(compareBy({ it.second * it.third }, { it.second }))
        for ((id, _, _) in selected) accept("painting", mapOf(COMPONENT_PAINTING to Codecs.IdOr<Any?>(id, null)))
    }

    /** Rule 25; a missing banner pattern registry is a handling error. */
    private fun CreativeTabOutput.ominousBanner() {
        val patterns = synced(BANNER_PATTERN)?.map { it.first } ?: run { error = IllegalStateException("Missing banner pattern registry"); return }
        val layers = OMINOUS_BANNER.mapNotNull { (pattern, color) ->
            val id = patterns.indexOf(minecraft(pattern)).takeIf { it >= 0 } ?: return@mapNotNull null
            mapOf("pattern" to Codecs.IdOr<Any?>(id, null), "color" to NATURAL_COLORS.indexOf(color))
        }
        val hidden = registries.dataComponentType.getId(COMPONENT_BANNER_PATTERNS)
        accept("white_banner", mapOf(
            COMPONENT_BANNER_PATTERNS to layers,
            COMPONENT_TOOLTIP_DISPLAY to linkedMapOf("split_lines" to true, "hide_tooltip" to false, "hidden_components" to listOf(hidden)),
            COMPONENT_ITEM_NAME to linkedMapOf("translate" to "block.minecraft.ominous_banner"),
            COMPONENT_RARITY to 1,
        ))
    }

    /** Rule 26. */
    private fun CreativeTabOutput.fireworks() {
        for (duration in 1..3) accept("firework_rocket", mapOf(COMPONENT_FIREWORKS to linkedMapOf("flight_duration" to duration, "explosions" to emptyList<Any>())))
    }

    /** Rule 27. */
    private fun CreativeTabOutput.potions(item: String) {
        val potions = registries.potion
        for (id in 0 until potions.size) {
            potions.getOrNull(id) ?: continue
            accept(item, mapOf(COMPONENT_POTION_CONTENTS to potionContents(id)))
        }
    }

    fun potionContents(id: Int) = linkedMapOf("potion_id" to id, "custom_color" to null, "custom_effects" to emptyList<Any>(), "custom_name" to null)

    /** Rule 28. */
    private fun CreativeTabOutput.stews() {
        val items = registries.item
        val stews = LinkedHashSet<Map<String, Int>>()
        for (id in 0 until items.size) {
            val item = items.getOrNull(id) ?: continue
            if (item.identifier.namespace != "minecraft") continue
            val (effect, seconds) = STEW_FLOWERS[item.identifier.path] ?: continue
            val type = registries.statusEffect[minecraft(effect)] ?: continue
            stews += linkedMapOf("type_id" to registries.statusEffect.getId(type), "duration" to stewTicks(seconds))
        }
        for (effect in stews) accept("suspicious_stew", mapOf(COMPONENT_STEW_EFFECTS to listOf(effect)))
    }

    /** Rule 29. */
    private fun CreativeTabOutput.goatHorns() {
        synced(INSTRUMENT) ?: return
        val horns = tag(INSTRUMENT, GOAT_HORNS) ?: return
        for (id in horns) accept("goat_horn", mapOf(COMPONENT_INSTRUMENT to Codecs.IdOr<Any?>(id, null)))
    }

    /** Rule 30. */
    private fun CreativeTabOutput.enchantedBooks() {
        val enchantments = synced(ENCHANTMENT) ?: return
        val levels = enchantments.map { (_, element) -> element?.get("max_level")?.toInt() ?: 1 }
        for ((id, max) in levels.withIndex()) accept("enchanted_book", mapOf(COMPONENT_STORED_ENCHANTMENTS to mapOf(id to max)), PARENT)
        for ((id, max) in levels.withIndex()) for (level in 1..max) accept("enchanted_book", mapOf(COMPONENT_STORED_ENCHANTMENTS to mapOf(id to level)), SEARCH)
    }
}
