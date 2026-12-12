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

package org.libreblock.data.builtin

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.container.stack.DefaultComponentReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Table, test vectors and edge cases of spec `data/item-defaults`. */
class ItemDefaultsTableTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }

        private val COMMON = listOf("max_stack_size", "lore", "enchantments", "repair_cost", "use_effects", "attribute_modifiers", "rarity", "break_sound", "tooltip_display", "attack_animation", "interact_animation", "dispense_behavior")
        private val HEADWEAR = listOf("carved_pumpkin", "skeleton_skull", "wither_skeleton_skull", "player_head", "zombie_head", "creeper_head", "dragon_head", "piglin_head")
    }

    private val table = ItemDefaultsTable
    private val reader = DefaultComponentReader(null)

    private fun item(name: String) = table[minecraft(name)]!!

    private fun components(name: String) = item(name).components

    private operator fun Map<String, Any?>.invoke(type: String) = this["minecraft:$type"]

    @Suppress("UNCHECKED_CAST")
    private fun Any?.map() = this as Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Any?.list() = this as List<Any?>

    private fun network(name: String, type: String) = reader.read("minecraft:$type", components(name)(type))

    private fun modifiers(name: String) = components(name)("attribute_modifiers").list().map { it.map() }

    private fun amounts(name: String) = modifiers(name).associate { it["type"] to (it["amount"] as Number).toDouble() }

    private fun saturation(name: String) = (network(name, "food").map()["saturation"] as Float).toRawBits()

    @Test
    fun `registry ids and counts`() {
        assertEquals(1686, table.items.size)
        assertEquals(ItemDefaultsTable.ITEMS, table.items.size)
        assertEquals(minecraft("air"), table[0]!!.identifier)
        assertEquals(minecraft("ominous_bottle"), table[1685]!!.identifier)
        assertNull(table[1686])
        for ((id, item) in table.items.withIndex()) {
            assertEquals(id, item.id)
            assertEquals("minecraft", item.identifier.namespace)
            assertEquals(item, table[item.identifier])
        }
        assertEquals(75, item("oak_planks").id)
        assertEquals(502, item("resin_clump").id)
        assertEquals(1154, item("powder_snow_bucket").id)
    }

    @Test
    fun `common map and identity components`() {
        assertEquals(COMMON.map { "minecraft:$it" }, table.common.keys.toList())
        val air = components("air")
        assertEquals(COMMON.map { "minecraft:$it" } + listOf("minecraft:item_name", "minecraft:item_model"), air.keys.toList())
        assertEquals(64, air("max_stack_size"))
        assertEquals("common", air("rarity"))
        assertEquals("minecraft:entity.item.break", air("break_sound"))
        assertEquals("minecraft:default", air("dispense_behavior"))
        for (item in table.items) {
            assertTrue(item.components.keys.containsAll(table.common.keys), item.identifier.toString())
            assertEquals(item.identifier.toString(), item.components["minecraft:item_model"])
            assertEquals(mapOf("translate" to item.translationKey), item.components["minecraft:item_name"])
            assertTrue(item.translationKey.endsWith(".minecraft.${item.identifier.path}"))
        }
    }

    @Test
    fun `item names and models`() {
        assertEquals(Pair(mapOf("translate" to "block.minecraft.air"), "minecraft:air"), Pair(components("air")("item_name"), components("air")("item_model")))
        assertEquals(Pair(mapOf("translate" to "item.minecraft.powder_snow_bucket"), "minecraft:powder_snow_bucket"), Pair(components("powder_snow_bucket")("item_name"), components("powder_snow_bucket")("item_model")))
        assertEquals(Pair(mapOf("translate" to "item.minecraft.resin_clump"), "minecraft:resin_clump"), Pair(components("resin_clump")("item_name"), components("resin_clump")("item_model")))
        for (name in listOf("resin_clump", "redstone", "string", "wheat_seeds", "cocoa_beans", "pumpkin_seeds", "melon_seeds", "nether_wart", "carrot", "potato", "torchflower_seeds", "pitcher_pod", "beetroot_seeds", "sweet_berries", "glow_berries")) {
            assertEquals("item.minecraft.$name", item(name).translationKey)
        }
        assertEquals("block.minecraft.stone", item("stone").translationKey)
        assertEquals("item.minecraft.iron_sword", item("iron_sword").translationKey)
    }

    @Test
    fun `food saturation`() {
        assertEquals(0x3FE66667, saturation("beef"))
        assertEquals(0x40666667, saturation("carrot"))
        assertEquals(0x40E66667, saturation("mushroom_stew"))
        assertEquals(0x41666667, saturation("golden_carrot"))
        assertEquals(6.0f.toRawBits(), saturation("bread"))
        assertEquals(mapOf("nutrition" to 3, "saturation" to 1.8000001f, "can_always_eat" to false), network("beef", "food"))
        assertEquals(true, network("golden_apple", "food").map()["can_always_eat"])
    }

    @Test
    fun `durability declarations`() {
        for (item in table.items) {
            val components = item.components
            if ("minecraft:max_damage" !in components) continue
            assertEquals(1, components["minecraft:max_stack_size"], item.identifier.toString())
            assertEquals(0, components["minecraft:damage"], item.identifier.toString())
        }
        for (item in table.items) if ("minecraft:damage" in item.components) assertEquals(1, item.components["minecraft:max_stack_size"])
    }

    @Test
    fun `sword and axe modifiers`() {
        assertEquals<Any?>(mapOf("minecraft:attack_damage" to 5.0, "minecraft:attack_speed" to -2.4000000953674316), amounts("iron_sword"))
        assertEquals<Any?>(mapOf("minecraft:attack_damage" to 8.0, "minecraft:attack_speed" to -3.0999999046325684), amounts("iron_axe"))
        assertEquals(mapOf("item_damage_per_attack" to 2, "disable_blocking_for_seconds" to 5.0f), network("iron_axe", "weapon"))
        assertEquals("minecraft:axe", components("iron_axe")("block_transformer"))
        assertNull(components("iron_pickaxe")("block_transformer"))
        for (modifier in modifiers("iron_sword")) assertEquals(listOf("mainhand", "add_value", null), listOf(modifier["slot"], modifier["operation"], modifier["display"]))
        val ids = network("iron_sword", "attribute_modifiers").list().map { it.map()["id"] }
        assertEquals(listOf("minecraft:base_attack_damage", "minecraft:base_attack_speed"), ids)
    }

    @Test
    fun `sword tool rules`() {
        val tool = network("iron_sword", "tool").map()
        val rules = tool["rules"].list().map { it.map() }
        assertEquals(Codecs.IdSet(null, intArrayOf(BlockStateTable[minecraft("cobweb")]!!.id)), rules[0]["blocks"])
        assertEquals(listOf(15.0f, true), listOf(rules[0]["speed"], rules[0]["correct_for_drops"]))
        assertEquals(Codecs.IdSet("minecraft:sword_instantly_mines", null), rules[1]["blocks"])
        assertEquals(0x7F7FFFFF, (rules[1]["speed"] as Float).toRawBits())
        assertNull(rules[1]["correct_for_drops"])
        assertEquals(listOf(Codecs.IdSet("minecraft:sword_efficient", null), 1.5f), listOf(rules[2]["blocks"], rules[2]["speed"]))
        assertEquals(listOf(1.0f, 2, false), listOf(tool["default_mining_speed"], tool["damage_per_block"], tool["can_destroy_blocks_in_creative"]))
        val pickaxe = network("diamond_pickaxe", "tool").map()
        assertEquals(listOf(1, true), listOf(pickaxe["damage_per_block"], pickaxe["can_destroy_blocks_in_creative"]))
        assertEquals(listOf(Codecs.IdSet("minecraft:incorrect_for_diamond_tool", null), null, false), pickaxe["rules"].list()[0].map().let { listOf(it["blocks"], it["speed"], it["correct_for_drops"]) })
        assertEquals(listOf(Codecs.IdSet("minecraft:mineable/pickaxe", null), 8.0f, true), pickaxe["rules"].list()[1].map().let { listOf(it["blocks"], it["speed"], it["correct_for_drops"]) })
    }

    @Test
    fun spears() {
        val wooden = components("wooden_spear")
        assertEquals(mapOf("type" to "stab", "duration" to 13), wooden("attack_animation"))
        assertEquals(-2.4615384340286255, amounts("wooden_spear")["minecraft:attack_speed"])
        assertEquals(15, wooden("kinetic_weapon").map()["delay_ticks"])
        assertEquals(listOf("minecraft:item.spear_wood.use", "minecraft:item.spear_wood.hit"), wooden("kinetic_weapon").map().let { listOf(it["sound"], it["hit_sound"]) })
        assertEquals(listOf("minecraft:item.spear_wood.attack", "minecraft:item.spear_wood.hit"), wooden("piercing_weapon").map().let { listOf(it["sound"], it["hit_sound"]) })
        val diamond = components("diamond_spear")
        assertEquals(mapOf("type" to "stab", "duration" to 21), diamond("attack_animation"))
        assertEquals(-3.047619044780731, amounts("diamond_spear")["minecraft:attack_speed"])
        assertEquals(10, diamond("kinetic_weapon").map()["delay_ticks"])
        assertEquals(listOf("minecraft:item.spear.use", "minecraft:item.spear.hit"), diamond("kinetic_weapon").map().let { listOf(it["sound"], it["hit_sound"]) })
        val speeds = mapOf("stone" to -2.666666626930237, "copper" to -2.8235294818878174, "iron" to -2.9473683834075928, "golden" to -2.9473683834075928, "netherite" to -3.13043475151062)
        for ((material, speed) in speeds) assertEquals(speed, amounts("${material}_spear")["minecraft:attack_speed"], material)
        val kinetic = network("netherite_spear", "kinetic_weapon").map()
        assertEquals(listOf(10, 8, 0.38f, 1.2f), listOf(kinetic["contact_cooldown_ticks"], kinetic["delay_ticks"], kinetic["forward_movement"], kinetic["damage_multiplier"]))
        assertEquals(mapOf("max_duration_ticks" to 50, "min_speed" to 9.0f, "min_relative_speed" to 0.0f), kinetic["dismount_conditions"])
        assertEquals(mapOf("max_duration_ticks" to 175, "min_speed" to 0.0f, "min_relative_speed" to 4.6f), kinetic["damage_conditions"])
        assertEquals(mapOf("can_sprint" to true, "interact_vibrations" to false, "speed_multiplier" to 1.0f), network("iron_spear", "use_effects"))
        assertEquals(1.0f, network("iron_spear", "minimum_attack_charge"))
        for (material in speeds.keys + "wooden" + "diamond") {
            val spear = components("${material}_spear")
            assertNull(spear("tool"), material)
            assertEquals("minecraft:spear", spear("damage_type"))
        }
    }

    @Test
    fun armor() {
        val chestplate = components("netherite_chestplate")
        assertEquals(listOf(592, 0, 1), listOf(chestplate("max_damage"), chestplate("damage"), chestplate("max_stack_size")))
        val modifiers = network("netherite_chestplate", "attribute_modifiers").list().map { it.map() }
        assertEquals(listOf(8.0, 3.0, 0.10000000149011612), modifiers.map { it["amount"] })
        assertEquals(setOf("minecraft:armor.chestplate"), modifiers.map { it["id"] }.toSet())
        assertEquals(setOf(6), modifiers.map { it["slot"] }.toSet())
        assertEquals(listOf("minecraft:armor", "minecraft:armor_toughness", "minecraft:knockback_resistance"), modifiers("netherite_chestplate").map { it["type"] })
        val helmet = components("iron_helmet")
        assertEquals(165, helmet("max_damage"))
        assertEquals<Any?>(mapOf("minecraft:armor" to 2.0, "minecraft:armor_toughness" to 0.0), amounts("iron_helmet"))
        assertEquals("minecraft:item.shears.snip", helmet("equippable").map()["shearing_sound"])
        assertEquals("head", helmet("equippable").map()["slot"])
    }

    @Test
    fun `wolf and horse armor`() {
        val wolf = components("wolf_armor")
        assertEquals(64, wolf("max_damage"))
        assertEquals<Any?>(mapOf("minecraft:armor" to 11.0, "minecraft:armor_toughness" to 0.0), amounts("wolf_armor"))
        assertEquals(setOf("body"), modifiers("wolf_armor").map { it["slot"] }.toSet())
        assertEquals("minecraft:wolf", wolf("equippable").map()["allowed_entities"])
        assertEquals("minecraft:item.wolf_armor.break", wolf("break_sound"))
        assertNull(wolf("enchantable"))
        val horse = components("netherite_horse_armor")
        assertEquals(1, horse("max_stack_size"))
        for (type in listOf("max_damage", "damage", "enchantable", "repairable")) assertNull(horse(type), type)
        assertEquals<Any?>(mapOf("minecraft:armor" to 19.0, "minecraft:armor_toughness" to 3.0, "minecraft:knockback_resistance" to 0.10000000149011612), amounts("netherite_horse_armor"))
        assertEquals(setOf("body"), modifiers("netherite_horse_armor").map { it["slot"] }.toSet())
        assertEquals(mapOf("types" to "#minecraft:is_fire"), horse("damage_resistant"))
        assertEquals("#minecraft:can_wear_horse_armor", horse("equippable").map()["allowed_entities"])
        assertEquals(true, components("iron_nautilus_armor")("equippable").map()["equip_on_interact"])
    }

    @Test
    fun `cooking fuel references`() {
        assertEquals(mapOf("burn_time" to "minecraft:cooking/time_wood_blocks", "speed_multiplier" to "minecraft:cooking/speed_default"), network("oak_planks", "cooking_fuel"))
        assertEquals(300, table.fuelTime(item("oak_planks")))
        assertEquals(1600, table.fuelTime(item("coal")))
        assertEquals(4001, table.fuelTime(item("dried_kelp_block")))
        assertEquals(20000, table.fuelTime(item("lava_bucket")))
        assertEquals(listOf(67, 33), table.cookingTimes["minecraft:cooking/time_wool_carpets"])
        assertEquals(18, table.cookingTimes.size)
        assertEquals(listOf(table.cookingTimes["minecraft:cooking/time_roots"]!![0]), listOf(table.cookingTimes["minecraft:cooking/time_wood_blocks"]!![0]))
        assertEquals(listOf("blaze_powder"), table.items.filter { "minecraft:brewing_fuel" in it.components }.map { it.identifier.path })
        assertEquals(mapOf("layers" to "minecraft:compostable/low"), components("moss_carpet")("compostable"))
    }

    @Test
    fun `edge cases`() {
        for (name in listOf("pufferfish_bucket", "salmon_bucket", "cod_bucket", "tropical_fish_bucket")) {
            assertTrue("minecraft:food" in components(name) && "minecraft:consumable" !in components(name), name)
        }
        for (name in listOf("potion", "milk_bucket", "ominous_bottle")) assertTrue("minecraft:consumable" in components(name) && "minecraft:food" !in components(name), name)
        for (name in listOf("water_bucket", "lava_bucket", "dragon_breath")) assertNull(components(name)("use_remainder"), name)
        for (id in 1665..1672) {
            val copper = table[id]!!
            assertTrue(copper.identifier.path.endsWith("copper_chest"), copper.identifier.toString())
            assertEquals(listOf(null, null, "minecraft:default"), listOf(copper.components["minecraft:container"], copper.components["minecraft:cooking_fuel"], copper.components["minecraft:dispense_behavior"]))
        }
        assertNull(components("ender_chest")("container"))
        assertEquals("minecraft:honeycomb", components("honeycomb")("dispense_behavior"))
        assertNull(components("honeycomb")("block_transformer"))
        for (name in listOf("moss_carpet", "pale_moss_carpet")) assertTrue(components(name)("equippable") == null && components(name)("cooking_fuel") == null)
        for (wood in listOf("crimson", "warped")) for (kind in listOf("planks", "slab", "stairs", "fence", "fence_gate", "door", "trapdoor", "button", "pressure_plate", "sign", "hanging_sign", "shelf", "stem", "hyphae")) {
            assertNull(components("${wood}_$kind")("cooking_fuel"), "${wood}_$kind")
        }
        for (item in table.items) (item.components["minecraft:equippable"] as Map<*, *>?)?.let { assertTrue("shearing_sound" in it && "equip_sound" in it, item.identifier.toString()) }
        assertEquals(1, table.items.count { "minecraft:shears" == it.components["minecraft:dispense_behavior"] })
    }

    @Test
    fun `direct holder sets`() {
        assertEquals(mapOf("items" to "minecraft:phantom_membrane"), components("elytra")("repairable"))
        assertEquals(mapOf("items" to "minecraft:breeze_rod"), components("mace")("repairable"))
        assertEquals(listOf("minecraft:llama", "minecraft:trader_llama"), components("white_carpet")("equippable").map()["allowed_entities"])
        assertEquals("minecraft:poison", components("honey_bottle")("consumable").map()["on_consume_effects"].list().single().map()["effects"])
        assertEquals(listOf("minecraft:piglin", "minecraft:piglin_brute"), components("piglin_head")("mob_visibility").map()["targeting_entity_types"])
        assertEquals(Codecs.IdSet(null, intArrayOf(BlockStateTable[minecraft("cobweb")]!!.id)), (network("shears", "tool").map()["rules"].list()[0].map())["blocks"])
        assertEquals(mapOf("items" to Codecs.IdSet("minecraft:wooden_tool_materials", null)), network("shield", "repairable"))
    }

    @Test
    fun `waypoint hide`() {
        for (name in HEADWEAR) {
            val modifier = network(name, "attribute_modifiers").list().single().map()
            assertEquals(listOf("minecraft:waypoint_transmit_range_hide", -1.0, 2, 7, 1), listOf(modifier["id"], modifier["amount"], modifier["operation"], modifier["slot"], modifier["display_type"]), name)
            assertEquals(false, components(name)("equippable").map()["swappable"])
        }
        assertEquals("minecraft:misc/pumpkinblur", components("carved_pumpkin")("equippable").map()["camera_overlay"])
        assertEquals(emptyList<Any>(), components("pumpkin")("attribute_modifiers"))
    }

    @Test
    fun `consumable profiles`() {
        val honey = network("honey_bottle", "consumable").map()
        assertEquals(listOf(2.0f, 2, false), listOf(honey["consume_seconds"], honey["animation"], honey["has_consume_particles"]))
        assertEquals(Codecs.IdOr(BuiltinRegistries["sound_event"].id(minecraft("item.honey_bottle.drink")), null), honey["sound"])
        val pufferfish = network("pufferfish", "consumable").map()["effects"].list().single().map()
        assertEquals(1.0f, pufferfish["probability"])
        assertEquals(listOf(Pair(1200, 1), Pair(300, 2), Pair(300, 0)), pufferfish["effects"].list().map { it.map()["details"].map().let { details -> Pair(details["duration"], details["amplifier"]) } })
        assertEquals(0.8f, network("dried_kelp", "consumable").map()["consume_seconds"])
        assertEquals(mapOf("type" to 3, "diameter" to 16.0f, "directional_particles" to true), network("chorus_fruit", "consumable").map()["effects"].list().single())
        assertEquals(mapOf("seconds" to 1.0f, "cooldown_group" to null), network("ender_pearl", "use_cooldown"))
        val totem = network("totem_of_undying", "death_protection").map()["death_effects"].list().map { it.map() }
        assertEquals(listOf(2, 0), totem.map { it["type"] })
        assertEquals(listOf(900, 100, 800), totem[1]["effects"].list().map { it.map()["details"].map()["duration"] })
    }

    @Test
    fun `other profiles`() {
        val shield = network("shield", "blocks_attacks").map()
        assertEquals(listOf(0.25f, 1.0f, 3.0f, 1.0f, 1.0f), listOf(shield["block_delay_seconds"], shield["disable_cooldown_scale"], shield["item_damage_threshold"], shield["item_damage_base"], shield["item_damage_factor"]))
        assertEquals(listOf(mapOf("horizontal_blocking_angle" to 90.0f, "type" to null, "base" to 0.0f, "factor" to 1.0f)), shield["damage_reductions"])
        assertEquals(Codecs.IdSet("minecraft:bypasses_shield", null), shield["bypassed_by"])
        assertEquals(mapOf("flight_duration" to 1, "explosions" to emptyList<Any>()), network("firework_rocket", "fireworks"))
        val pot = network("decorated_pot", "pot_decorations").map()
        assertEquals(listOf("back", "left", "right", "front"), pot.keys.toList())
        assertEquals(setOf(table[minecraft("brick")]!!.id), pot.values.map { (it as org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate).item }.toSet())
        assertEquals(mapOf("messages" to listOf("", "", "", ""), "filtered_messages" to null, "color" to 15, "has_glowing_text" to false), network("oak_sign", "sign_text_front"))
        assertEquals(listOf(mapOf("name" to "level", "value" to "15")), network("light", "block_state"))
        assertEquals(16, components("white_banner")("max_stack_size"))
        assertEquals(1, components("oak_boat")("max_stack_size"))
        assertEquals(mapOf("id" to "minecraft:oak_boat"), components("oak_boat")("entity_data"))
        assertEquals("minecraft:boat", components("oak_boat")("dispense_behavior"))
        assertEquals(listOf(16, "light_blue"), listOf(components("light_blue_cushion")("max_stack_size"), components("light_blue_cushion")("cushion/color")))
        assertEquals(3, network("light_blue_dye", "dye"))
        assertEquals("rare", components("music_disc_pigstep")("rarity"))
        assertEquals("minecraft:pigstep", components("music_disc_pigstep")("jukebox_playable"))
        assertEquals("#minecraft:pattern_item/flower", components("flower_banner_pattern")("provides_banner_patterns"))
        assertEquals(true, network("nether_star", "enchantment_glint_override"))
        assertEquals(mapOf("types" to Codecs.IdSet("minecraft:is_explosion", null)), network("nether_star", "damage_resistant"))
        assertEquals(0.125f, network("tipped_arrow", "potion_duration_scale"))
        assertFalse("minecraft:enchantment_glint_override" in components("golden_apple"))
    }

    private fun unresolved(value: Any?): Boolean = when (value) {
        is Int -> value == -1
        is Codecs.IdOr<*> -> value.id == -1
        is Codecs.IdSet -> value.ids?.contains(-1) == true
        is org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate -> value.item == -1
        is Map<*, *> -> value.values.any(::unresolved)
        is List<*> -> value.any(::unresolved)
        else -> false
    }

    @Test
    fun `every default binds against the built-in tables`() {
        val session = setOf(
            "minecraft:block_transformer", "minecraft:damage_type", "minecraft:provides_pottery_pattern", "minecraft:chicken/variant", "minecraft:jukebox_playable", "minecraft:instrument",
            "minecraft:provides_trim_material", "minecraft:equippable", "minecraft:mob_visibility", "minecraft:entity_data",
        )
        val unresolved = HashSet<String>()
        for (item in table.items) for ((type, value) in item.components) {
            if (unresolved(reader.read(type, value))) unresolved += type
        }
        assertEquals(session, unresolved)
        assertFalse(unresolved(network("iron_helmet", "equippable")))
    }
}
