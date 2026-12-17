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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.ResourceLocationRegistry
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolder
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderOr
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderSet
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readValue
import org.libreblock.protocol.protocol.buffers.RegistryLookups.tag
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.recipes.book.RecipeBookCategories
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tables and test vectors of spec `data/builtin-registries`. */
class BuiltinRegistriesTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }

        /** Behavior, section 2: the tabulated registries and their entry counts. */
        private val COUNTS = mapOf(
            "particle_type" to 128, "mob_effect" to 41, "fluid" to 3, "villager_profession" to 15, "villager_type" to 7, "position_source_type" to 2, "attribute" to 40,
            "recipe_display" to 5, "slot_display" to 11, "menu" to 26, "command_argument_type" to 63, "data_component_type" to 123, "potion" to 48, "game_event" to 61,
            "block_entity_type" to 49, "consume_effect_type" to 5, "data_component_predicate_type" to 15, "recipe_book_category" to 13, "stat_type" to 9, "custom_stat" to 78,
            "number_format_type" to 3, "map_decoration_type" to 40, "command_suggestion_type" to 5, "context_key_set" to 32, "debug_subscription" to 16, "point_of_interest_type" to 21,
        )
    }

    private fun buffer(vararg ids: Int, tag: String? = null) = InByteBuffer(OutByteBuffer().apply {
        if (ids.isNotEmpty()) writeVarInt(ids[0])
        tag?.let { writeString(it) }
        for (id in ids.drop(1)) writeVarInt(id)
    }.toArray())

    private fun registry(name: String) = BuiltinRegistries[name].registry!!

    private fun value(name: String, id: Int): ResourceLocation = BuiltinRegistries[name].let { buffer(id).readValue(it.registry!!, it.default) }

    private fun holder(name: String, id: Int): ResourceLocation = buffer(id).readHolder(registry(name))

    /** Ids of [name] resolve to these entries, and its size is out of range. */
    private fun assertEntries(name: String, vararg entries: Pair<Int, String>) {
        val registry = BuiltinRegistries[name]
        assertEquals(COUNTS[name], registry.size, name)
        for ((id, entry) in entries) assertEquals(minecraft(entry), value(name, id), "$name $id")
        assertNull(registry[registry.size])
        assertFails { holder(name, registry.size) }
    }

    @Test
    fun `tables and counts`() {
        assertEquals(COUNTS.keys + setOf("entity_type", "block", "item", "sound_event"), BuiltinRegistries.names)
        assertEquals(26, COUNTS.size)
        for ((name, count) in COUNTS) {
            val registry = BuiltinRegistries[name]
            assertEquals(minecraft(name), registry.name)
            assertEquals(count, registry.size, name)
            assertEquals(count, registry.entries.toSet().size, name)
            for ((id, entry) in registry.entries.withIndex()) {
                assertEquals(id, registry.id(entry))
                assertEquals(entry, registry.registry!![id])
            }
        }
        assertEquals(859, COUNTS.keys.sumOf { BuiltinRegistries[it].size })
        for (name in listOf("entity_type", "block", "item")) assertNull(BuiltinRegistries[name].registry)
    }

    @Test
    fun `30 wire registries`() {
        assertEquals(30, BuiltinRegistries.identifiers.size)
        assertEquals((COUNTS.keys + setOf("entity_type", "block", "item", "sound_event")).map { minecraft(it) }.toSet(), BuiltinRegistries.identifiers)
    }

    @Test
    fun `defaulted registries`() {
        val defaults = BuiltinRegistries.names.mapNotNull { name -> BuiltinRegistries[name].default?.let { name to it.path } }.toMap()
        assertEquals(mapOf("fluid" to "empty", "villager_profession" to "none", "villager_type" to "plains", "game_event" to "step", "block" to "air", "item" to "air", "entity_type" to "pig"), defaults)
        for ((name, id) in mapOf("fluid" to 0, "villager_profession" to 0, "villager_type" to 2, "game_event" to 42)) {
            val registry = BuiltinRegistries[name]
            assertEquals(id, registry.id(registry.default!!), name)
            for (out in intArrayOf(registry.size, -1, Int.MAX_VALUE, Int.MIN_VALUE)) {
                assertEquals(registry.default, value(name, out), "$name $out")
                assertFails { holder(name, out) }
            }
        }
    }

    @Test
    fun `direct holder lookup in a defaulted registry`() {
        assertEquals(minecraft("desert"), holder("villager_type", 0))
        assertEquals(minecraft("plains"), holder("villager_type", 2))
        assertEquals(minecraft("taiga"), holder("villager_type", 6))
        assertFails { holder("villager_type", 7) }
        assertFails { holder("villager_type", -1) }
    }

    @Test
    fun `direct holder lookup`() {
        assertEquals(minecraft("speed"), holder("mob_effect", 0))
        assertEquals(minecraft("breath_of_the_nautilus"), holder("mob_effect", 39))
        assertEquals(minecraft("freezing"), holder("mob_effect", 40))
        assertFails { holder("mob_effect", 41) }
        assertFails { holder("mob_effect", -1) }
    }

    @Test
    fun `direct value lookup`() {
        assertEquals(minecraft("crafter_3x3"), value("menu", 7))
        assertEquals(minecraft("jukebox"), value("menu", 8))
        assertEquals(minecraft("anvil"), value("menu", 9))
        assertEquals(minecraft("stonecutter"), value("menu", 25))
        assertFails { value("menu", 26) }
        assertFails { value("menu", -1) }
    }

    @Test
    fun `inline or id holder lookup`() {
        val registry = ResourceLocationRegistry().apply { repeat(10) { addItem(minecraft("entry_$it"), it) } }
        fun read(value: Int) = buffer(value, 7).readHolderOr(registry) { readVarInt() }
        assertEquals(Codecs.IdOr(-1, 7), read(0))
        assertEquals(Codecs.IdOr<Int>(0, null), read(1))
        assertEquals(Codecs.IdOr<Int>(9, null), read(10))
        assertFails { read(11) }
        assertFails { read(-1) }
        assertFails { read(Int.MIN_VALUE) }
        assertFails { buffer(-1).readHolderOr(null) { readVarInt() } }
        assertFails { Codecs.idOr(Codecs.VAR_INT).read(buffer(-1)) }
    }

    @Test
    fun `holder set lookup`() {
        val potions = registry("potion")
        val tags = setOf(minecraft("douses_fire"))
        fun read(vararg ids: Int, tag: String? = null) = buffer(*ids, tag = tag).readHolderSet(potions, tags::contains)

        assertEquals(Codecs.IdSet("minecraft:douses_fire", null), read(0, tag = "minecraft:douses_fire"))
        assertFails { read(0, tag = "minecraft:unbound") }
        assertContentEquals(intArrayOf(), read(1).ids)
        val set = read(3, 0, 47)
        assertContentEquals(intArrayOf(0, 47), set.ids)
        assertEquals(listOf(minecraft("water"), minecraft("long_freezing")), set.ids!!.map { potions[it] })
        assertFails { read(2, 48) }
        assertFails { read(-1) }
        assertFails { read(Int.MIN_VALUE) }
        assertFails { read(Int.MAX_VALUE, 0) } // runs out of bytes without allocating the claimed size
        assertFails { Codecs.ID_SET.read(buffer(Int.MIN_VALUE)) }
        assertFails { ItemComponentCodecs.HOLDER_SET.read(buffer(Int.MAX_VALUE, 0)) }
    }

    @Test
    fun `tag id list`() {
        val fluids = registry("fluid")
        assertEquals(listOf(minecraft("water"), minecraft("lava"), minecraft("water")), fluids.tag(intArrayOf(-1, 1, 3, 2, 1)))
    }

    @Test
    fun `attribute ids`() = assertEntries(
        "attribute", 0 to "air_drag_modifier", 12 to "explosion_knockback_resistance", 13 to "entity_interaction_range", 32 to "spawn_reinforcements",
        38 to "waypoint_transmit_range", 39 to "waypoint_receive_range",
    )

    @Test
    fun `command ids`() {
        assertEntries("command_argument_type", 0 to "angle", 4 to "bool", 55 to "team_color", 62 to "word")
        assertEntries("command_suggestion_type", 0 to "ask_server", 4 to "literal")
        assertEntries("context_key_set", 0 to "empty", 1 to "generic", 16 to "barter", 31 to "hit_block")
    }

    @Test
    fun `particle, component and game event ids`() {
        assertEntries("particle_type", 0 to "angry_villager", 127 to "sulfur_cube_goo")
        assertEntries("data_component_type", 0 to "custom_data", 122 to "cushion/color")
        assertEquals(minecraft("block_activate"), holder("game_event", 0))
        assertEquals(minecraft("bounce"), holder("game_event", 9))
        assertEquals(minecraft("step"), holder("game_event", 42))
        assertEquals(minecraft("resonate_15"), holder("game_event", 60))
        assertFails { holder("game_event", 61) }
    }

    @Test
    fun `block entity, map decoration and poi ids`() {
        assertEntries("block_entity_type", 0 to "furnace", 48 to "potent_sulfur")
        assertEntries("map_decoration_type", 0 to "player", 8 to "mansion", 39 to "ocean_ruin_warm")
        assertEntries("point_of_interest_type", 0 to "armorer", 20 to "test_instance")
    }

    @Test
    fun `first and last ids`() {
        assertEntries("recipe_display", 0 to "crafting_shapeless", 4 to "smithing")
        assertEntries("slot_display", 0 to "empty", 10 to "composite")
        assertEntries("recipe_book_category", 0 to "crafting_building_blocks", 12 to "campfire")
        assertEntries("consume_effect_type", 0 to "apply_effects", 4 to "play_sound")
        assertEntries("data_component_predicate_type", 0 to "damage", 14 to "villager/variant")
        assertEntries("number_format_type", 0 to "blank", 2 to "fixed")
        assertEntries("position_source_type", 0 to "block", 1 to "entity")
        assertEntries("stat_type", 0 to "mined", 8 to "custom")
        assertEntries("custom_stat", 0 to "leave_game", 77 to "interact_with_smithing_table")
        assertEntries("debug_subscription", 0 to "dedicated_server_tick_time", 15 to "game_events")
    }

    @Test
    fun `edge case orders`() {
        fun id(name: String, entry: String) = BuiltinRegistries[name].id(minecraft(entry))
        assertEquals(0, id("villager_profession", "none"))
        assertEquals(11, id("villager_profession", "nitwit"))
        assertEquals(45, id("game_event", "unequip"))
        for (resonance in 1..15) assertEquals(45 + resonance, id("game_event", "resonate_$resonance"))
        assertEquals(listOf("crafter_3x3", "jukebox", "anvil"), BuiltinRegistries["menu"].entries.subList(7, 10).map { it.path })
        assertEquals(9, id("map_decoration_type", "monument"))
        assertEquals(listOf("banner_white", "banner_black"), listOf(10, 25).map { BuiltinRegistries["map_decoration_type"][it]!!.path })
        assertEquals(listOf("village_desert", "village_taiga"), listOf(27, 31).map { BuiltinRegistries["map_decoration_type"][it]!!.path })
    }

    @Test
    fun `differences from 26_3`() {
        fun id(name: String, entry: String) = BuiltinRegistries[name].id(minecraft(entry))
        assertEquals(-1, id("fluid", "flowing_water"))
        assertEquals(-1, id("fluid", "flowing_lava"))
        assertEquals(listOf(6, 9, 17, 27), listOf("below_name_distance", "bounciness", "friction_modifier", "name_tag_distance").map { id("attribute", it) })
        assertEquals(40, id("mob_effect", "freezing"))
        assertEquals(listOf(46, 47), listOf("freezing", "long_freezing").map { id("potion", it) })
        assertEquals(listOf(22, 61), listOf("nautilus_one_cm", "sleep_in_straw_bed").map { id("custom_stat", it) })
        assertEquals(listOf("abandoned_camp", "ancient_city", "desert_pyramid", "mineshaft", "ocean_ruin_warm"), BuiltinRegistries["map_decoration_type"].entries.subList(35, 40).map { it.path })
        assertEquals(-1, id("data_component_type", "map_color"))
        for (added in listOf("context_float_provider", "context_int_provider", "feature", "pattern", "slot_source", "swing_animation", "word", "quoted_string", "greedy_string")) {
            assertTrue(id("command_argument_type", added) >= 0, added)
        }
        assertEquals(BuiltinRegistries["command_argument_type"].entries.sortedBy { it.path }, BuiltinRegistries["command_argument_type"].entries)
    }

    @Test
    fun `component ids out of range fail`() {
        fun read(component: String, write: OutByteBuffer.() -> Unit) = ItemComponentCodecs[component].read(InByteBuffer(OutByteBuffer().apply(write).toArray()))
        fun check(component: String, size: Int, write: OutByteBuffer.(Int) -> Unit) {
            read(component) { write(size - 1) }
            assertFails(component) { read(component) { write(size) } }
            assertFails(component) { read(component) { write(-1) } }
        }
        check("minecraft:villager/variant", 7) { writeVarInt(it) }
        check("minecraft:potion_contents", 48) { writeBoolean(true); writeVarInt(it); writeBoolean(false); writeVarInt(0); writeBoolean(false) }
        check("minecraft:suspicious_stew_effects", 41) { writeVarInt(1); writeVarInt(it); writeVarInt(160) }
        check("minecraft:tooltip_display", 123) { writeBoolean(false); writeBoolean(false); writeVarInt(1); writeVarInt(it) }
        check("minecraft:block_entity_data", 49) { writeVarInt(it); writeByte(10); writeByte(0) }
        check("minecraft:attribute_modifiers", 40) { writeVarInt(1); writeVarInt(it); writeString("minecraft:a"); writeDouble(1.0); writeVarInt(0); writeVarInt(0); writeVarInt(0) }

        fun predicate(type: Int) = ItemComponentCodecs.PARTIAL_PREDICATE.read(InByteBuffer(OutByteBuffer().apply {
            writeBoolean(true)
            writeVarInt(type)
            if (type == 14) {
                writeNBTTag("minecraft:plains", true)
            } else {
                writeByte(10)
                writeByte(0)
            }
        }.toArray()))["type"]
        assertEquals(14, predicate(14))
        assertFails { predicate(15) }
    }

    @Test
    fun `client tables follow the registries`() {
        assertEquals(BuiltinRegistries["map_decoration_type"].entries, MapPinTypes.VALUES.map { it.identifier })
        assertEquals(BuiltinRegistries["recipe_book_category"].entries, RecipeBookCategories.VALUES.map { minecraft(it.path) })
        assertEquals(BuiltinRegistries["data_component_type"].entries.map { it.toString() }, ItemComponentCodecs.COMPONENT_IDS.keys.toList())
        assertEquals(ItemComponentCodecs.COMPONENT_IDS.keys, ItemComponentCodecs.CODECS.keys)
    }
}
