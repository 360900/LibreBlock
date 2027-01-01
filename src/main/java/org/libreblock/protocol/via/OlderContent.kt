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

package org.libreblock.protocol.via

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate

/**
 * What an older server does not have although neither its registries nor the translation's id mappings say so. It refuses such a stack, takes it for a plain one or throws the player out.
 * Measured on servers of each release: the items a creative player can not take, the potions and effects that do nothing or end the connection, the enchantments its commands complete and the items its furnace takes.
 */
object OlderContent {
    private val POTION_CONTENTS = minecraft("potion_contents")
    private val STEW_EFFECTS = minecraft("suspicious_stew_effects")
    private val CONSUMABLE = minecraft("consumable")
    private val DEATH_PROTECTION = minecraft("death_protection")
    private val ENCHANTMENT = minecraft("enchantment")
    private val FURNACE_INPUT = minecraft("furnace_input")

    /** The server refuses [items] while the experiment is off. It takes [bundles], [potions] and [enchantments] all the same, only its creative menu lacks them. */
    private class Experiment(val feature: ResourceLocation, val release: ProtocolVersion, items: String = "", bundles: String = "", potions: String = "", enchantments: String = "") {
        val items = names(items)
        val bundles = names(bundles)
        val potions = names(potions)
        val enchantments = names(enchantments)

        fun open(protocol: Int) = ViaTranslation.older(protocol, release) && !ViaTranslation.older(protocol, ProtocolVersion.v1_19_3)

        private fun names(names: String) = names.split(' ').filter(String::isNotEmpty).mapTo(HashSet(), ::minecraft)
    }

    /** What had to be switched on by an experiment before its release; servers before 1.19.3 have none. */
    private val EXPERIMENTS = listOf(
        Experiment(
            minecraft("update_1_20"), ProtocolVersion.v1_20,
            "cherry_log cherry_wood stripped_cherry_log stripped_cherry_wood cherry_planks cherry_stairs cherry_slab cherry_fence cherry_fence_gate cherry_door cherry_trapdoor cherry_pressure_plate " +
            "cherry_button bamboo_block stripped_bamboo_block bamboo_planks bamboo_mosaic bamboo_stairs bamboo_mosaic_stairs bamboo_slab bamboo_mosaic_slab bamboo_fence bamboo_fence_gate bamboo_door " +
            "bamboo_trapdoor bamboo_pressure_plate bamboo_button cherry_leaves cherry_sapling torchflower pink_petals torchflower_seeds suspicious_sand decorated_pot chiseled_bookshelf oak_hanging_sign " +
            "spruce_hanging_sign birch_hanging_sign jungle_hanging_sign acacia_hanging_sign dark_oak_hanging_sign mangrove_hanging_sign cherry_sign cherry_hanging_sign bamboo_sign bamboo_hanging_sign " +
            "crimson_hanging_sign warped_hanging_sign piglin_head bamboo_chest_raft brush cherry_boat cherry_chest_boat bamboo_raft archer_pottery_sherd arms_up_pottery_sherd prize_pottery_sherd " +
            "skull_pottery_sherd netherite_upgrade_smithing_template sentry_armor_trim_smithing_template vex_armor_trim_smithing_template wild_armor_trim_smithing_template " +
            "coast_armor_trim_smithing_template dune_armor_trim_smithing_template ward_armor_trim_smithing_template tide_armor_trim_smithing_template snout_armor_trim_smithing_template " +
            "rib_armor_trim_smithing_template eye_armor_trim_smithing_template spire_armor_trim_smithing_template camel_spawn_egg sniffer_spawn_egg",
        ),
        Experiment(
            minecraft("update_1_21"), ProtocolVersion.v1_21,
            "tuff_stairs tuff_slab tuff_wall chiseled_tuff polished_tuff polished_tuff_stairs polished_tuff_slab polished_tuff_wall tuff_bricks tuff_brick_stairs tuff_brick_slab tuff_brick_wall " +
            "chiseled_tuff_bricks chiseled_copper exposed_chiseled_copper weathered_chiseled_copper oxidized_chiseled_copper copper_grate exposed_copper_grate weathered_copper_grate oxidized_copper_grate " +
            "copper_door exposed_copper_door weathered_copper_door oxidized_copper_door copper_trapdoor exposed_copper_trapdoor weathered_copper_trapdoor oxidized_copper_trapdoor copper_bulb " +
            "exposed_copper_bulb weathered_copper_bulb oxidized_copper_bulb waxed_chiseled_copper waxed_exposed_chiseled_copper waxed_weathered_chiseled_copper waxed_oxidized_chiseled_copper " +
            "waxed_copper_grate waxed_exposed_copper_grate waxed_weathered_copper_grate waxed_oxidized_copper_grate waxed_copper_door waxed_exposed_copper_door waxed_weathered_copper_door " +
            "waxed_oxidized_copper_door waxed_copper_trapdoor waxed_exposed_copper_trapdoor waxed_weathered_copper_trapdoor waxed_oxidized_copper_trapdoor waxed_copper_bulb waxed_exposed_copper_bulb " +
            "waxed_weathered_copper_bulb waxed_oxidized_copper_bulb vault crafter wind_charge mace ominous_bottle breeze_rod heavy_core flow_banner_pattern guster_banner_pattern flow_pottery_sherd " +
            "guster_pottery_sherd scrape_pottery_sherd flow_armor_trim_smithing_template bolt_armor_trim_smithing_template trial_key ominous_trial_key trial_spawner bogged_spawn_egg breeze_spawn_egg",
            potions = "wind_charged weaving oozing infested", enchantments = "density breach wind_burst",
        ),
        Experiment(
            minecraft("winter_drop"), ProtocolVersion.v1_21_4,
            "pale_oak_log pale_oak_wood stripped_pale_oak_log stripped_pale_oak_wood pale_oak_planks pale_oak_stairs pale_oak_slab pale_oak_fence pale_oak_fence_gate pale_oak_door pale_oak_trapdoor " +
            "pale_oak_pressure_plate pale_oak_button pale_moss_block pale_moss_carpet pale_hanging_moss pale_oak_leaves pale_oak_sapling pale_oak_sign pale_oak_hanging_sign pale_oak_boat " +
            "pale_oak_chest_boat creaking_heart creaking_spawn_egg",
        ),
        Experiment(minecraft("bundle"), ProtocolVersion.v1_21_2, bundles = "bundle"),
    )

    private val POTIONS = since(
        ProtocolVersion.v1_9 to "luck",
        ProtocolVersion.v1_13 to "strong_slowness turtle_master long_turtle_master strong_turtle_master slow_falling long_slow_falling",
        ProtocolVersion.v1_20_5 to "wind_charged weaving oozing infested",
        ProtocolVersion.v26_4 to "freezing long_freezing",
    )

    private val EFFECTS = since(
        ProtocolVersion.v1_20_5 to "trial_omen raid_omen wind_charged weaving oozing infested",
        ProtocolVersion.v1_21_11 to "breath_of_the_nautilus",
        ProtocolVersion.v26_4 to "freezing",
    )

    /** From 1.21 on the server names its enchantments itself. */
    private val ENCHANTMENTS = since(
        ProtocolVersion.v1_9 to "frost_walker mending",
        ProtocolVersion.v1_11 to "binding_curse vanishing_curse",
        ProtocolVersion.v1_11_1 to "sweeping_edge",
        ProtocolVersion.v1_13 to "loyalty impaling riptide channeling",
        ProtocolVersion.v1_14 to "multishot quick_charge piercing",
        ProtocolVersion.v1_16 to "soul_speed",
        ProtocolVersion.v1_19 to "swift_sneak",
        ProtocolVersion.v1_20_5 to "density breach wind_burst",
    )

    /** What only later furnaces melt: the recipes the translation sends to every server before 1.13 are those of 1.12. */
    private val SMELTED = since(
        ProtocolVersion.v1_11_1 to "iron_sword iron_shovel iron_pickaxe iron_axe iron_hoe iron_helmet iron_chestplate iron_leggings iron_boots iron_horse_armor " +
            "golden_sword golden_shovel golden_pickaxe golden_axe golden_hoe golden_helmet golden_chestplate golden_leggings golden_boots golden_horse_armor " +
            "chainmail_helmet chainmail_chestplate chainmail_leggings chainmail_boots",
        ProtocolVersion.v1_12 to "white_terracotta orange_terracotta magenta_terracotta light_blue_terracotta yellow_terracotta lime_terracotta pink_terracotta gray_terracotta " +
            "light_gray_terracotta cyan_terracotta purple_terracotta blue_terracotta brown_terracotta green_terracotta red_terracotta black_terracotta",
    )

    private fun since(vararg releases: Pair<ProtocolVersion, String>) = releases.flatMap { (release, names) -> names.split(' ').map { minecraft(it) to release } }.toMap()

    /** The features a server speaking [protocol] can announce besides this client's own. */
    fun features(protocol: Int): Set<ResourceLocation> = EXPERIMENTS.filter { it.open(protocol) }.mapTo(HashSet()) { it.feature }

    /** [sets] of a server speaking [protocol] without what its furnaces do not melt yet. */
    fun recipes(protocol: Int, sets: Map<ResourceLocation, Set<Int>>, registries: Registries): Map<ResourceLocation, Set<Int>> {
        if (!ViaTranslation.older(protocol, ProtocolVersion.v1_12)) return sets
        return sets.mapValues { (set, items) -> if (set == FURNACE_INPUT) items.filterTo(HashSet()) { !lacks(SMELTED, protocol, registries.item[it].identifier) } else items }
    }

    /** Whether a server speaking [protocol] that announced [features] has all of [stack]: its item, potion, effects and enchantments, and those of the stacks in it. */
    fun has(protocol: Int, stack: ItemStack, registries: Registries, features: Set<ResourceLocation>): Boolean {
        if (!ViaTranslation.supports(protocol)) return true
        return has(protocol, stack.item, stack.components, registries, features)
    }

    private fun has(protocol: Int, item: Item, components: ItemComponents, registries: Registries, features: Set<ResourceLocation>): Boolean {
        if (!hasItem(protocol, item, registries, features)) return false
        return components.added.all { (type, value) ->
            when (type) {
                POTION_CONTENTS -> !lacks(POTIONS, protocol, potion(value, registries)) && hasEffects(protocol, (value as? Map<*, *>)?.get("custom_effects"), registries)
                STEW_EFFECTS -> hasEffects(protocol, value, registries)
                CONSUMABLE -> hasConsumeEffects(protocol, (value as? Map<*, *>)?.get("effects"), registries)
                DEATH_PROTECTION -> hasConsumeEffects(protocol, (value as? Map<*, *>)?.get("death_effects"), registries)
                ItemRules.ENCHANTMENTS, ItemRules.STORED_ENCHANTMENTS -> !ViaTranslation.older(protocol, ProtocolVersion.v1_21) || enchantments(value, registries).none { lacks(ENCHANTMENTS, protocol, it) }
                else -> hasStacks(protocol, value, registries, features)
            }
        }
    }

    private fun hasStacks(protocol: Int, value: Any?, registries: Registries, features: Set<ResourceLocation>): Boolean = when (value) {
        is ItemStack -> has(protocol, value.item, value.components, registries, features)
        is ItemStackTemplate -> registries.item.getOrNull(value.item)?.let { has(protocol, it, value.components, registries, features) } != false
        is Iterable<*> -> value.all { hasStacks(protocol, it, registries, features) }
        else -> true
    }

    /** Whether a server speaking [protocol] that announced [features] has [item]. */
    fun hasItem(protocol: Int, item: Item, registries: Registries, features: Set<ResourceLocation>): Boolean {
        return ViaTranslation.hasItem(protocol, registries.item.getId(item)) && !off(protocol, features) { item.identifier in it.items }
    }

    fun hasPotion(protocol: Int, potion: ResourceLocation, registries: Registries) = potion in registries.potion && !lacks(POTIONS, protocol, potion)

    /** Whether the creative menu of a server speaking [protocol] that announced [features] shows [stack]. */
    fun offers(protocol: Int, stack: ItemStack, registries: Registries, features: Set<ResourceLocation>): Boolean {
        if (!has(protocol, stack, registries, features)) return false
        val potion = potion(stack.components.added[POTION_CONTENTS], registries)
        val enchantments = enchantments(stack.components.added[ItemRules.STORED_ENCHANTMENTS], registries)
        return !off(protocol, features) { stack.item.identifier in it.bundles || potion in it.potions || enchantments.any(it.enchantments::contains) }
    }

    private fun potion(contents: Any?, registries: Registries) = ((contents as? Map<*, *>)?.get("potion_id") as? Int)?.let { registries.potion.getOrNull(it) }

    private fun enchantments(levels: Any?, registries: Registries): List<ResourceLocation> {
        val names = registries.synced[ENCHANTMENT] ?: return emptyList()
        return (levels as? Map<*, *>)?.keys.orEmpty().mapNotNull { id -> (id as? Int)?.let { names.getOrNull(it)?.first } }
    }

    private fun hasEffects(protocol: Int, effects: Any?, registries: Registries) = (effects as? Iterable<*>)?.all { hasEffect(protocol, (it as? Map<*, *>)?.get("type_id") as? Int, registries) } != false

    /** What consuming does: some steps apply effects, others remove the effects of a set. */
    private fun hasConsumeEffects(protocol: Int, steps: Any?, registries: Registries) = (steps as? Iterable<*>)?.all { step ->
        val effects = (step as? Map<*, *>)?.get("effects")
        if (effects is Codecs.IdSet) effects.ids?.all { hasEffect(protocol, it, registries) } != false else hasEffects(protocol, effects, registries)
    } != false

    private fun hasEffect(protocol: Int, id: Int?, registries: Registries) = !lacks(EFFECTS, protocol, id?.let { registries.statusEffect.getOrNull(it)?.identifier })

    private fun lacks(since: Map<ResourceLocation, ProtocolVersion>, protocol: Int, name: ResourceLocation?) = since[name]?.let { ViaTranslation.older(protocol, it) } == true

    private inline fun off(protocol: Int, features: Set<ResourceLocation>, part: (Experiment) -> Boolean) = EXPERIMENTS.any { it.feature !in features && it.open(protocol) && part(it) }
}
