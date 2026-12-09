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

package org.libreblock.protocol.protocol.buffers.codec

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer

class ItemComponentCodecsTest {

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Suppress("UNCHECKED_CAST")
    private fun <T> roundTrip(id: String, value: T, expected: ByteArray? = null) {
        val codec = ItemComponentCodecs.CODECS[id] as NetworkCodec<T>
        val out = OutByteBuffer()
        codec.write(out, value)
        val data = out.toArray()
        assertEquals(value, codec.read(InByteBuffer(data)), id)
        if (expected != null) assertArrayEquals(expected, data, id)
    }

    @Test
    fun `lookup by resource location`() {
        assertEquals(ItemComponentCodecs.CODECS["minecraft:food"], ItemComponentCodecs[ResourceLocation.of("minecraft:food")])
        assertThrows(IllegalArgumentException::class.java) { ItemComponentCodecs[ResourceLocation.of("minecraft:not_a_component")] }
    }

    @Test
    fun `custom data is nbt`() = roundTrip(
        "minecraft:custom_data",
        mapOf("a" to 1),
        bytes(0x0A, 0x03, 0x00, 0x01, 0x61, 0x00, 0x00, 0x00, 0x01, 0x00),
    )

    @Test
    fun `max stack size`() = roundTrip("minecraft:max_stack_size", 64, bytes(0x40))

    @Test
    fun `unbreakable has no fields`() = roundTrip("minecraft:unbreakable", Unit, bytes())

    @Test
    fun `custom name`() = roundTrip("minecraft:custom_name", "Hi", bytes(0x08, 0x00, 0x02, 0x48, 0x69))

    @Test
    fun `lore is a list of text`() = roundTrip(
        "minecraft:lore",
        listOf("Hi", "Yo"),
        bytes(0x02, 0x08, 0x00, 0x02, 0x48, 0x69, 0x08, 0x00, 0x02, 0x59, 0x6F),
    )

    @Test
    fun `item model record`() = roundTrip(
        "minecraft:item_model",
        mapOf("model" to "minecraft:thing"),
        bytes(0x0F, 0x6D, 0x69, 0x6E, 0x65, 0x63, 0x72, 0x61, 0x66, 0x74, 0x3A, 0x74, 0x68, 0x69, 0x6E, 0x67),
    )

    @Test
    fun `rarity enum`() = roundTrip("minecraft:rarity", mapOf("rarity" to 3), bytes(0x03))

    @Test
    fun `enchantments map`() = roundTrip("minecraft:enchantments", mapOf(3 to 4), bytes(0x01, 0x03, 0x04))

    @Test
    fun `can place on empty predicates`() = roundTrip("minecraft:can_place_on", mapOf("block_predicates" to emptyList<Any?>()), bytes(0x00))

    @Test
    fun `attribute modifiers list of records`() = roundTrip(
        "minecraft:attribute_modifiers",
        mapOf("attribute_modifiers" to listOf(mapOf(
            "attribute_id" to 2,
            "modifier_id" to "a:b",
            "value" to 1.0,
            "operation" to 1,
            "slot" to 2,
        ))),
        bytes(0x01, 0x02, 0x03, 0x61, 0x3A, 0x62, 0x3F, 0xF0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x02),
    )

    @Test
    fun `custom model data lists`() = roundTrip(
        "minecraft:custom_model_data",
        mapOf(
            "floats" to listOf(1.0f),
            "flags" to listOf(true),
            "strings" to listOf("s"),
            "colors" to listOf(7),
        ),
    )

    @Test
    fun `tooltip display`() = roundTrip(
        "minecraft:tooltip_display",
        mapOf("hide_tooltip" to true, "hidden_components" to listOf(1, 2)),
    )

    @Test
    fun `food record`() = roundTrip(
        "minecraft:food",
        mapOf("nutrition" to 4, "saturation_modifier" to 0.5f, "can_always_eat" to true),
        bytes(0x04, 0x3F, 0x00, 0x00, 0x00, 0x01),
    )

    @Test
    fun `consumable with inline sound and dispatched effects`() = roundTrip(
        "minecraft:consumable",
        mapOf(
            "consume_seconds" to 1.5f,
            "animation" to 1,
            "sound" to Codecs.IdOr(-1, mapOf("sound_name" to "s", "fixed_range" to null)),
            "has_consume_particles" to true,
            "effects" to listOf(
                mapOf(
                    "type" to 0,
                    "effects" to listOf(mapOf(
                        "type_id" to 1,
                        "details" to mapOf(
                            "amplifier" to 0,
                            "duration" to 20,
                            "ambient" to false,
                            "show_particles" to true,
                            "show_icon" to true,
                            "hidden_effect" to null,
                        ),
                    )),
                    "probability" to 0.25f,
                ),
                mapOf("type" to 2),
            ),
        ),
    )

    @Test
    fun `use cooldown optional present`() = roundTrip(
        "minecraft:use_cooldown",
        mapOf("seconds" to 1.0f, "cooldown_group" to "a:b"),
        bytes(0x3F, 0x80, 0x00, 0x00, 0x01, 0x03, 0x61, 0x3A, 0x62),
    )

    @Test
    fun `use cooldown optional absent`() = roundTrip(
        "minecraft:use_cooldown",
        mapOf("seconds" to 1.0f, "cooldown_group" to null),
        bytes(0x3F, 0x80, 0x00, 0x00, 0x00),
    )

    @Test
    fun `damage resistant id set by tag`() = roundTrip(
        "minecraft:damage_resistant",
        mapOf("types" to Codecs.IdSet("tag_name", null)),
        bytes(0x00, 0x08, 0x74, 0x61, 0x67, 0x5F, 0x6E, 0x61, 0x6D, 0x65),
    )

    @Test
    fun `repairable id set by ids`() = roundTrip(
        "minecraft:repairable",
        mapOf("items" to Codecs.IdSet(null, intArrayOf(1, 2))),
        bytes(0x03, 0x01, 0x02),
    )

    @Test
    fun `tool with optional rule fields`() = roundTrip(
        "minecraft:tool",
        mapOf(
            "rules" to listOf(
                mapOf("blocks" to Codecs.IdSet("b", null), "speed" to 2.0f, "correct_drop_for_blocks" to null),
                mapOf("blocks" to Codecs.IdSet(null, intArrayOf(3)), "speed" to null, "correct_drop_for_blocks" to true),
            ),
            "default_mining_speed" to 1.0f,
            "damage_per_block" to 3,
            "can_destroy_blocks_in_creative" to true,
        ),
    )

    @Test
    fun `lodestone tracker either branch present`() = roundTrip(
        "minecraft:lodestone_tracker",
        mapOf("has_global_position" to true, "dimension" to "d", "position" to 1L, "tracked" to false),
        bytes(0x01, 0x01, 0x64, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00),
    )

    @Test
    fun `lodestone tracker either branch absent`() = roundTrip(
        "minecraft:lodestone_tracker",
        mapOf("has_global_position" to false, "dimension" to null, "position" to null, "tracked" to true),
        bytes(0x00, 0x01),
    )

    @Test
    fun `break sound id or by id`() = roundTrip(
        "minecraft:break_sound",
        mapOf("sound_event" to Codecs.IdOr(5, null)),
        bytes(0x06),
    )

    @Test
    fun `resolvable profile partial`() = roundTrip(
        "minecraft:profile",
        mapOf("profile" to mapOf(
            "profile_kind" to 0,
            "username" to "steve",
            "uuid" to null,
            "properties" to emptyList<Any?>(),
            "body" to null,
            "cape" to null,
            "elytra" to null,
            "model" to null,
        )),
        bytes(0x00, 0x01, 0x05, 0x73, 0x74, 0x65, 0x76, 0x65, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00),
    )

    @Test
    fun `potion contents`() = roundTrip(
        "minecraft:potion_contents",
        mapOf(
            "potion_id" to 2,
            "custom_color" to null,
            "custom_effects" to listOf(mapOf(
                "type_id" to 1,
                "details" to mapOf(
                    "amplifier" to 1,
                    "duration" to -1,
                    "ambient" to true,
                    "show_particles" to false,
                    "show_icon" to true,
                    "hidden_effect" to null,
                ),
            )),
            "custom_name" to null,
        ),
    )

    @Test
    fun `trim id or inline and by id`() = roundTrip(
        "minecraft:trim",
        mapOf(
            "trim_material" to Codecs.IdOr(5, null),
            "trim_pattern" to Codecs.IdOr(-1, mapOf(
                "asset_name" to "x",
                "template_item" to 1,
                "description" to "d",
                "decal" to false,
            )),
        ),
    )

    @Test
    fun `instrument id or inline`() = roundTrip(
        "minecraft:instrument",
        mapOf("instrument" to Codecs.IdOr(-1, mapOf(
            "sound_event" to Codecs.IdOr(-1, mapOf("sound_name" to "s", "fixed_range" to 1.0f)),
            "use_duration" to 1.0f,
            "range" to 2.0f,
            "description" to "d",
        ))),
    )

    @Test
    fun `painting variant`() = roundTrip(
        "minecraft:painting/variant",
        mapOf("variant" to Codecs.IdOr(-1, mapOf(
            "width" to 1,
            "height" to 2,
            "asset_id" to "p",
            "title" to "t",
            "author" to null,
        ))),
    )

    @Test
    fun `bees list of records`() = roundTrip(
        "minecraft:bees",
        mapOf("bees" to listOf(mapOf(
            "entity_type" to 1,
            "entity_data" to mapOf("a" to 1),
            "ticks_in_hive" to 20,
            "min_ticks_in_hive" to 100,
        ))),
    )

    @Test
    fun `block state list of records`() = roundTrip(
        "minecraft:block_state",
        mapOf("properties" to listOf(
            mapOf("name" to "a", "value" to "b"),
            mapOf("name" to "c", "value" to "d"),
        )),
    )
}
