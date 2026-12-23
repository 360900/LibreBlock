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

package org.libreblock.datafixer.stack

import org.libreblock.data.container.creative.HotbarFixer
import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ItemStackFixerTest {
    private val no = 0.toByte()
    private val yes = 1.toByte()
    private val hiddenDye = mapOf("hide_tooltip" to no, "hidden_components" to listOf("minecraft:dyed_color"))
    private val oldDye = mapOf("rgb" to 255, "show_in_tooltip" to no)

    private fun stack(id: String, vararg components: Pair<String, Any>) = mapOf("id" to "minecraft:$id", "count" to 1, "components" to components.associate { (key, value) -> (if (key.startsWith("!")) "!minecraft:${key.substring(1)}" else "minecraft:$key") to value })

    private fun fix(version: Int, stack: Map<String, Any>) = ItemStackFixer(version).fix(stack)
    private fun components(version: Int, id: String, vararg components: Pair<String, Any>) = (fix(version, stack(id, *components))["components"] as Map<*, *>).mapKeys { it.key.toString().replaceFirst("minecraft:", "") }
    private fun component(version: Int, name: String, value: Any, id: String = "stone") = components(version, id, name to value)[name]
    private fun entity(version: Int, vararg data: Pair<String, Any>) = component(version, "entity_data", mapOf(*data)) as Map<*, *>
    private fun block(version: Int, vararg data: Pair<String, Any>) = component(version, "block_entity_data", mapOf(*data)) as Map<*, *>
    private fun modifiers(version: Int, vararg modifiers: Map<String, Any>) = component(version, "attribute_modifiers", mapOf("modifiers" to modifiers.toList()))

    private fun showItem(vararg components: Pair<String, String>) =
        """{"text":"a","hoverEvent":{"action":"show_item","contents":{"id":"minecraft:stone","count":1,"components":{${components.joinToString { (key, value) -> "\"minecraft:$key\":$value" }}}}}}"""

    private fun hover(name: Any?) = (name as Map<*, *>)["hover_event"] as Map<*, *>

    @Test
    fun `a stack at the current version and one without components stay`() {
        assertEquals(mapOf("id" to "minecraft:stone", "count" to 1), fix(3818, mapOf("id" to "minecraft:stone", "count" to 1)))
        assertEquals(stack("stone", "dyed_color" to oldDye), fix(5136, stack("stone", "dyed_color" to oldDye)))
    }

    @Test
    fun `hidden dyed color`() {
        val components = components(3818, "leather_boots", "dyed_color" to oldDye)
        assertEquals(mapOf<String, Any>("dyed_color" to 255, "tooltip_display" to hiddenDye), components)
    }

    @Test
    fun `food becomes consumable`() {
        val components = components(3818, "apple", "food" to mapOf("nutrition" to 4, "saturation" to 2.4f, "effects" to emptyList<Any>()))
        assertEquals(mapOf<String, Any>("nutrition" to 4, "saturation" to 2.4f), components["food"])
        assertEquals(mapOf("consume_seconds" to 1.6f, "on_consume_effects" to emptyList<Any>(), "sound" to "minecraft:entity.generic.eat"), components["consumable"])
    }

    @Test
    fun `food effects and the converted item move`() {
        val effect = mapOf("id" to "minecraft:speed")
        val components = components(4000, "apple", "food" to mapOf("eat_seconds" to 0.8f, "using_converts_to" to mapOf("id" to "minecraft:chain", "count" to 1), "effects" to listOf(mapOf("effect" to effect), mapOf("effect" to effect, "probability" to 0.5f))))
        assertEquals(mapOf("id" to "minecraft:iron_chain", "count" to 1), components["use_remainder"])
        val consumable = components["consumable"] as Map<*, *>
        assertEquals(0.8f, consumable["consume_seconds"])
        assertEquals(listOf(1.0f, 0.5f).map { mapOf("type" to "minecraft:apply_effects", "effects" to listOf(effect), "probability" to it) }, consumable["on_consume_effects"])
    }

    @Test
    fun `modifiers with the same known name add up`() {
        val modifiers = modifiers(3818, mapOf("name" to "Random spawn bonus", "amount" to 0.5), mapOf("name" to "Random spawn bonus", "amount" to 0.25))
        assertEquals(listOf(mapOf("id" to "minecraft:random_spawn_bonus", "amount" to 0.75)), modifiers)
    }

    @Test
    fun `modifier uuids`() {
        assertEquals(listOf(mapOf("id" to "minecraft:00000001-0000-0002-0000-000300000004")), modifiers(3818, mapOf("uuid" to intArrayOf(1, 2, 3, 4), "name" to "x")))
        assertEquals(listOf(mapOf("id" to "minecraft:unknown")), modifiers(3818, mapOf("name" to "x")))
        val sprinting = intArrayOf(0x662A6B8D, 0xDA3E4C1C.toInt(), 0x881396EA.toInt(), 0x6097278D)
        assertEquals(
            listOf(mapOf("id" to "minecraft:sprinting", "amount" to 2.0), mapOf("id" to "minecraft:unknown", "amount" to 3.0)),
            modifiers(3818, mapOf("uuid" to sprinting, "amount" to 1.0), mapOf("amount" to 3.0), mapOf("uuid" to sprinting.toList(), "amount" to 2.0)),
        )
    }

    @Test
    fun `modifier attributes`() {
        assertEquals(listOf(mapOf("type" to "minecraft:max_health"), mapOf("type" to "minecraft:name_tag_distance")), modifiers(4000, mapOf("type" to "minecraft:generic.max_health"), mapOf("type" to "minecraft:nameplate_distance")))
    }

    @Test
    fun `lock names keep their quotes`() {
        assertEquals(mapOf("components" to mapOf("minecraft:custom_name" to "\"a\\\"b\"")), component(3818, "lock", "a\"b"))
        assertNull(component(3818, "lock", ""))
        assertNull(component(4100, "lock", mapOf("components" to mapOf("minecraft:custom_name" to "\"\""))))
    }

    @Test
    fun `fish variants`() {
        val components = components(3818, "tropical_fish_bucket", "bucket_entity_data" to mapOf("BucketVariantTag" to 117506305))
        assertEquals(listOf<Any?>("stripey", "orange", "gray"), listOf("pattern", "base_color", "pattern_color").map { components["tropical_fish/$it"] })
        assertEquals("cyan", components(3818, "axolotl_bucket", "bucket_entity_data" to mapOf("Variant" to 3))["axolotl/variant"])
        assertEquals("lucy", components(3818, "axolotl_bucket", "bucket_entity_data" to mapOf("Variant" to 9))["axolotl/variant"])
        assertEquals("small", components(3818, "salmon_bucket", "bucket_entity_data" to mapOf("type" to "small"))["salmon/size"])
    }

    @Test
    fun `painting variant`() {
        assertEquals(mapOf<String, Any>("painting/variant" to "minecraft:kebab"), components(4298, "painting", "entity_data" to mapOf("id" to "minecraft:painting", "variant" to "minecraft:kebab")))
        assertEquals(mapOf("id" to "minecraft:painting", "facing" to no), components(4298, "painting", "entity_data" to mapOf("id" to "minecraft:painting", "variant" to "minecraft:kebab", "facing" to no))["entity_data"])
    }

    @Test
    fun `pot decorations`() {
        fun side(name: String) = mapOf("id" to "minecraft:$name")
        assertEquals(mapOf("back" to side("arms_up_pottery_sherd"), "left" to side("brick"), "right" to side("brick"), "front" to side("brick")), component(3818, "pot_decorations", listOf("minecraft:arms_up_pottery_sherd")))
        assertEquals(listOf("", "minecraft:brick"), component(3818, "pot_decorations", listOf("", "minecraft:brick")))
        assertEquals(mapOf("back" to side("brick"), "left" to side("brick"), "right" to side("brick"), "front" to side("brick")), block(3818, "id" to "minecraft:decorated_pot")["sherds"])
    }

    @Test
    fun `click events`() {
        fun name(action: String, value: String) = component(3818, "custom_name", """{"text":"a","clickEvent":{"action":"$action","value":$value}}""") as Map<*, *>
        assertEquals(mapOf<Any?, Any?>("text" to "a"), name("open_url", "\"ftp://x\""))
        assertEquals(mapOf("action" to "open_url", "url" to "https://x"), name("open_url", "\"https://x\"")["click_event"])
        assertEquals(mapOf("action" to "run_command", "command" to "/a"), name("run_command", "\"/a\"")["click_event"])
        assertEquals(mapOf<Any?, Any?>("text" to "a"), name("run_command", "\"\u00A7a\""))
        assertEquals(mapOf("action" to "change_page", "page" to 1), name("change_page", "\"-3\"")["click_event"])
        assertEquals(mapOf<Any?, Any?>("text" to "a"), name("change_page", "\"x\""))
        assertEquals(mapOf("action" to "copy_to_clipboard", "value" to "x"), name("copy_to_clipboard", "\"x\"")["click_event"])
    }

    @Test
    fun `texts become structured`() {
        assertEquals("not json {", component(3818, "custom_name", "not json {"))
        assertEquals("null", component(3818, "custom_name", "null"))
        assertEquals("a", component(3818, "custom_name", "\"a\""))
        assertEquals(listOf(mapOf("text" to "a"), mapOf("text" to "b", "bold" to yes, "italic" to no)), component(3818, "lore", listOf("\"a\"", """{"text":"b","bold":"TRUE","italic":"x"}""")))
        assertEquals("""{"text":"b"}""", component(4290, "custom_name", """{"text":"b"}"""))
        val pages = component(3818, "written_book_content", mapOf("pages" to listOf("\"a\"", "\"b\""))) as Map<*, *>
        assertEquals(listOf("a", "b"), pages["pages"])
        val filtered = component(3818, "written_book_content", mapOf("pages" to listOf(mapOf("raw" to "\"a\"", "filtered" to "\"b\"")))) as Map<*, *>
        assertEquals(listOf(mapOf("raw" to "a", "filtered" to "b")), filtered["pages"])
    }

    @Test
    fun `old hover values`() {
        fun name(event: String) = hover(component(3818, "custom_name", """{"text":"a","hoverEvent":$event}"""))
        assertEquals(mapOf("action" to "show_text", "value" to "b"), name("""{"action":"show_text","value":"b"}"""))
        assertEquals(mapOf("action" to "show_text", "value" to "Legacy hoverEvent: {\"action\":\"show_item\",\"value\":\"b\"}"), name("""{"value":"b","action":"show_item"}"""))
        assertEquals(mapOf("action" to "show_item", "id" to "minecraft:stone", "count" to 1), name("""{"action":"show_item","contents":"minecraft:stone"}"""))
        assertEquals(mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to "x", "name" to "b"), name("""{"action":"show_entity","contents":{"type":"minecraft:pig","id":"x","name":"b"}}"""))
    }

    @Test
    fun `an item in a hover event gets no step before the texts are structured`() {
        val name = component(3818, "custom_name", showItem("fire_resistant" to "{}"))
        assertEquals(mapOf("action" to "show_item", "id" to "minecraft:stone", "count" to 1, "components" to mapOf("minecraft:fire_resistant" to emptyMap<String, Any>())), hover(name))
        assertEquals(mapOf<String, Any>("damage_resistant" to mapOf("types" to "#minecraft:is_fire")), components(3818, "stone", "fire_resistant" to emptyMap<String, Any>()))
        assertEquals(mapOf<String, Any>("!damage_resistant" to emptyMap<String, Any>()), components(3818, "stone", "!fire_resistant" to emptyMap<String, Any>()).mapKeys { it.key.replace("minecraft:", "") })
    }

    @Test
    fun `an item in a hover event gets the later steps`() {
        val hover = hover(component(3818, "custom_name", showItem("dyed_color" to """{"rgb":255,"show_in_tooltip":false}""")))
        assertEquals(mapOf("minecraft:dyed_color" to 255, "minecraft:tooltip_display" to hiddenDye), hover["components"])
        val named = hover(component(3818, "custom_name", showItem("custom_name" to """"{\"text\":\"b\"}"""")))
        assertEquals(mapOf("minecraft:custom_name" to """{"text":"b"}"""), named["components"])
    }

    @Test
    fun `an item in the name of a hovered entity`() {
        val item = mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:dyed_color" to oldDye))
        val name = mapOf("text" to "a", "hover_event" to mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to "x", "name" to mapOf("text" to "b", "hover_event" to item)))
        val inner = hover(hover(component(4300, "custom_name", name))["name"])
        assertEquals(mapOf("minecraft:dyed_color" to 255, "minecraft:tooltip_display" to hiddenDye), inner["components"])

        val old = """{"text":"a","hoverEvent":{"action":"show_entity","contents":{"type":"minecraft:pig","id":"x","name":${showItem("dyed_color" to """{"rgb":255,"show_in_tooltip":false}""")}}}}"""
        val kept = hover(component(3818, "custom_name", old))["name"] as Map<*, *>
        assertEquals(setOf<Any?>("text", "hoverEvent"), kept.keys)
        assertEquals(mapOf("minecraft:dyed_color" to oldDye), ((kept["hoverEvent"] as Map<*, *>)["contents"] as Map<*, *>)["components"])
    }

    @Test
    fun `texts and compounds in one list can be stored`() {
        val name = component(3818, "custom_name", """{"text":"","extra":["a",{"text":"b","bold":true}]}""") as Map<*, *>
        assertEquals(listOf(mapOf("text" to "a"), mapOf("text" to "b", "bold" to yes)), name["extra"])
    }

    @Test
    fun `chains in nested data`() {
        val display = entity(4500, "id" to "minecraft:block_display", "block_state" to mapOf("Name" to "minecraft:chain", "Properties" to mapOf("axis" to "x")))
        assertEquals(mapOf("id" to "minecraft:iron_chain", "properties" to mapOf("axis" to "x")), display["block_state"])
        assertEquals("minecraft:iron_chain[axis=x]", block(4500, "id" to "minecraft:jigsaw", "final_state" to "minecraft:chain[axis=x]")["final_state"])
        assertEquals("minecraft:iron_chain", block(4500, "id" to "minecraft:jigsaw", "final_state" to "chain")["final_state"])
        assertEquals(listOf(mapOf("blocks" to listOf("minecraft:iron_chain", "minecraft:stone"))), component(4000, "can_break", mapOf("predicates" to listOf(mapOf("blocks" to listOf("chain", "minecraft:stone"))))))
        assertEquals("minecraft:iron_chain", (component(4500, "container", listOf(mapOf("slot" to 0, "item" to mapOf("id" to "minecraft:chain", "count" to 1)))) as List<*>).let { ((it[0] as Map<*, *>)["item"] as Map<*, *>)["id"] })
        assertEquals("minecraft:iron_chain", component(4500, "use_remainder", "minecraft:chain"))
        assertEquals(listOf(mapOf("Slot" to no, "id" to "minecraft:iron_chain", "count" to 1)), block(4500, "id" to "minecraft:chest", "Items" to listOf(mapOf("Slot" to no, "id" to "minecraft:chain", "count" to 1)))["Items"])
    }

    @Test
    fun `explorer maps`() {
        fun map(version: Int, type: String, name: Any) = fix(version, stack("filled_map", "map_decorations" to mapOf("+" to mapOf("type" to "minecraft:$type")), "item_name" to name, "map_color" to 1))
        val mansion = map(5000, "mansion", mapOf("translate" to "filled_map.mansion"))
        assertEquals("minecraft:woodland_mansion_map", mansion["id"])
        assertEquals(setOf("minecraft:map_decorations"), (mansion["components"] as Map<*, *>).keys)
        assertEquals("minecraft:woodland_mansion_map", map(3818, "mansion", """{"translate":"filled_map.mansion"}""")["id"])
        val village = map(5000, "village_plains", mapOf("translate" to "filled_map.mansion"))
        assertEquals("minecraft:plains_village_map", village["id"])
        assertEquals(mapOf("translate" to "filled_map.mansion"), (village["components"] as Map<*, *>)["minecraft:item_name"])
        assertEquals(mapOf("translate" to "item.minecraft.buried_treasure_map"), component(5000, "item_name", mapOf("translate" to "filled_map.buried_treasure"), "map"))
        assertEquals("minecraft:filled_map", fix(5000, stack("filled_map"))["id"])
    }

    @Test
    fun `ominous banners`() {
        val name = """{"color":"gold","translate":"block.minecraft.ominous_banner"}"""
        val components = components(3818, "white_banner", "custom_name" to name)
        assertEquals(mapOf<String, Any>("item_name" to mapOf("translate" to "block.minecraft.ominous_banner"), "rarity" to "uncommon"), components)
        val block = block(3818, "id" to "minecraft:banner", "CustomName" to name, "components" to mapOf("minecraft:lore" to emptyList<Any>()))
        assertEquals(mapOf("minecraft:item_name" to mapOf("translate" to "block.minecraft.ominous_banner"), "minecraft:hide_additional_tooltip" to emptyMap<String, Any>(), "minecraft:rarity" to "uncommon"), block["components"])
    }

    @Test
    fun `lodestones, models and animations`() {
        assertEquals(mapOf("tracked" to no, "target" to mapOf("pos" to listOf(1, 2, 3), "dimension" to "minecraft:overworld")), components(3818, "compass", "lodestone_target" to mapOf("pos" to listOf(1, 2, 3), "dimension" to "minecraft:overworld", "tracked" to no))["lodestone_tracker"])
        assertEquals(mapOf("floats" to listOf(7.0f)), component(3818, "custom_model_data", 7))
        assertEquals(mapOf("floats" to listOf(0.0f)), component(3818, "custom_model_data", "x"))
        assertEquals(mapOf("asset_id" to "a", "equip_sound" to "minecraft:item.armor.equip_generic", "shearing_sound" to "minecraft:item.shears.snip"), component(3818, "equippable", mapOf("model" to "a")))
        assertEquals("trident", (component(4600, "consumable", mapOf("animation" to "spear")) as Map<*, *>)["animation"])
        val swing = components(5000, "stick", "swing_animation" to mapOf("type" to "stab"), "tooltip_display" to mapOf("hidden_components" to listOf("minecraft:swing_animation", "minecraft:map_color")), "block_transformer" to emptyMap<String, Any>(), "!block_transformer" to emptyMap<String, Any>())
        assertEquals(setOf("attack_animation", "interact_animation", "tooltip_display", "!block_transformer"), swing.keys.map { it.replace("minecraft:", "") }.toSet())
        assertEquals(mapOf("hidden_components" to listOf("minecraft:attack_animation", "minecraft:interact_animation")), swing["tooltip_display"])
    }

    @Test
    fun `hidden additional tooltip`() {
        val components = components(3818, "tropical_fish_bucket", "bucket_entity_data" to mapOf("BucketVariantTag" to 0), "hide_additional_tooltip" to emptyMap<String, Any>(), "hide_tooltip" to emptyMap<String, Any>())
        assertEquals(mapOf("hide_tooltip" to yes, "hidden_components" to listOf("minecraft:tropical_fish/pattern")), components["tooltip_display"])
        assertEquals(setOf("bucket_entity_data", "tropical_fish/pattern", "tropical_fish/base_color", "tropical_fish/pattern_color", "tooltip_display"), components.keys)
        val enchantments = components(3818, "stick", "enchantments" to mapOf("levels" to mapOf("minecraft:sharpness" to 1), "show_in_tooltip" to yes))
        assertEquals(mapOf<String, Any>("enchantments" to mapOf("minecraft:sharpness" to 1)), enchantments)
    }

    @Test
    fun `beds have no block entity data any more`() {
        assertEquals(emptyMap(), components(4800, "red_bed", "block_entity_data" to mapOf("id" to "minecraft:bed")))
        assertEquals(setOf<Any?>("id"), entity(4800, "id" to "minecraft:falling_block", "TileEntityData" to mapOf("id" to "minecraft:bed")).keys)
    }

    @Test
    fun `block entity steps`() {
        assertEquals(mapOf("name" to "Tester"), block(3818, "id" to "minecraft:skull", "SkullOwner" to "Tester")["profile"])
        assertEquals(emptyMap<String, Any>(), block(3818, "id" to "minecraft:skull", "ExtraType" to "a b")["profile"])
        val owner = mapOf("Name" to "Tester", "Id" to intArrayOf(1, 2, 3, 4).toList(), "Properties" to mapOf("textures" to listOf(mapOf("Value" to "v", "Signature" to "s"))))
        assertEquals(mapOf("name" to "Tester", "id" to listOf(1, 2, 3, 4), "properties" to listOf(mapOf("name" to "textures", "value" to "v", "signature" to "s"))), block(3818, "id" to "minecraft:skull", "SkullOwner" to owner)["profile"])
        assertEquals(5L, block(3818, "id" to "minecraft:jukebox", "IsPlaying" to yes, "TickCount" to 15L, "RecordStartTick" to 10L)["ticks_since_song_started"])
        assertEquals(mapOf("id" to "minecraft:furnace", "cooking_time_spent" to 1, "cooking_total_time" to 2, "lit_time_remaining" to 3, "lit_total_time" to 3), block(3818, "id" to "minecraft:furnace", "CookTime" to 1, "CookTimeTotal" to 2, "BurnTime" to 3))
        assertEquals(setOf<Any?>("id"), block(3818, "id" to "minecraft:brushable_block", "item" to mapOf("id" to "minecraft:air", "count" to 1)).keys)
        assertEquals(setOf<Any?>("id"), block(3818, "id" to "minecraft:chest", "Lock" to "").keys)
        assertEquals(mapOf("id" to "minecraft:sign", "front_text" to mapOf("messages" to listOf("a")), "allow_op_features" to yes), block(3818, "id" to "minecraft:sign", "front_text" to mapOf("messages" to listOf("\"a\""))))
        assertEquals(mapOf("id" to "minecraft:creaking_heart", "properties" to mapOf("creaking_heart_state" to "awake")), block(4200, "id" to "minecraft:piston", "blockState" to mapOf("Name" to "minecraft:creaking_heart", "Properties" to mapOf("active" to "true")))["blockState"])
    }

    @Test
    fun `trial spawner configurations`() {
        val potentials = listOf(mapOf("data" to mapOf("entity" to mapOf("id" to "minecraft:husk")), "weight" to 1))
        val equipped = listOf(mapOf("data" to mapOf("entity" to mapOf("id" to "minecraft:husk"), "equipment" to mapOf("loot_table" to "minecraft:equipment/trial_chamber_melee", "slot_drop_chances" to 0.0f)), "weight" to 1))
        val loot = listOf("key" to 3, "consumables" to 7).map { (name, weight) -> mapOf("data" to "minecraft:spawners/ominous/trial_chamber/$name", "weight" to weight) }
        val normal = arrayOf<Pair<String, Any>>("simultaneous_mobs" to 3.0f, "simultaneous_mobs_added_per_player" to 0.5f, "ticks_between_spawn" to 20)
        val ominous = mapOf("loot_tables_to_eject" to loot, "spawn_potentials" to equipped)
        fun configs(ominous: Map<String, Any>) = block(3818, "id" to "minecraft:trial_spawner", *normal, "spawn_potentials" to potentials, "ominous_config" to ominous).let { it["normal_config"] to it["ominous_config"] }
        val named = "minecraft:trial_chamber/melee/husk/normal" to "minecraft:trial_chamber/melee/husk/ominous"
        assertEquals<Any>(named, configs(ominous))
        assertEquals<Any>(named, configs(mapOf(*normal) + ominous))
        assertEquals<Any>(named, configs(mapOf("spawn_range" to 4, "total_mobs" to 6.0f, "total_mobs_added_per_player" to 2.0f, *normal) + ominous))
        assertEquals<Any>((mapOf(*normal) + mapOf("spawn_potentials" to potentials)) to (ominous + ("total_mobs" to 1.0f)), configs(ominous + ("total_mobs" to 1.0f)))
    }

    @Test
    fun `entity steps`() {
        fun id(version: Int, vararg data: Pair<String, Any>) = entity(version, *data)["id"]
        assertEquals("minecraft:cherry_chest_boat", id(4000, "id" to "minecraft:chest_boat", "Type" to "cherry"))
        assertEquals("minecraft:bamboo_raft", id(4000, "id" to "minecraft:boat", "Type" to "bamboo"))
        assertEquals("minecraft:oak_boat", id(4000, "id" to "minecraft:boat"))
        assertEquals("minecraft:lingering_potion", id(4300, "id" to "minecraft:potion", "Item" to mapOf("id" to "minecraft:lingering_potion", "count" to 1)))
        assertEquals("minecraft:splash_potion", id(4300, "id" to "minecraft:potion"))
        assertEquals("medium", entity(4000, "id" to "minecraft:salmon", "type" to "small")["type"])
        assertEquals("weathered", entity(4500, "id" to "minecraft:copper_golem", "weather_state" to 2)["weather_state"])

        val villager = entity(3818, "id" to "minecraft:villager", "FallDistance" to 1.0f, "Offers" to mapOf("Recipes" to listOf(mapOf("buyB" to mapOf("id" to "minecraft:air", "count" to 1), "maxUses" to 1))), "Attributes" to listOf(mapOf("Name" to "minecraft:generic.follow_range", "Base" to 48.0, "Modifiers" to listOf(mapOf("Name" to "Leader zombie bonus", "Amount" to 1.0, "Operation" to 2)))))
        assertEquals(listOf(mapOf("id" to "minecraft:follow_range", "base" to 16.0, "modifiers" to listOf(mapOf("amount" to 1.0, "operation" to "add_multiplied_total", "id" to "minecraft:leader_zombie_bonus")))), villager["attributes"])
        assertEquals(mapOf("Recipes" to listOf(mapOf("maxUses" to 1))), villager["Offers"])
        assertEquals(1.0, villager["fall_distance"])
        assertEquals(yes, villager["VillagerDataFinalized"])

        val saddle = mapOf("id" to "minecraft:saddle", "count" to 1)
        assertEquals(mapOf("id" to "minecraft:pig", "drop_chances" to mapOf("head" to 1.0f, "saddle" to 2.0f), "equipment" to mapOf("feet" to saddle, "saddle" to saddle)), entity(3818, "id" to "minecraft:pig", "Saddle" to yes, "ArmorDropChances" to listOf(0.085f, 0.085f, 0.085f, 1.0f), "ArmorItems" to listOf(saddle, emptyMap(), emptyMap(), emptyMap()), "HandItems" to listOf(emptyMap<String, Any>(), emptyMap())))

        val turtle = entity(4000, "id" to "minecraft:turtle", "HomePosX" to 1, "HomePosY" to 2, "HomePosZ" to 3, "TravelPosX" to 1, "HasEgg" to yes)
        assertEquals(setOf<Any?>("id", "home_pos", "has_egg"), turtle.keys)
        assertEquals(listOf(1, 2, 3), (turtle["home_pos"] as IntArray).toList())
        val cloud = mapOf("id" to "minecraft:area_effect_cloud", "Particle" to mapOf("block_state" to mapOf("Name" to "minecraft:chain")))
        assertEquals(cloud + ("potion_duration_scale" to 0.25f), entity(4200, *cloud.toList().toTypedArray()))
        assertEquals(mapOf("style" to "minecraft:default"), entity(4300, "id" to "minecraft:pig", "locator_bar_icon" to emptyMap<String, Any>())["locator_bar_icon"])
    }

    @Test
    fun `a stack that can not be upgraded is empty, the others stay`() {
        val broken = object : AbstractMap<String, Any>() {
            override val entries get() = throw IllegalStateException("broken")
            override val size get() = 1
        }
        val stone = mapOf("id" to "minecraft:stone", "count" to 1)
        assertEquals(listOf(stone, emptyMap(), stone), HotbarFixer.upgrade(listOf(stone, broken, stone), 5000))
    }

    @Test
    fun `numbers beyond a long fit into the saved data`() {
        assertEquals(mapOf("a" to listOf(BigInteger("18446744073709551617").toLong())), storable(mapOf("a" to listOf(BigInteger("18446744073709551617")))))
    }
}
