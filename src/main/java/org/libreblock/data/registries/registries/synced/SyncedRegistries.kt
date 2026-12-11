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

package org.libreblock.data.registries.registries.synced

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** The synchronized registries of 26.4 and the entries and tags the client requires of them (data/synced-registries). */
object SyncedRegistries {
    val NON_EMPTY = listOf(
        "wolf_variant", "wolf_sound_variant", "pig_variant", "pig_sound_variant", "frog_variant", "cat_variant", "cat_sound_variant",
        "cow_variant", "cow_sound_variant", "chicken_variant", "chicken_sound_variant", "zombie_nautilus_variant", "painting_variant",
    ).mapTo(LinkedHashSet()) { minecraft(it) }

    val IDS: List<ResourceLocation> = listOf(
        "worldgen/biome", "chat_type", "trim_pattern", "trim_material", "wolf_variant", "wolf_sound_variant", "pig_variant", "pig_sound_variant",
        "frog_variant", "cat_variant", "cat_sound_variant", "cow_variant", "cow_sound_variant", "chicken_variant", "chicken_sound_variant",
        "zombie_nautilus_variant", "painting_variant", "sulfur_cube_archetype", "dimension_type", "damage_type", "banner_pattern", "enchantment",
        "jukebox_song", "instrument", "test_environment", "test_instance", "dialog", "world_clock", "timeline", "decorated_pot_pattern",
        "block_transformer", "worldgen/block_state_provider", "block_sound_set", "dispense_behavior",
    ).map { minecraft(it) }

    private val ID_SET = IDS.toSet()

    operator fun contains(registry: ResourceLocation) = registry in ID_SET

    /** Entries required on finish configuration, by registry. */
    val REQUIRED_ENTRIES: Map<ResourceLocation, List<ResourceLocation>> = mapOf(
        "damage_type" to listOf("spear"),
        "block_transformer" to listOf("axe", "hoe", "shovel"),
        "chicken_variant" to listOf("temperate", "cold", "warm"),
        "jukebox_song" to listOf("13", "cat", "blocks", "bounce", "chirp", "creator", "creator_music_box", "far", "flurry", "lava_chicken", "mall", "mellohi", "stal", "strad", "ward", "11", "wait", "otherside", "relic", "5", "pigstep", "precipice", "tears"),
        "instrument" to listOf("ponder_goat_horn"),
        "trim_material" to listOf("amethyst", "copper", "diamond", "emerald", "gold", "iron", "lapis", "netherite", "quartz", "redstone", "resin"),
        "decorated_pot_pattern" to listOf("angler", "archer", "arms_up", "blade", "brewer", "burn", "danger", "explorer", "flow", "friend", "guster", "heart", "heartbreak", "howl", "miner", "mourner", "plenty", "prize", "scrape", "sheaf", "shelter", "skull", "snort"),
        "dispense_behavior" to listOf("armor_stand", "boat", "bone_meal", "brush", "carved_pumpkin", "chest", "default", "default_projectile", "empty_bucket", "equipment", "filled_bucket", "fire_charge", "firework_rocket", "flint_and_steel", "glass_bottle", "glowstone", "honeycomb", "minecart", "potion", "shears", "shulker_box", "spawn_egg", "thrown_potion", "tnt", "wind_charge", "wither_skeleton_skull"),
    ).ids()

    /** Tags required on finish configuration, by registry (synchronized and built-in). */
    val REQUIRED_TAGS: Map<ResourceLocation, List<ResourceLocation>> = mapOf(
        "damage_type" to listOf("bypasses_shield", "is_explosion", "is_fire"),
        "banner_pattern" to listOf("bordure_indented", "creeper", "field_masoned", "flow", "flower", "globe", "guster", "mojang", "piglin", "skull").map { "pattern_item/$it" },
        "block" to listOf(
            "incorrect_for_wooden_tool", "incorrect_for_stone_tool", "incorrect_for_copper_tool", "incorrect_for_iron_tool", "incorrect_for_diamond_tool", "incorrect_for_gold_tool", "incorrect_for_netherite_tool",
            "mineable/pickaxe", "mineable/axe", "mineable/hoe", "mineable/shovel", "sword_instantly_mines", "sword_efficient", "shears_extreme_breaking_speed", "shears_major_breaking_speed", "shears_minor_breaking_speed",
        ),
        "item" to listOf(
            "wooden_tool_materials", "stone_tool_materials", "copper_tool_materials", "iron_tool_materials", "diamond_tool_materials", "gold_tool_materials", "netherite_tool_materials",
            "repairs_leather_armor", "repairs_copper_armor", "repairs_chain_armor", "repairs_iron_armor", "repairs_gold_armor", "repairs_diamond_armor", "repairs_netherite_armor", "repairs_turtle_helmet", "repairs_wolf_armor",
        ),
        "entity_type" to listOf("can_wear_horse_armor", "can_wear_nautilus_armor", "can_equip_saddle", "can_equip_harness"),
    ).ids()

    val BIOME = minecraft("worldgen/biome")
    val PLAINS = minecraft("plains")
    val DIMENSION_TYPE = minecraft("dimension_type")
    val DAMAGE_TYPE = minecraft("damage_type")

    /** Damage types required on login. */
    val LOGIN_DAMAGE_TYPES = listOf(
        "in_fire", "campfire", "lightning_bolt", "on_fire", "lava", "hot_floor", "in_wall", "cramming", "drown", "starve", "cactus", "fall", "ender_pearl",
        "fly_into_wall", "out_of_world", "generic", "magic", "wither", "dragon_breath", "dry_out", "sweet_berry_bush", "freeze", "stalagmite", "outside_border", "generic_kill",
    ).map { minecraft(it) }

    private fun Map<String, List<String>>.ids() = entries.associate { (registry, entries) -> minecraft(registry) to entries.map { minecraft(it) } }
}
