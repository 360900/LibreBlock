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

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer

/** Network formats of item data components, by component id. */
object ItemComponentCodecs {
    val SOUND_EVENT = Codecs.record("sound_name" to Codecs.IDENTIFIER, "fixed_range" to Codecs.optional(Codecs.FLOAT))
    val DYE_COLOR = Codecs.ENUM

    val PROPERTY = Codecs.of<Map<String, Any?>>({
        val name = readString()
        val exact = readBoolean()
        val exactValue = if (exact) readString() else null
        val minValue = if (exact) null else readString()
        val maxValue = if (exact) null else readString()
        linkedMapOf("name" to name, "is_exact_match" to exact, "exact_value" to exactValue, "min_value" to minValue, "max_value" to maxValue)
    }, {
        writeString(it["name"] as String)
        val exact = it["is_exact_match"] as Boolean
        writeBoolean(exact)
        if (exact) {
            writeString(it["exact_value"] as String)
        } else {
            writeString(it["min_value"] as String)
            writeString(it["max_value"] as String)
        }
    })

    /** Resolves the component codec from the play session's `minecraft:data_component_type` registry. */
    val EXACT_DATA_COMPONENT_MATCHER = Codecs.of<Map<String, Any?>>({
        val id = readVarInt()
        mapOf("type" to id, "value" to ItemComponentCodecs[componentType(this, id)].read(this))
    }, {
        val id = it["type"] as Int
        writeVarInt(id)
        ItemComponentCodecs[componentType(this, id)].write(this, it["value"])
    })

    val PARTIAL_DATA_COMPONENT_MATCHER = Codecs.record("type" to Codecs.ENUM, "predicate" to Codecs.NBT)

    val BLOCK_PREDICATE = Codecs.record(
        "blocks" to Codecs.optional(Codecs.ID_SET),
        "properties" to Codecs.optional(Codecs.list(PROPERTY)),
        "nbt" to Codecs.optional(Codecs.NBT),
        "data_components" to Codecs.list(EXACT_DATA_COMPONENT_MATCHER),
        "partial_data_component_predicates" to Codecs.list(PARTIAL_DATA_COMPONENT_MATCHER),
    )

    val FIREWORK_EXPLOSION = Codecs.record(
        "shape" to Codecs.ENUM,
        "colors" to Codecs.list(Codecs.INT),
        "fade_colors" to Codecs.list(Codecs.INT),
        "has_trail" to Codecs.BOOLEAN,
        "has_twinkle" to Codecs.BOOLEAN,
    )

    val POTION_EFFECT_DETAILS: NetworkCodec<Map<String, Any?>> = Codecs.lazy {
        Codecs.record(
            "amplifier" to Codecs.VAR_INT,
            "duration" to Codecs.VAR_INT,
            "ambient" to Codecs.BOOLEAN,
            "show_particles" to Codecs.BOOLEAN,
            "show_icon" to Codecs.BOOLEAN,
            "hidden_effect" to Codecs.optional(POTION_EFFECT_DETAILS),
        )
    }

    val POTION_EFFECT = Codecs.record("type_id" to Codecs.ENUM, "details" to POTION_EFFECT_DETAILS)

    val TRIM_MATERIAL = Codecs.record(
        "suffix" to Codecs.STRING,
        "overrides" to Codecs.list(Codecs.record("armor_material_type" to Codecs.IDENTIFIER, "overridden_asset_name" to Codecs.STRING)),
        "description" to Codecs.TEXT,
    )

    val TRIM_PATTERN = Codecs.record(
        "asset_name" to Codecs.STRING,
        "template_item" to Codecs.VAR_INT,
        "description" to Codecs.TEXT,
        "decal" to Codecs.BOOLEAN,
    )

    val CONSUME_EFFECT = Codecs.dispatch(listOf(
        Codecs.record("effects" to Codecs.list(POTION_EFFECT), "probability" to Codecs.FLOAT),
        Codecs.record("effects" to Codecs.ID_SET),
        Codecs.record(),
        Codecs.record("diameter" to Codecs.FLOAT),
        Codecs.record("sound" to SOUND_EVENT),
    ))

    val INSTRUMENT = Codecs.record(
        "sound_event" to Codecs.idOr(SOUND_EVENT),
        "use_duration" to Codecs.FLOAT,
        "range" to Codecs.FLOAT,
        "description" to Codecs.TEXT,
    )

    val JUKEBOX_SONG = Codecs.record(
        "sound_event" to Codecs.idOr(SOUND_EVENT),
        "description" to Codecs.TEXT,
        "duration" to Codecs.FLOAT,
        "output" to Codecs.VAR_INT,
    )

    val BANNER_PATTERN = Codecs.record("asset_id" to Codecs.IDENTIFIER, "translation_key" to Codecs.STRING)

    val KINETIC_WEAPON_CONDITIONS = Codecs.record(
        "max_duration_ticks" to Codecs.VAR_INT,
        "min_speed" to Codecs.FLOAT,
        "min_relative_speed" to Codecs.FLOAT,
    )

    private val PROFILE_PROPERTY = Codecs.record(
        "name" to Codecs.STRING,
        "value" to Codecs.STRING,
        "signature" to Codecs.optional(Codecs.STRING),
    )

    val GAME_PROFILE = Codecs.record(
        "uuid" to Codecs.UUID,
        "username" to Codecs.STRING,
        "properties" to Codecs.list(PROFILE_PROPERTY),
    )

    private val PARTIAL_PROFILE = Codecs.record(
        "username" to Codecs.optional(Codecs.STRING),
        "uuid" to Codecs.optional(Codecs.UUID),
        "properties" to Codecs.list(PROFILE_PROPERTY),
    )

    private val PROFILE_KIND = Codecs.either(GAME_PROFILE, PARTIAL_PROFILE)

    val RESOLVABLE_PROFILE = Codecs.of<Map<String, Any?>>({
        val kind = PROFILE_KIND.read(this)
        val profile = kind.value as Map<String, Any?>
        val result = linkedMapOf<String, Any?>("profile_kind" to if (kind.left) 1 else 0)
        if (kind.left) result["profile"] = profile else result.putAll(profile)
        result["body"] = Codecs.optional(Codecs.IDENTIFIER).read(this)
        result["cape"] = Codecs.optional(Codecs.IDENTIFIER).read(this)
        result["elytra"] = Codecs.optional(Codecs.IDENTIFIER).read(this)
        result["model"] = Codecs.optional(Codecs.VAR_INT).read(this)
        result
    }, {
        val kind = it["profile_kind"] as Int
        PROFILE_KIND.write(this, Codecs.Either(kind == 1, if (kind == 1) it["profile"] as Map<String, Any?> else it))
        Codecs.optional(Codecs.IDENTIFIER).write(this, it["body"] as String?)
        Codecs.optional(Codecs.IDENTIFIER).write(this, it["cape"] as String?)
        Codecs.optional(Codecs.IDENTIFIER).write(this, it["elytra"] as String?)
        Codecs.optional(Codecs.VAR_INT).write(this, it["model"] as Int?)
    })

    val PAINTING_VARIANT = Codecs.record(
        "width" to Codecs.INT,
        "height" to Codecs.INT,
        "asset_id" to Codecs.IDENTIFIER,
        "title" to Codecs.optional(Codecs.TEXT),
        "author" to Codecs.optional(Codecs.TEXT),
    )

    private val LODESTONE_POSITION = Codecs.either(
        Codecs.record("dimension" to Codecs.IDENTIFIER, "position" to Codecs.POSITION),
        Codecs.record(),
    )

    private val LODESTONE_TRACKER = Codecs.of<Map<String, Any?>>({
        val global = LODESTONE_POSITION.read(this)
        val location = global.value as Map<String, Any?>
        val tracked = readBoolean()
        linkedMapOf(
            "has_global_position" to global.left,
            "dimension" to location["dimension"],
            "position" to location["position"],
            "tracked" to tracked,
        )
    }, {
        val global = it["has_global_position"] as Boolean
        val location = if (global) mapOf("dimension" to it["dimension"], "position" to it["position"]) else emptyMap()
        LODESTONE_POSITION.write(this, Codecs.Either(global, location))
        writeBoolean(it["tracked"] as Boolean)
    })

    val CODECS: Map<String, NetworkCodec<*>> = linkedMapOf(
        "minecraft:custom_data" to Codecs.NBT,
        "minecraft:max_stack_size" to Codecs.VAR_INT,
        "minecraft:max_damage" to Codecs.VAR_INT,
        "minecraft:damage" to Codecs.VAR_INT,
        "minecraft:unbreakable" to Codecs.UNIT,
        "minecraft:custom_name" to Codecs.TEXT,
        "minecraft:item_name" to Codecs.TEXT,
        "minecraft:item_model" to Codecs.record("model" to Codecs.IDENTIFIER),
        "minecraft:lore" to Codecs.list(Codecs.TEXT),
        "minecraft:rarity" to Codecs.record("rarity" to Codecs.ENUM),
        "minecraft:enchantments" to Codecs.map(Codecs.VAR_INT, Codecs.VAR_INT),
        "minecraft:can_place_on" to Codecs.record("block_predicates" to Codecs.list(BLOCK_PREDICATE)),
        "minecraft:can_break" to Codecs.record("block_predicates" to Codecs.list(BLOCK_PREDICATE)),
        "minecraft:attribute_modifiers" to Codecs.record("attribute_modifiers" to Codecs.list(Codecs.record(
            "attribute_id" to Codecs.VAR_INT,
            "modifier_id" to Codecs.IDENTIFIER,
            "value" to Codecs.DOUBLE,
            "operation" to Codecs.ENUM,
            "slot" to Codecs.ENUM,
        ))),
        "minecraft:custom_model_data" to Codecs.record(
            "floats" to Codecs.list(Codecs.FLOAT),
            "flags" to Codecs.list(Codecs.BOOLEAN),
            "strings" to Codecs.list(Codecs.STRING),
            "colors" to Codecs.list(Codecs.INT),
        ),
        "minecraft:tooltip_display" to Codecs.record(
            "hide_tooltip" to Codecs.BOOLEAN,
            "hidden_components" to Codecs.list(Codecs.ENUM),
        ),
        "minecraft:repair_cost" to Codecs.VAR_INT,
        "minecraft:creative_slot_lock" to Codecs.UNIT,
        "minecraft:enchantment_glint_override" to Codecs.record("has_glint" to Codecs.BOOLEAN),
        "minecraft:intangible_projectile" to Codecs.record("empty" to Codecs.NBT),
        "minecraft:food" to Codecs.record(
            "nutrition" to Codecs.VAR_INT,
            "saturation_modifier" to Codecs.FLOAT,
            "can_always_eat" to Codecs.BOOLEAN,
        ),
        "minecraft:consumable" to Codecs.record(
            "consume_seconds" to Codecs.FLOAT,
            "animation" to Codecs.ENUM,
            "sound" to Codecs.idOr(SOUND_EVENT),
            "has_consume_particles" to Codecs.BOOLEAN,
            "effects" to Codecs.list(CONSUME_EFFECT),
        ),
        "minecraft:use_remainder" to Codecs.record("remainder" to Codecs.lazy { SlotCodec }),
        "minecraft:use_cooldown" to Codecs.record(
            "seconds" to Codecs.FLOAT,
            "cooldown_group" to Codecs.optional(Codecs.IDENTIFIER),
        ),
        "minecraft:use_effects" to Codecs.record(
            "can_sprint" to Codecs.BOOLEAN,
            "interact_vibrations" to Codecs.BOOLEAN,
            "speed_multiplier" to Codecs.FLOAT,
        ),
        "minecraft:minimum_attack_charge" to Codecs.record("minimum_attack_change" to Codecs.FLOAT),
        "minecraft:damage_type" to Codecs.record("damage_type" to Codecs.VAR_INT),
        "minecraft:damage_resistant" to Codecs.record("types" to Codecs.ID_SET),
        "minecraft:attack_range" to Codecs.record(
            "min_reach" to Codecs.FLOAT,
            "max_reach" to Codecs.FLOAT,
            "min_creative_reach" to Codecs.FLOAT,
            "max_creative_reach" to Codecs.FLOAT,
            "hitbox_margin" to Codecs.FLOAT,
            "mob_factor" to Codecs.FLOAT,
        ),
        "minecraft:tool" to Codecs.record(
            "rules" to Codecs.list(Codecs.record(
                "blocks" to Codecs.ID_SET,
                "speed" to Codecs.optional(Codecs.FLOAT),
                "correct_drop_for_blocks" to Codecs.optional(Codecs.BOOLEAN),
            )),
            "default_mining_speed" to Codecs.FLOAT,
            "damage_per_block" to Codecs.VAR_INT,
            "can_destroy_blocks_in_creative" to Codecs.BOOLEAN,
        ),
        "minecraft:weapon" to Codecs.record(
            "damage_per_attack" to Codecs.VAR_INT,
            "disable_blocking_for" to Codecs.FLOAT,
        ),
        "minecraft:enchantable" to Codecs.record("value" to Codecs.VAR_INT),
        "minecraft:equippable" to Codecs.record(
            "slot" to Codecs.ENUM,
            "equip_sound" to Codecs.idOr(SOUND_EVENT),
            "model" to Codecs.optional(Codecs.IDENTIFIER),
            "camera_overlay" to Codecs.optional(Codecs.IDENTIFIER),
            "allowed_entities" to Codecs.optional(Codecs.ID_SET),
            "dispensable" to Codecs.BOOLEAN,
            "swappable" to Codecs.BOOLEAN,
            "damage_on_hurt" to Codecs.BOOLEAN,
            "can_be_sheared" to Codecs.BOOLEAN,
            "shearing_sound" to Codecs.idOr(SOUND_EVENT),
        ),
        "minecraft:repairable" to Codecs.record("items" to Codecs.ID_SET),
        "minecraft:glider" to Codecs.UNIT,
        "minecraft:tooltip_style" to Codecs.record("style" to Codecs.IDENTIFIER),
        "minecraft:death_protection" to Codecs.record("effects" to Codecs.list(CONSUME_EFFECT)),
        "minecraft:blocks_attacks" to Codecs.record(
            "block_delay_seconds" to Codecs.FLOAT,
            "disable_cooldown_scale" to Codecs.FLOAT,
            "damage_reductions" to Codecs.list(Codecs.record(
                "horizontal_blocking_angle" to Codecs.FLOAT,
                "type" to Codecs.optional(Codecs.ID_SET),
                "base" to Codecs.FLOAT,
                "factor" to Codecs.FLOAT,
            )),
            "item_damage_threshold" to Codecs.FLOAT,
            "item_damage_base" to Codecs.FLOAT,
            "item_damage_factor" to Codecs.FLOAT,
            "bypassed_by" to Codecs.optional(Codecs.ID_SET),
            "block_sound" to Codecs.optional(Codecs.idOr(SOUND_EVENT)),
            "disable_sound" to Codecs.optional(Codecs.idOr(SOUND_EVENT)),
        ),
        "minecraft:stored_enchantments" to Codecs.map(Codecs.VAR_INT, Codecs.VAR_INT),
        "minecraft:dyed_color" to Codecs.INT,
        "minecraft:map_color" to Codecs.record("color" to Codecs.INT),
        "minecraft:map_id" to Codecs.record("id" to Codecs.VAR_INT),
        "minecraft:map_decorations" to Codecs.record("data" to Codecs.NBT),
        "minecraft:map_post_processing" to Codecs.record("type" to Codecs.ENUM),
        "minecraft:charged_projectiles" to Codecs.record("projectiles" to Codecs.list(Codecs.lazy { SlotCodec })),
        "minecraft:bundle_contents" to Codecs.record("items" to Codecs.list(Codecs.lazy { SlotCodec })),
        "minecraft:potion_contents" to Codecs.record(
            "potion_id" to Codecs.optional(Codecs.VAR_INT),
            "custom_color" to Codecs.optional(Codecs.INT),
            "custom_effects" to Codecs.list(POTION_EFFECT),
            "custom_name" to Codecs.optional(Codecs.STRING),
        ),
        "minecraft:potion_duration_scale" to Codecs.record("effect_multiplier" to Codecs.FLOAT),
        "minecraft:suspicious_stew_effects" to Codecs.record("effects" to Codecs.list(Codecs.record(
            "type_id" to Codecs.ENUM,
            "duration" to Codecs.VAR_INT,
        ))),
        "minecraft:writable_book_content" to Codecs.record("pages" to Codecs.list(Codecs.record(
            "raw_content" to Codecs.STRING,
            "filtered_content" to Codecs.optional(Codecs.STRING),
        ))),
        "minecraft:written_book_content" to Codecs.record(
            "raw_title" to Codecs.STRING,
            "filtered_title" to Codecs.optional(Codecs.STRING),
            "author" to Codecs.STRING,
            "generation" to Codecs.VAR_INT,
            "pages" to Codecs.list(Codecs.record(
                "raw_content" to Codecs.TEXT,
                "filtered_content" to Codecs.optional(Codecs.TEXT),
            )),
            "resolved" to Codecs.BOOLEAN,
        ),
        "minecraft:trim" to Codecs.record(
            "trim_material" to Codecs.idOr(TRIM_MATERIAL),
            "trim_pattern" to Codecs.idOr(TRIM_PATTERN),
        ),
        "minecraft:debug_stick_state" to Codecs.record("data" to Codecs.NBT),
        "minecraft:entity_data" to Codecs.record("entity_type" to Codecs.VAR_INT, "data" to Codecs.NBT),
        "minecraft:bucket_entity_data" to Codecs.record("data" to Codecs.NBT),
        "minecraft:block_entity_data" to Codecs.record("block_entity_type" to Codecs.VAR_INT, "data" to Codecs.NBT),
        "minecraft:instrument" to Codecs.record("instrument" to Codecs.idOr(INSTRUMENT)),
        "minecraft:piercing_weapon" to Codecs.record(
            "deals_knockback" to Codecs.BOOLEAN,
            "dismounts" to Codecs.BOOLEAN,
            "sound" to Codecs.optional(SOUND_EVENT),
            "hit_sound" to Codecs.optional(SOUND_EVENT),
        ),
        "minecraft:kinetic_weapon" to Codecs.record(
            "contact_cooldown_ticks" to Codecs.VAR_INT,
            "delay_ticks" to Codecs.VAR_INT,
            "dismount_conditions" to Codecs.optional(KINETIC_WEAPON_CONDITIONS),
            "knockback_conditions" to Codecs.optional(KINETIC_WEAPON_CONDITIONS),
            "damage_conditions" to Codecs.optional(KINETIC_WEAPON_CONDITIONS),
            "forward_movement" to Codecs.FLOAT,
            "damage_multiplier" to Codecs.FLOAT,
            "sound" to Codecs.optional(SOUND_EVENT),
            "hit_sound" to Codecs.optional(SOUND_EVENT),
        ),
        "minecraft:swing_animation" to Codecs.record("type" to Codecs.ENUM, "duration" to Codecs.VAR_INT),
        "minecraft:additional_trade_cost" to Codecs.record("additional_trade_cost" to Codecs.VAR_INT),
        "minecraft:dye" to Codecs.record("color" to DYE_COLOR),
        "minecraft:provides_trim_material" to Codecs.record("material" to Codecs.idOr(TRIM_MATERIAL)),
        "minecraft:ominous_bottle_amplifier" to Codecs.record("amplifier" to Codecs.VAR_INT),
        "minecraft:jukebox_playable" to Codecs.record("jukebox_song" to Codecs.idOr(JUKEBOX_SONG)),
        "minecraft:provides_banner_patterns" to Codecs.record("key" to Codecs.ID_SET),
        "minecraft:recipes" to Codecs.record("data" to Codecs.NBT),
        "minecraft:lodestone_tracker" to LODESTONE_TRACKER,
        "minecraft:firework_explosion" to Codecs.record("explosion" to FIREWORK_EXPLOSION),
        "minecraft:fireworks" to Codecs.record(
            "flight_duration" to Codecs.VAR_INT,
            "explosions" to Codecs.list(FIREWORK_EXPLOSION),
        ),
        "minecraft:profile" to Codecs.record("profile" to RESOLVABLE_PROFILE),
        "minecraft:note_block_sound" to Codecs.record("sound" to Codecs.IDENTIFIER),
        "minecraft:banner_patterns" to Codecs.record("layers" to Codecs.list(Codecs.record(
            "pattern_type" to Codecs.idOr(BANNER_PATTERN),
            "color" to DYE_COLOR,
        ))),
        "minecraft:base_color" to Codecs.record("color" to DYE_COLOR),
        "minecraft:pot_decorations" to Codecs.record("decorations" to Codecs.list(Codecs.ENUM)),
        "minecraft:container" to Codecs.record("items" to Codecs.list(Codecs.lazy { SlotCodec })),
        "minecraft:block_state" to Codecs.record("properties" to Codecs.list(Codecs.record(
            "name" to Codecs.STRING,
            "value" to Codecs.STRING,
        ))),
        "minecraft:bees" to Codecs.record("bees" to Codecs.list(Codecs.record(
            "entity_type" to Codecs.VAR_INT,
            "entity_data" to Codecs.NBT,
            "ticks_in_hive" to Codecs.VAR_INT,
            "min_ticks_in_hive" to Codecs.VAR_INT,
        ))),
        "minecraft:lock" to Codecs.record("key" to Codecs.NBT),
        "minecraft:container_loot" to Codecs.record("data" to Codecs.NBT),
        "minecraft:break_sound" to Codecs.record("sound_event" to Codecs.idOr(SOUND_EVENT)),
        "minecraft:sulfur_cube_content" to Codecs.record("content" to Codecs.lazy { SlotCodec }),
        "minecraft:villager/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:wolf/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:wolf/sound_variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:wolf/collar" to Codecs.record("color" to DYE_COLOR),
        "minecraft:fox/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:salmon/size" to Codecs.record("type" to Codecs.ENUM),
        "minecraft:parrot/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:tropical_fish/pattern" to Codecs.record("pattern" to Codecs.ENUM),
        "minecraft:tropical_fish/base_color" to Codecs.record("color" to DYE_COLOR),
        "minecraft:tropical_fish/pattern_color" to Codecs.record("color" to DYE_COLOR),
        "minecraft:mooshroom/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:rabbit/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:pig/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:pig/sound_variant" to Codecs.record("variant" to Codecs.VAR_INT),
        "minecraft:cow/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:cow/sound_variant" to Codecs.record("variant" to Codecs.VAR_INT),
        "minecraft:chicken/variant" to Codecs.record("variant" to Codecs.VAR_INT),
        "minecraft:chicken/sound_variant" to Codecs.record("variant" to Codecs.VAR_INT),
        "minecraft:frog/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:horse/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:painting/variant" to Codecs.record("variant" to Codecs.idOr(PAINTING_VARIANT)),
        "minecraft:llama/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:axolotl/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:zombie_nautilus/variant" to Codecs.record("variant" to Codecs.VAR_INT),
        "minecraft:cat/variant" to Codecs.record("variant" to Codecs.ENUM),
        "minecraft:cat/sound_variant" to Codecs.record("variant" to Codecs.VAR_INT),
        "minecraft:cat/collar" to Codecs.record("color" to DYE_COLOR),
        "minecraft:sheep/color" to Codecs.record("color" to DYE_COLOR),
        "minecraft:shulker/color" to Codecs.record("color" to DYE_COLOR),
    )

    @Suppress("UNCHECKED_CAST")
    operator fun get(type: ResourceLocation) = CODECS[type.toString()] as NetworkCodec<Any?>? ?: throw IllegalArgumentException("Unknown item component $type")

    private fun componentType(buffer: InByteBuffer, id: Int): ResourceLocation {
        buffer as PlayInByteBuffer
        return buffer.session.registries.dataComponentType[id]
    }

    private fun componentType(buffer: OutByteBuffer, id: Int): ResourceLocation {
        buffer as PlayOutByteBuffer
        return buffer.session.registries.dataComponentType[id]
    }
}
