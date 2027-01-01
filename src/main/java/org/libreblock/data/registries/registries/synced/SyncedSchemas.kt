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

import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.particle.data.ParticleDataFactories
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector.Companion.has
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.Easings
import org.libreblock.data.world.environment.Timelines
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.tags.TagManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Network schema validation and decoding of synchronized registry entries (data/synced-registries, section 5). */
object SyncedSchemas {
    private val WORLD_CLOCK = minecraft("world_clock")
    private val TIMELINE = minecraft("timeline")
    private val DIMENSION_TYPE = minecraft("dimension_type")
    private val ENCHANTMENT = minecraft("enchantment")
    private val DAMAGE_TYPE = minecraft("damage_type")
    private val TEST_ENVIRONMENT = minecraft("test_environment")
    private val BLOCK_STATE_PROVIDER = minecraft("worldgen/block_state_provider")
    private val BLOCK = minecraft("block")
    private val FLUID = minecraft("fluid")
    private val BIOME = minecraft("worldgen/biome")
    private val ITEM = minecraft("item")
    private val ENTITY_TYPE = minecraft("entity_type")
    private val MOB_EFFECT = minecraft("mob_effect")
    private val PARTICLE = minecraft("particle_type")
    private val GAME_EVENT = minecraft("game_event")
    private val BLOCK_TRANSFORMER = minecraft("block_transformer")
    private val DIALOG = minecraft("dialog")
    private val SOUND_EVENT = minecraft("sound_event")
    private val ATTRIBUTE = minecraft("attribute")
    private val PROVIDER_TYPES = setOf("simple", "rule_based", "copy_properties", "weighted", "random_block", "rotated", "randomized_int", "noise", "noise_threshold", "dual_noise")
    private val SCALING = setOf("never", "when_caused_by_living_non_player", "always")
    internal val SLOTS = setOf("any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body", "saddle")
    internal val OPERATIONS = setOf("add_value", "add_multiplied_base", "add_multiplied_total")
    private val SOUND_VARIANTS = mapOf(
        "wolf_sound_variant" to listOf("ambient_sound", "death_sound", "growl_sound", "hurt_sound", "pant_sound", "whine_sound", "step_sound"),
        "pig_sound_variant" to listOf("ambient_sound", "hurt_sound", "death_sound", "step_sound", "eat_sound"),
        "cat_sound_variant" to listOf("ambient_sound", "stray_ambient_sound", "hiss_sound", "hurt_sound", "death_sound", "eat_sound", "beg_for_food_sound", "purr_sound", "purreow_sound"),
        "chicken_sound_variant" to listOf("ambient_sound", "hurt_sound", "death_sound", "step_sound"),
    )
    private val COW_SOUNDS = listOf("ambient_sound", "hurt_sound", "death_sound", "step_sound")
    private const val MIN_SCALE = 1.0E-5f
    private val CHAT_PARAMETERS = setOf("sender", "target", "content")
    private val DIRECTIONS = setOf("down", "up", "north", "south", "west", "east")
    private val DISPENSE_TYPES = setOf(
        "brush_armadillo", "charge_respawn_anchor", "convert_to_mud", "drop_item", "empty_bucket", "equip", "equip_chest", "equip_sulfur_cube",
        "fill_bottle", "fill_bucket", "grow_plant", "ignite", "insert_into_container", "place_armor_stand", "place_boat", "place_minecart",
        "place_block", "shear", "spawn_golem_from_carved_pumpkin", "spawn_mob", "spawn_tnt", "spawn_wither_from_wither_skeleton_skull",
        "shoot_projectile", "transform_block",
    )
    private val ENCHANTMENT_VALUE_COMPONENTS = setOf(
        "ammo_use", "armor_effectiveness", "block_experience", "damage", "damage_protection", "equipment_drops", "fishing_luck_bonus",
        "fishing_time_reduction", "item_damage", "knockback", "projectile_count", "projectile_piercing", "projectile_spread", "repair_with_xp",
        "smash_damage_per_fallen_block", "trident_return_acceleration",
    )
    private val ENCHANTMENT_ENTITY_COMPONENTS = setOf("hit_block", "location_changed", "post_attack", "post_piercing_attack", "projectile_spawned", "tick")
    private val ENCHANTMENT_EFFECTS = ENCHANTMENT_VALUE_COMPONENTS + ENCHANTMENT_ENTITY_COMPONENTS + setOf(
        "attributes", "crossbow_charge_time", "crossbow_charging_sounds", "damage_immunity", "mob_experience", "prevent_armor_change",
        "prevent_equipment_drop", "trident_sound", "trident_spin_attack_strength",
    )
    private val NUMBER_PROVIDERS = setOf(
        "abs", "negate", "avg", "max", "min", "mul", "add", "sub", "div", "mod", "pow", "conditional", "constant", "environment_attribute",
        "number_dispatcher", "storage", "uniform", "weighted_list",
    )
    private val INT_PROVIDERS = NUMBER_PROVIDERS + setOf("from_float", "floor_div", "floor_mod", "binomial", "score")
    private val FLOAT_PROVIDERS = NUMBER_PROVIDERS + setOf("ceil", "floor", "round", "truncate", "sin", "cos", "sqrt", "from_int", "length", "enchantment_level")

    /** Stands in for an identifier the client can not read; as a texture it draws the missing one. */
    const val UNREADABLE = "libreblock:unreadable"

    /** Set on a dimension type whose `min_y` or `height` the client could not read. */
    const val GUESSED_BOUNDS = "libreblock:guessed_bounds"
    private val UNKNOWN = mapOf("type" to UNREADABLE)
    private val SILENT = mapOf("sound_id" to UNREADABLE)
    private val VARIANT = mapOf("asset_id" to UNREADABLE, "baby_asset_id" to UNREADABLE)
    private val DESCRIBED = mapOf("asset_id" to UNREADABLE, "palette_id" to UNREADABLE, "description" to "", "translation_key" to "")
    private val NO_TEST = mapOf("type" to "all_of", "definitions" to emptyList<Any>())

    /** Readable entries: their fields stand in for those of an entry the client can not read. */
    private val DEFAULTS: Map<String, Any> = mapOf(
        "worldgen/biome" to mapOf("has_precipitation" to false, "temperature" to 0.8f, "downfall" to 0.4f, "effects" to mapOf("water_color" to 0x3F76E4)),
        "dimension_type" to mapOf(
            "has_skylight" to true, "has_ceiling" to false, "has_ender_dragon_fight" to false, "ambient_light" to 0.0f, "coordinate_scale" to 1.0, "min_y" to 0, "height" to 256,
            "logical_height" to 0, "infiniburn" to emptyList<String>(), "monster_spawn_light_level" to 0, "monster_spawn_block_light_limit" to 0,
        ),
        "timeline" to mapOf("clock" to "minecraft:overworld"),
        "painting_variant" to mapOf("asset_id" to UNREADABLE, "width" to 1, "height" to 1),
        "wolf_variant" to listOf("assets", "baby_assets").associateWith { mapOf("wild" to UNREADABLE, "tame" to UNREADABLE, "angry" to UNREADABLE) },
        "trim_material" to DESCRIBED, "trim_pattern" to DESCRIBED, "banner_pattern" to DESCRIBED,
        "damage_type" to mapOf("message_id" to "generic", "exhaustion" to 0.0f, "scaling" to "never"),
        "enchantment" to mapOf("min_cost" to 0, "max_cost" to 0).mapValues { mapOf("base" to 0, "per_level_above_first" to 0) } +
            mapOf("description" to "", "supported_items" to emptyList<String>(), "weight" to 1, "max_level" to 1, "anvil_cost" to 0, "slots" to emptyList<String>()),
        "instrument" to mapOf("sound_event" to SILENT, "use_duration" to 0.0f, "range" to 1.0f, "description" to ""),
        "jukebox_song" to mapOf("sound_event" to SILENT, "description" to "", "length_in_seconds" to 1.0f, "comparator_output" to 0),
        "sulfur_cube_archetype" to mapOf(
            "items" to emptyList<String>(), "attribute_modifiers" to emptyList<Any>(), "knockback_modifiers" to mapOf("horizontal_power" to 0.0f, "vertical_power" to 0.0f),
            "sound_settings" to mapOf("push_sound_impulse_threshold" to 0.0f, "push_sound_cooldown" to 0.0f),
        ),
        "test_environment" to NO_TEST, "test_instance" to mapOf("type" to "block_based", "environment" to NO_TEST, "structure" to UNREADABLE, "max_ticks" to 1),
        "chat_type" to listOf("chat", "narration").associateWith { mapOf("translation_key" to "chat.type.text", "parameters" to listOf("sender", "content")) },
        "worldgen/block_state_provider" to UNKNOWN, "block_transformer" to listOf(mapOf("block_state_provider" to UNKNOWN)), "dispense_behavior" to emptyList<Any>(),
        "dialog" to mapOf("type" to "minecraft:notice", "title" to ""),
    ) + SOUND_VARIANTS.keys.associateWith { mapOf("adult_sounds" to emptyMap<String, Any>(), "baby_sounds" to emptyMap<String, Any>()) }

    private val probes = ThreadLocal.withInitial { false }
    private val wire = ThreadLocal.withInitial { false }

    /** Configuration entries are decoded without the recovery used for local data. */
    fun decodeWire(registry: ResourceLocation, data: Any?, references: SyncedReferences, registries: Registries): Any? {
        val previous = wire.get()
        wire.set(true)
        try {
            return read(registry, data, references, registries)
        } finally {
            wire.set(previous)
        }
    }

    /** Whether this thread only tries which parts of an entry are readable: nothing is logged for that. */
    val probing: Boolean get() = probes.get()

    /** Decodes local or translated data, repairing unreadable fields with defaults. */
    fun decode(registry: ResourceLocation, data: Any?, references: SyncedReferences = SyncedReferences(), registries: Registries? = null, name: ResourceLocation? = null): Any? {
        fun readable(value: Any?) = try {
            probes.set(true)
            read(registry, value, SyncedReferences(), registries)
            true
        } catch (_: RuntimeException) {
            false
        } finally {
            probes.set(false)
        }
        if (readable(data)) return read(registry, data, references, registries)
        val dropped = ArrayList<String>()
        val repaired = repair(data, DEFAULTS[registry.path] ?: VARIANT, "", dropped, ::readable)
        val lost = when {
            dropped.isEmpty() -> "a field is missing"
            "" in dropped -> "without all of it"
            else -> "without:${dropped.joinToString()}"
        }
        warn("Unreadable $registry entry${name?.let { " $it" }.orEmpty()}, $lost,")
        val entry = read(registry, repaired, references, registries)
        return if (registry == DIMENSION_TYPE && bounds(data) != bounds(repaired)) entry.compound() + (GUESSED_BOUNDS to true) else entry
    }

    private fun bounds(dimension: Any?) = listOf("min_y", "height").map { ((dimension as? Map<*, *>)?.get(it) as? Number)?.toInt() }

    /** The most of [value] that is [readable], filled up from [default]; null when nothing is. */
    private fun repair(value: Any?, default: Any?, path: String, dropped: MutableList<String>, readable: (Any?) -> Boolean): Any? {
        if (readable(value)) return value
        if (value is List<*>) {
            val kept = value.mapIndexedNotNull { index, element -> repair(element, (default as? List<*>)?.firstOrNull(), "$path $index", dropped) { readable(listOf(it)) } }
            if (readable(kept)) return kept
        }
        var out = default as? Map<*, *> ?: emptyMap<Any?, Any?>()
        if (value !is Map<*, *> || !readable(out)) return default.also { dropped += path }
        // the bounds of a container's values are plain values beside it, such as the period of a timeline
        val (plain, containers) = value.entries.partition { it.value is Number || it.value is String || it.value is Boolean }
        for ((key, child) in plain + containers) {
            repair(child, out[key], "$path $key", dropped) { readable(out + (key to it)) }?.let { out = out + (key to it) }
        }
        // a field can depend on one that came after it
        for ((key, child) in value) if (out[key] != child && readable(out + (key to child))) {
            out = out + (key to child)
            dropped.removeIf { it == "$path $key" || it.startsWith("$path $key ") }
        }
        return out
    }

    /** Validates [data] and returns its decoded network form with schema defaults materialized and dropped fields removed. */
    private fun read(registry: ResourceLocation, data: Any?, references: SyncedReferences, registries: Registries?): Any? {
        if (registry.namespace != "minecraft") return data
        return when (registry.path) {
            "worldgen/biome" -> biome(data, references)
            "dimension_type" -> dimensionType(data.compound(), references, registries)
            "timeline" -> timeline(data.compound(), references)
            "painting_variant" -> data.compound().let {
                val width = it.int("width")
                val height = it.int("height")
                require(width in 1..16 && height in 1..16) { "Painting size out of range" }
                val out = linkedMapOf<String, Any?>("asset_id" to identifier(it["asset_id"], "asset_id"), "width" to width, "height" to height)
                it["title"]?.let { title -> out["title"] = text(title, references) }
                it["author"]?.let { author -> out["author"] = text(author, references) }
                out
            }

            "wolf_variant" -> data.compound().let { variant ->
                val out = linkedMapOf<String, Any?>()
                for (key in arrayOf("assets", "baby_assets")) {
                    val assets = variant[key].compound()
                    out[key] = linkedMapOf(
                        "wild" to identifier(assets["wild"], "$key.wild"),
                        "tame" to identifier(assets["tame"], "$key.tame"),
                        "angry" to identifier(assets["angry"], "$key.angry"),
                    )
                }
                out
            }

            "pig_variant", "chicken_variant" -> variant(data, "normal", "cold")
            "cow_variant" -> variant(data, "normal", "cold", "warm")
            "cat_variant" -> data.compound().let { linkedMapOf("asset_id" to identifier(it["asset_id"], "asset_id"), "baby_asset_id" to identifier(it["baby_asset_id"], "baby_asset_id")) }
            "frog_variant" -> data.compound().let { linkedMapOf("asset_id" to identifier(it["asset_id"], "asset_id")) }
            "zombie_nautilus_variant" -> data.compound().let {
                it.enum("model", "normal", "warm")
                linkedMapOf("model" to it.stringOr("model", "normal"), "asset_id" to identifier(it["asset_id"], "asset_id"))
            }

            "wolf_sound_variant", "pig_sound_variant", "cat_sound_variant", "chicken_sound_variant" -> data.compound().let { variant ->
                val out = linkedMapOf<String, Any?>()
                for (age in arrayOf("adult_sounds", "baby_sounds")) out[age] = sounds(variant[age].compound(), SOUND_VARIANTS[registry.path]!!, references)
                out
            }

            "cow_sound_variant" -> sounds(data.compound(), COW_SOUNDS, references)
            "world_clock" -> data.compound().let { emptyMap<String, Any?>() }
            "trim_material" -> data.compound().let {
                val description = text(it["description"] ?: throw IllegalArgumentException("Missing description"), references)
                linkedMapOf("palette_id" to identifier(it["palette_id"], "palette_id"), "description" to description)
            }

            "trim_pattern" -> data.compound().let {
                val description = text(it["description"] ?: throw IllegalArgumentException("Missing description"), references)
                linkedMapOf("asset_id" to identifier(it["asset_id"], "asset_id"), "description" to description, "decal" to it.bool("decal", false))
            }

            "banner_pattern" -> data.compound().let {
                linkedMapOf("asset_id" to identifier(it["asset_id"], "asset_id"), "translation_key" to it.string("translation_key"))
            }

            "decorated_pot_pattern" -> data.compound().let { linkedMapOf("asset_id" to identifier(it["asset_id"], "asset_id")) }
            "damage_type" -> data.compound().let {
                it.required("message_id"); it.float("exhaustion")
                require(it.string("scaling") in SCALING) { "Unknown damage scaling ${it["scaling"]}" }
                it.enum("effects", "hurt", "thorns", "drowning", "burning", "poking", "freezing")
                it.enum("death_message_type", "default", "fall_variants", "intentional_game_design")
                linkedMapOf(
                    "message_id" to it.string("message_id"), "scaling" to it.string("scaling"), "exhaustion" to it.float("exhaustion"),
                    "effects" to it.stringOr("effects", "hurt"), "death_message_type" to it.stringOr("death_message_type", "default"),
                )
            }

            "enchantment" -> enchantment(data.compound(), references)
            "instrument" -> data.compound().let {
                val description = text(it["description"] ?: throw IllegalArgumentException("Missing description"), references)
                val useDuration = it.float("use_duration")
                val range = it.float("range")
                require(totalCompare(useDuration, 0.0f) >= 0 && totalCompare(useDuration, Float.MAX_VALUE) <= 0) { "Invalid use duration $useDuration" }
                require(totalCompare(range, 0.0f) > 0 && totalCompare(range, Float.MAX_VALUE) <= 0) { "Invalid range $range" }
                val damage = it.int("durability_damage", 0)
                require(damage >= 0) { "Negative durability damage" }
                linkedMapOf(
                    "sound_event" to soundHolder(it["sound_event"] ?: throw IllegalArgumentException("Missing sound_event"), references),
                    "use_duration" to useDuration, "range" to range, "durability_damage" to damage, "description" to description,
                )
            }

            "jukebox_song" -> data.compound().let {
                val description = text(it["description"] ?: throw IllegalArgumentException("Missing description"), references)
                val length = it.float("length_in_seconds")
                require(totalCompare(length, 0.0f) > 0 && totalCompare(length, Float.MAX_VALUE) <= 0) { "Non-positive song length" }
                linkedMapOf(
                    "sound_event" to soundHolder(it["sound_event"] ?: throw IllegalArgumentException("Missing sound_event"), references),
                    "description" to description, "length_in_seconds" to length, "comparator_output" to it.int("comparator_output").also { v -> require(v in 0..15) { "Comparator output out of range" } },
                )
            }

            "sulfur_cube_archetype" -> data.compound().let { map ->
                val itemSet = map["items"] ?: throw IllegalArgumentException("Missing items")
                references.holderSet(ITEM, itemSet)
                val modifiers = (map["attribute_modifiers"] as? List<*> ?: throw IllegalArgumentException("Missing attribute_modifiers")).map { modifier ->
                    val record = modifier.compound()
                    val attribute = identifier(record["attribute"], "attribute")
                    references.element(ATTRIBUTE, attribute)
                    val id = identifier(record["id"], "id")
                    val amount = record["amount"] as? Number ?: throw IllegalArgumentException("Invalid amount ${record["amount"]}")
                    require(record.string("operation") in OPERATIONS) { "Unknown attribute operation ${record["operation"]}" }
                    linkedMapOf("attribute" to attribute, "id" to id, "amount" to amount, "operation" to record.string("operation"))
                }
                val buoyant = map.bool("buoyant", false)
                val explosion = map["explosion"]?.compound()?.let { explosion ->
                    val power = explosion.int("power")
                    require(power >= 0) { "Explosion power out of range" }
                    val fuse = explosion.int("fuse")
                    require(fuse >= 1) { "Explosion fuse out of range" }
                    linkedMapOf("power" to power, "causes_fire" to explosion.bool("causes_fire"), "fuse" to fuse)
                }
                val contact = map["contact_damage"]?.compound()?.let { damage ->
                    val type = identifier(damage["damage_type"] ?: throw IllegalArgumentException("Missing damage type"), "damage_type")
                    references.element(DAMAGE_TYPE, type)
                    val rawAmount = damage["amount"] ?: throw IllegalArgumentException("Missing amount")
                    val bounds = floatProviderBounds(rawAmount)
                    require(bounds.first >= 0.0f && bounds.second.isFinite()) { "Contact damage out of range" }
                    linkedMapOf("damage_type" to type, "amount" to canonicalFloatProvider(rawAmount), "attribute_to_source" to damage.bool("attribute_to_source"))
                }
                val knockback = map["knockback_modifiers"].compound().let { k -> linkedMapOf("horizontal_power" to k.float("horizontal_power"), "vertical_power" to k.float("vertical_power")) }
                val soundSettings = map["sound_settings"].compound().let { s ->
                    val out = linkedMapOf<String, Any?>()
                    out += sounds(s, listOf("hit_sound", "push_sound"), references)
                    out["push_sound_impulse_threshold"] = s.float("push_sound_impulse_threshold")
                    out["push_sound_cooldown"] = s.float("push_sound_cooldown")
                    out
                }
                val effects = locationEffects(map["location_based_effects"], references)
                linkedMapOf(
                    "items" to itemSet, "attribute_modifiers" to modifiers, "buoyant" to buoyant,
                    "explosion" to explosion, "contact_damage" to contact, "knockback_modifiers" to knockback,
                    "sound_settings" to soundSettings, "location_based_effects" to effects,
                ).also { out -> if (explosion == null) out.remove("explosion"); if (contact == null) out.remove("contact_damage") }
            }

            "test_environment" -> testEnvironment(data.compound(), references)
            "test_instance" -> testInstance(data, references)
            "block_sound_set" -> data.compound().let {
                val volume = it.float("volume", 1.0f)
                val pitch = it.float("pitch", 1.0f)
                require(volume.compareTo(1.0E-5f) >= 0 && volume.compareTo(10.0f) <= 0) { "Volume out of range" }
                require(pitch.compareTo(1.0E-5f) >= 0 && pitch.compareTo(2.0f) <= 0) { "Pitch out of range" }
                linkedMapOf<String, Any?>("volume" to volume, "pitch" to pitch) + sounds(it, listOf("break_sound", "step_sound", "place_sound", "hit_sound", "fall_sound"), references)
            }

            "chat_type" -> chatType(data.compound(), references)
            "worldgen/block_state_provider" -> provider(data ?: throw IllegalArgumentException("Missing block state provider"), references, root = true)
            "dispense_behavior" -> dispenseBehaviors(data, references)
            "dialog" -> dialog(data.compound(), references, registries)
            "block_transformer" -> blockTransformer(data, references)
            else -> data
        }
    }

    private fun chatType(data: Map<*, *>, references: SyncedReferences): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        for (key in arrayOf("chat", "narration")) {
            val decoration = data[key].compound()
            val translation = decoration["translation_key"] as? String ?: throw IllegalArgumentException("Missing translation key in $key")
            val parameters = decoration["parameters"] as? List<*> ?: throw IllegalArgumentException("Missing parameters in $key")
            val params = parameters.map { require(it is String && it in CHAT_PARAMETERS) { "Unknown chat parameter $it" }; it }
            val style = decoration["style"]?.let { style ->
                val map = style as? Map<*, *> ?: throw IllegalArgumentException("Invalid style in $key")
                NbtComponents.requireStyle(map, referenceCallback(references))
                map
            } ?: emptyMap<String, Any>()
            out[key] = linkedMapOf<String, Any?>("translation_key" to translation, "parameters" to params, "style" to style)
        }
        return out
    }

    private fun enchantment(data: Map<*, *>, references: SyncedReferences): Map<String, Any?> {
        val description = text(data["description"] ?: throw IllegalArgumentException("Missing description"), references)
        val supported = data["supported_items"] ?: throw IllegalArgumentException("Missing supported_items")
        references.holderSet(ITEM, supported)
        val primary = data["primary_items"]?.also { references.holderSet(ITEM, it) }
        val weight = data.int("weight")
        require(weight in 1..1024) { "Enchantment weight out of range" }
        val maxLevel = data.int("max_level")
        require(maxLevel in 1..255) { "Enchantment max level out of range" }
        val costs = arrayOf("min_cost", "max_cost").associateWith { name ->
            val c = data[name].compound()
            linkedMapOf("base" to c.int("base"), "per_level_above_first" to c.int("per_level_above_first"))
        }
        val anvil = data.int("anvil_cost")
        require(anvil >= 0) { "Negative anvil cost" }
        val slots = (data["slots"] as? List<*> ?: throw IllegalArgumentException("Missing slots")).map { require(it is String && it in SLOTS) { "Unknown slot group $it" }; it }
        val exclusive = data["exclusive_set"]?.also { references.holderSet(ENCHANTMENT, it) } ?: emptyList<String>()
        val effects = data["effects"]?.also { enchantmentEffects(it.compound(), references) }?.let { it as Map<*, *> } ?: emptyMap<String, Any>()
        return linkedMapOf(
            "description" to description, "supported_items" to supported, "primary_items" to primary, "weight" to weight, "max_level" to maxLevel,
            "min_cost" to costs["min_cost"], "max_cost" to costs["max_cost"], "anvil_cost" to anvil, "slots" to slots,
            "exclusive_set" to exclusive, "effects" to effects,
        ).also { if (primary == null) it.remove("primary_items") }
    }

    private fun text(value: Any?, references: SyncedReferences): Any = TextComponentDecoder.decodeChecked(value, true, null, DialogCodec.ANY, referenceCallback(references))

    private fun referenceCallback(references: SyncedReferences): (String, String) -> Unit = ref@{ registry, value ->
        val target = when (registry) {
            "item" -> ITEM
            "block" -> BLOCK
            "entity_type" -> ENTITY_TYPE
            "enchantment" -> ENCHANTMENT
            "dialog" -> DIALOG
            "sound_event" -> SOUND_EVENT
            "attribute" -> ATTRIBUTE
            "mob_effect" -> MOB_EFFECT
            "particle_type" -> PARTICLE
            "game_event" -> GAME_EVENT
            "fluid" -> FLUID
            "damage_type" -> DAMAGE_TYPE
            "world_clock" -> WORLD_CLOCK
            "timeline" -> TIMELINE
            // Item component references into other registries: only those the client can resolve are checked, the others are kept as names.
            else -> ResourceLocation.of(registry).takeIf { it in SyncedRegistries || it.namespace == Namespaces.MINECRAFT && BuiltinRegistries.find(it.path)?.registry != null } ?: return@ref
        }
        if (value.startsWith("#")) references.tag(target, value.substring(1)) else references.element(target, value)
    }

    /** All 34 syncable environment attributes are registered and parsed; non-syncable entries are validated and dropped. */
    private fun attributes(value: Any?): Map<String, Any?> {
        val map = value.compound()
        AttributeModifier.parseMap(map)
        val out = LinkedHashMap<String, Any?>()
        for ((key, child) in map) {
            val id = ResourceLocationUtil.identifier(key.toString())
            val attribute = EnvironmentAttributes[id] ?: throw IllegalArgumentException("Unknown environment attribute $id")
            if (attribute.syncable) out[id.toString()] = child
        }
        return out
    }

    fun biome(data: Any?, references: SyncedReferences = SyncedReferences()): Map<String, Any?> {
        val map = data.compound()
        val precipitation = map.bool("has_precipitation")
        val temperature = map.float("temperature")
        val downfall = map.float("downfall")
        val temperatureModifier = map.stringOr("temperature_modifier", "none")
        require(temperatureModifier in setOf("none", "frozen")) { "Unknown temperature modifier $temperatureModifier" }
        val effects = map["effects"].compound()
        requireNotNull(effects["water_color"]) { "Missing water color" }
        val effectOut = linkedMapOf<String, Any?>("water_color" to color(effects["water_color"]))
        for (key in arrayOf("foliage_color", "dry_foliage_color", "grass_color")) effects[key]?.let { effectOut[key] = color(it) }
        val modifier = effects.stringOr("grass_color_modifier", "none")
        require(modifier in setOf("none", "dark_forest", "swamp")) { "Unknown grass color modifier $modifier" }
        effectOut["grass_color_modifier"] = modifier
        val attrs = if ("attributes" in map) attributes(map["attributes"]) else emptyMap()
        return linkedMapOf(
            "has_precipitation" to precipitation, "temperature" to temperature, "temperature_modifier" to temperatureModifier,
            "downfall" to downfall, "attributes" to attrs, "effects" to effectOut,
        )
    }

    private fun color(value: Any?): Any {
        return Biome.parseColor(value ?: throw IllegalArgumentException("Missing color")).rgb
    }

    fun dimensionType(data: Map<*, *>, references: SyncedReferences = SyncedReferences(), registries: Registries? = null): Map<String, Any?> {
        val fixed = data.bool("has_fixed_time", false)
        val hasSkylight = data.bool("has_skylight")
        val hasCeiling = data.bool("has_ceiling")
        val dragonFight = data.bool("has_ender_dragon_fight")
        val ambient = data.float("ambient_light")
        val scale = data.double("coordinate_scale")
        require(scale in MIN_SCALE.toDouble()..3.0E7) { "Coordinate scale out of range" }
        val minY = data.int("min_y")
        val height = data.int("height")
        require(minY in -2032..2031 && minY % 16 == 0) { "Invalid min_y $minY" }
        require(height in 16..4064 && height % 16 == 0) { "Invalid height $height" }
        require(minY + height <= 2032) { "min_y + height exceeds 2032" }
        val logical = data.int("logical_height")
        require(logical in 0..height) { "Logical height out of range" }
        val infiniburn = data["infiniburn"] ?: throw IllegalArgumentException("Missing infiniburn")
        references.holderSet(BLOCK, infiniburn)
        val spawnLight = data["monster_spawn_light_level"] ?: throw IllegalArgumentException("Missing monster_spawn_light_level")
        intProviderRange(spawnLight, 0, 15)
        val spawnBlockLight = data.int("monster_spawn_block_light_limit")
        require(spawnBlockLight in 0..15) { "Monster spawn block light limit out of range" }
        val skybox = data.stringOr("skybox", "overworld")
        require(skybox in setOf("none", "overworld", "end")) { "Unknown skybox $skybox" }
        val cardinal = data.stringOr("cardinal_light", "default")
        require(cardinal in setOf("default", "nether")) { "Unknown cardinal light $cardinal" }
        val attrs = if ("attributes" in data) attributes(data["attributes"]) else emptyMap()
        val timelines = data["timelines"]?.also { references.holderSet(TIMELINE, it) } ?: emptyList<String>()
        val clock = data["default_clock"]?.let { identifier(it, "default_clock").also { id -> references.element(WORLD_CLOCK, id) } }
        val out = linkedMapOf<String, Any?>(
            "has_fixed_time" to fixed, "has_skylight" to hasSkylight, "has_ceiling" to hasCeiling,
            "has_ender_dragon_fight" to dragonFight, "coordinate_scale" to scale, "min_y" to minY, "height" to height,
            "logical_height" to logical, "infiniburn" to infiniburn, "ambient_light" to ambient,
            "monster_spawn_light_level" to spawnLight, "monster_spawn_block_light_limit" to spawnBlockLight,
            "skybox" to skybox, "cardinal_light" to cardinal, "attributes" to attrs, "timelines" to timelines,
        )
        if (clock != null) out["default_clock"] = clock
        return out
    }

    fun timeline(data: Map<*, *>, references: SyncedReferences = SyncedReferences()): Map<String, Any?> {
        val clock = identifier(data["clock"] ?: throw IllegalArgumentException("Missing clock"), "clock")
        references.element(WORLD_CLOCK, clock)
        val period = data.intOrNull("period_ticks")
        if (period != null) require(period >= 1) { "Period must be positive" }
        val tracksOut = LinkedHashMap<String, Any?>()
        val rawTracks = if ("tracks" in data) data["tracks"] as? Map<*, *> ?: throw IllegalArgumentException("Invalid timeline tracks") else emptyMap<Any, Any>()
        rawTracks.forEach { (key, value) ->
            val attributeId = identifier(key, "track attribute")
            val attribute = EnvironmentAttributes[ResourceLocationUtil.identifier(attributeId)] ?: throw IllegalArgumentException("Unknown environment attribute $attributeId")
            val track = value.compound()
            val rawKeyframes = track["keyframes"] as? List<*> ?: throw IllegalArgumentException("Missing keyframes")
            val keyframes = rawKeyframes.map { entry ->
                val map = entry.compound()
                val ticks = map.int("ticks")
                require(ticks >= 0) { "Negative keyframe tick" }
                linkedMapOf("ticks" to ticks, "value" to map["value"])
            }
            keyframes(keyframes.map { it["ticks"] as Int }, period)
            val modifier = track.stringOr("modifier", "override").removePrefix("minecraft:")
            Easings.parse(track["ease"])
            Timelines.decode(minecraft("validate"), mapOf(
                "clock" to clock, "period_ticks" to period,
                "tracks" to mapOf(attributeId to mapOf("modifier" to modifier, "ease" to track["ease"], "keyframes" to keyframes)),
            ))
            if (!attribute.syncable) return@forEach
            val ease = when (val raw = track["ease"]) {
                null -> "linear"
                is String -> raw.removePrefix("minecraft:")
                else -> raw
            }
            tracksOut[attributeId] = linkedMapOf("modifier" to modifier, "ease" to ease, "keyframes" to keyframes)
        }
        val markers = LinkedHashMap<String, Any?>()
        val rawMarkers = if ("time_markers" in data) data["time_markers"] as? Map<*, *> ?: throw IllegalArgumentException("Invalid timeline markers") else emptyMap<Any, Any>()
        rawMarkers.forEach { (key, value) ->
            val id = identifier(key, "time marker")
            val ticks: Int
            val show: Boolean
            if (value is Map<*, *>) {
                ticks = value.int("ticks")
                show = value.bool("show_in_commands", false)
            } else {
                ticks = (value as? Number)?.toInt() ?: throw IllegalArgumentException("Invalid time marker $value")
                show = false
            }
            require(ticks >= 0) { "Negative time marker" }
            if (period != null) require(ticks < period) { "Time marker $ticks outside period $period" }
            markers[id] = linkedMapOf("ticks" to ticks, "show_in_commands" to show)
        }
        val out = linkedMapOf<String, Any?>("clock" to clock, "tracks" to tracksOut, "time_markers" to markers)
        if (period != null) out["period_ticks"] = period
        return out
    }

    private fun testEnvironment(data: Any?, references: SyncedReferences): Any {
        if (data is String) {
            val id = identifier(data, "test_environment")
            references.element(TEST_ENVIRONMENT, id)
            return id
        }
        val environment = data.compound()
        val type = environment.string("type").removePrefix("minecraft:")
        return when (type) {
            "all_of" -> {
                val definitions = environment["definitions"] as? List<*> ?: throw IllegalArgumentException("Missing definitions")
                linkedMapOf("type" to "minecraft:all_of", "definitions" to definitions.map { testEnvironment(it, references) })
            }

            "clock_time" -> {
                val clock = identifier(environment["clock"] ?: throw IllegalArgumentException("Missing clock"), "clock")
                references.element(WORLD_CLOCK, clock)
                val time = environment.int("time")
                require(time >= 0) { "Negative time" }
                linkedMapOf("type" to "minecraft:clock_time", "clock" to clock, "time" to time)
            }

            "difficulty" -> {
                val difficulty = environment.string("difficulty")
                require(difficulty in setOf("peaceful", "easy", "normal", "hard")) { "Unknown difficulty" }
                linkedMapOf("type" to "minecraft:difficulty", "difficulty" to difficulty)
            }

            "function" -> {
                val out = linkedMapOf<String, Any?>("type" to "minecraft:function")
                environment["setup"]?.let { out["setup"] = identifier(it, "setup") }
                environment["teardown"]?.let { out["teardown"] = identifier(it, "teardown") }
                out
            }

            "game_rules" -> {
                val rules = environment["rules"].compound()
                val out = LinkedHashMap<String, Any?>()
                for ((key, value) in rules) {
                    val id = identifier(key, "game rule")
                    val rule = GameRules[ResourceLocationUtil.identifier(id)] ?: throw IllegalArgumentException("Unknown game rule $id")
                    out[id] = if (rule.default is Boolean) boolValue(value) else {
                        val number = (value as? Number)?.toInt() ?: throw IllegalArgumentException("Invalid game rule value $value")
                        require(number in rule.min..rule.max) { "Game rule $id out of range" }
                        number
                    }
                }
                linkedMapOf("type" to "minecraft:game_rules", "rules" to out)
            }

            "timeline_attributes" -> {
                val timelines = environment["timelines"] as? List<*> ?: throw IllegalArgumentException("Missing timelines")
                val ids = timelines.map { value ->
                    val id = identifier(value, "timeline")
                    references.element(TIMELINE, id)
                    id
                }
                linkedMapOf("type" to "minecraft:timeline_attributes", "timelines" to ids)
            }

            "weather" -> {
                val weather = environment.string("weather")
                require(weather in setOf("clear", "rain", "thunder")) { "Unknown weather" }
                linkedMapOf("type" to "minecraft:weather", "weather" to weather)
            }

            else -> environment.also { keep("test environment", environment) }
        }
    }

    private fun testInstance(data: Any?, references: SyncedReferences): Map<String, Any?> {
        val map = data.compound()
        val type = map.string("type").removePrefix("minecraft:")
        require(type == "block_based" || type == "function") { "Unknown test instance type ${map["type"]}" }
        val out = linkedMapOf<String, Any?>("type" to "minecraft:$type")
        if (type == "function") out["function"] = identifier(map["function"] ?: throw IllegalArgumentException("Missing function"), "function")
        out["environment"] = testEnvironment(map["environment"] ?: throw IllegalArgumentException("Missing environment"), references)
        out["dimension"] = map["dimension"]?.let { identifier(it, "dimension") } ?: "minecraft:overworld"
        out["structure"] = identifier(map["structure"] ?: throw IllegalArgumentException("Missing structure"), "structure")
        val maxTicks = map.int("max_ticks")
        require(maxTicks >= 1) { "max_ticks must be positive" }
        out["max_ticks"] = maxTicks
        val setupTicks = map.int("setup_ticks", 0)
        require(setupTicks >= 0) { "Negative setup_ticks" }
        out["setup_ticks"] = setupTicks
        out["required"] = map.bool("required", true)
        val rotation = map.stringOr("rotation", "none")
        require(rotation in setOf("none", "clockwise_90", "180", "counterclockwise_90")) { "Unknown rotation $rotation" }
        out["rotation"] = rotation
        out["manual_only"] = map.bool("manual_only", false)
        val maxAttempts = map.int("max_attempts", 1)
        val requiredSuccesses = map.int("required_successes", 1)
        require(maxAttempts >= 1 && requiredSuccesses >= 1) { "Attempts must be positive" }
        out["max_attempts"] = maxAttempts
        out["required_successes"] = requiredSuccesses
        out["sky_access"] = map.bool("sky_access", false)
        val padding = map.int("padding", 0)
        require(padding in 0..128) { "Padding out of range" }
        out["padding"] = padding
        return out
    }

    /** A provider the client can not read stays in its place as an unknown one: evaluating it stops there. */
    private fun provider(provider: Any, references: SyncedReferences, root: Boolean = false): Any = try {
        val own = SyncedReferences()
        readProvider(provider, own, root).also { references += own }
    } catch (error: IllegalArgumentException) {
        UNKNOWN.also { warn("Unreadable block state provider (${error.message})") }
    }

    private fun readProvider(provider: Any, references: SyncedReferences, root: Boolean): Any {
        if (provider is String) {
            require(!root) { "A block state provider entry can not be a reference" }
            val id = identifier(provider, "block state provider")
            references.element(BLOCK_STATE_PROVIDER, id)
            return id
        }
        val map = provider.compound()
        val type = map.stringOrNull("type")?.removePrefix("minecraft:")
        require((type == null) != ("id" !in map)) { "Expected a block state or a typed block state provider: $map" }
        if (type == null) return blockState(map, references, compact = false)
        if (type !in PROVIDER_TYPES) return map.also { if (type != UNREADABLE || wire.get()) keep("block state provider", map) }
        fun nested(key: String) = provider(map[key] ?: throw IllegalArgumentException("Missing $key"), references)
        fun states(key: String) = (map[key] as? List<*>)?.takeIf { it.isNotEmpty() }?.map { blockState(it, references) } ?: throw IllegalArgumentException("Missing $key")
        return when (type) {
            "simple" -> linkedMapOf("type" to "minecraft:$type", "state" to blockState(map["state"] ?: throw IllegalArgumentException("Missing state"), references))
            "copy_properties" -> linkedMapOf("type" to "minecraft:$type", "source" to nested("source"))
            "rotated" -> linkedMapOf("type" to "minecraft:$type", "state" to nested("state")).also { out ->
                map["direction"]?.let { direction -> out["direction"] = directionName(direction) }
            }

            "random_block" -> linkedMapOf("type" to "minecraft:$type", "blocks" to holderSet(BLOCK, map["blocks"] ?: throw IllegalArgumentException("Missing blocks"), references))
            "randomized_int" -> linkedMapOf(
                "type" to "minecraft:$type", "source" to nested("source"), "property" to map.string("property").also { require(it.isNotEmpty()) { "Empty property" } },
                "values" to intProvider(map["values"] ?: throw IllegalArgumentException("Missing values")),
            )

            "weighted" -> linkedMapOf("type" to "minecraft:$type", "entries" to ((map["entries"] as? List<*>)?.takeIf { it.isNotEmpty() }?.map { entry ->
                entry.compound().let { e ->
                    linkedMapOf("data" to blockState(e["data"] ?: throw IllegalArgumentException("Missing data"), references), "weight" to e.int("weight").also { w -> require(w >= 0) { "Negative weight" } })
                }
            } ?: throw IllegalArgumentException("Missing entries")))

            "rule_based" -> {
                val rules = (map["rules"] as? List<*> ?: throw IllegalArgumentException("Missing rules")).map { rule ->
                    val compound = rule.compound()
                    blockPredicate(compound["if_true"], references)
                    linkedMapOf("if_true" to compound["if_true"], "then" to provider(compound["then"] ?: throw IllegalArgumentException("Missing then"), references))
                }
                linkedMapOf("type" to "minecraft:$type", "rules" to rules).also { out -> map["fallback"]?.let { out["fallback"] = provider(it, references) } }
            }

            else -> {
                val out = linkedMapOf<String, Any?>("type" to "minecraft:$type")
                val seed = map["seed"] ?: throw IllegalArgumentException("Missing seed")
                require(seed is Number) { "Invalid seed $seed" }
                out["seed"] = seed
                out["noise"] = noise(map["noise"] ?: throw IllegalArgumentException("Missing noise"))
                val scale = map.float("scale")
                require(scale > 0.0f && scale.isFinite()) { "Non-positive noise scale" }
                out["scale"] = scale
                if (type == "noise_threshold") {
                    val threshold = map.float("threshold")
                    val highChance = map.float("high_chance")
                    require(threshold in -1.0f..1.0f && highChance in 0.0f..1.0f) { "Noise threshold out of range" }
                    out["threshold"] = threshold
                    out["high_chance"] = highChance
                    out["default_state"] = blockState(map["default_state"] ?: throw IllegalArgumentException("Missing default_state"), references)
                    out["low_states"] = states("low_states")
                    out["high_states"] = states("high_states")
                    return out
                }
                out["states"] = states("states")
                if (type != "dual_noise") return out
                out["slow_noise"] = noise(map["slow_noise"] ?: throw IllegalArgumentException("Missing slow_noise"))
                val slowScale = map.float("slow_scale")
                require(slowScale > 0.0f && slowScale.isFinite()) { "Non-positive slow noise scale" }
                out["slow_scale"] = slowScale
                variety(map["variety"])
                out["variety"] = map["variety"]
                out
            }
        }
    }

    internal fun variety(value: Any?) {
        val variety = when (value) {
            is Number -> listOf(value.toInt(), value.toInt())
            is List<*> -> value.also { require(it.size == 2) { "Variety needs two bounds" } }.map { (it as? Number)?.toInt() ?: throw IllegalArgumentException("Invalid variety $it") }
            is Map<*, *> -> listOf((value["min_inclusive"] as? Number)?.toInt() ?: throw IllegalArgumentException("Invalid variety"), (value["max_inclusive"] as? Number)?.toInt() ?: throw IllegalArgumentException("Invalid variety"))
            else -> throw IllegalArgumentException("Missing variety")
        }
        require(variety[0] in 1..64 && variety[1] in variety[0]..64) { "Variety out of range" }
    }

    private fun blockState(state: Any?, references: SyncedReferences, compact: Boolean = true): Any {
        val map = state as? Map<*, *>
        val id = identifier(if (map != null) map["id"] ?: throw IllegalArgumentException("Missing block id: $map") else state, "block state id")
        references.element(BLOCK, id)
        val schema = BlockStateTable[ResourceLocation.of(id)]?.schema?.takeIf { it.properties.isNotEmpty() }
            ?: return if (compact) id else linkedMapOf("id" to id)
        val defaults = schema.values(schema.default)
        val given = map?.get("properties") as? Map<*, *>
        val properties = linkedMapOf<String, String>()
        for (property in schema.properties) {
            val value = given?.get(property.name) as? String
            properties[property.name] = if (value != null && property.index(value) >= 0) value else defaults[property.name]!!
        }
        if (compact && schema.offset(properties) == schema.default) return id
        return linkedMapOf("id" to id, "properties" to properties)
    }

    private fun holderSet(registry: ResourceLocation, value: Any?, references: SyncedReferences): Any = when (value) {
        is String -> {
            if (value.startsWith("#")) references.tag(registry, value.substring(1).also { requireIdentifier(it) })
            else references.element(registry, identifier(value, "holder set"))
            value
        }

        is List<*> -> value.map { element -> identifier(element, "holder set").also { references.element(registry, it) } }
        else -> throw IllegalArgumentException("Invalid holder set $value")
    }

    internal fun noise(noise: Any?): Map<String, Any?> {
        val map = noise.compound()
        val baseAmplitude = map.double("base_amplitude", 1.0)
        require(baseAmplitude in MIN_SCALE.toDouble()..1000000.0) { "Base amplitude out of range" }
        val baseOctave = map.int("base_octave")
        require(baseOctave in -32..32) { "Base octave out of range" }
        val octaves = map.int("octave_count", 1)
        require(octaves in 1..32) { "Octave count out of range" }
        val normalize = map["normalize"]?.let {
            when (it) {
                is Boolean -> it
                is Number -> it.toInt() != 0
                is String -> { require(it == "legacy") { "Invalid normalize $it" }; it }
                else -> throw IllegalArgumentException("Invalid normalize $it")
            }
        } ?: true
        val modifiers = map["amplitude_modifiers"]?.let { list ->
            val values = list as? List<*> ?: throw IllegalArgumentException("Invalid amplitude modifiers")
            require(values.size <= 32 && values.all { it is Number && it.toDouble() in 0.0..1000000.0 }) { "Amplitude modifiers out of range" }
            values.map { (it as Number).toDouble() }
        } ?: emptyList()
        require(modifiers.isEmpty() || modifiers.size == octaves) { "Amplitude modifiers do not match the octave count" }
        return linkedMapOf("base_amplitude" to baseAmplitude, "base_octave" to baseOctave, "octave_count" to octaves, "normalize" to normalize, "amplitude_modifiers" to modifiers)
    }

    /** Checks a plain int provider and returns its smallest and largest value, null when they are not known. */
    private fun intProviderBounds(value: Any?): IntRange? {
        if (value is Number) return value.toInt()..value.toInt()
        val map = value.compound()
        fun bounds(min: String, max: String): IntRange {
            require(map.int(min) <= map.int(max)) { "Int provider minimum exceeds maximum" }
            return map.int(min)..map.int(max)
        }
        return when (identifier(map["type"], "int provider type").removePrefix("minecraft:")) {
            "constant" -> map.int("value").let { it..it }
            "uniform", "biased_to_bottom" -> bounds("min_inclusive", "max_inclusive")
            "clamped" -> bounds("min_inclusive", "max_inclusive").let {
                val source = intProviderBounds(map["source"]) ?: return it
                source.first.coerceIn(it)..source.last.coerceIn(it)
            }

            "very_biased_to_bottom", "clamped_normal", "trapezoid" -> null
            "weighted_list" -> {
                val entries = (map["distribution"] ?: map["entries"]) as? List<*> ?: throw IllegalArgumentException("Missing distribution")
                val weights = entries.map { it.compound().int("weight") }
                require(weights.all { it >= 0 } && weights.any { it > 0 }) { "Invalid weights" }
                val values = entries.mapNotNull { intProviderBounds(it.compound()["data"]) }
                if (values.isEmpty()) null else values.minOf { it.first }..values.maxOf { it.last }
            }

            else -> null.also { keep("int provider", map) }
        }
    }

    private fun intProvider(value: Any?): Any = value!!.also { intProviderBounds(it) }

    private fun intProviderRange(value: Any, min: Int, max: Int) {
        val bounds = intProviderBounds(value) ?: return
        require(bounds.first >= min && bounds.last <= max) { "Int provider out of range" }
    }

    /** Local data can keep values that this client cannot interpret. */
    private fun keep(kind: String, value: Map<*, *>) = warn("Unknown $kind type ${value["type"]}")

    internal fun warn(message: String) {
        require(!wire.get()) { message }
        if (!probing) Log.log(LogMessageType.LOADING, LogLevels.WARN) { "$message in a synchronized registry" }
    }

    private fun attribute(record: Map<*, *>, references: SyncedReferences, amount: (Any?) -> Unit) {
        record.required("id")
        references.element(ATTRIBUTE, identifier(record["attribute"] ?: throw IllegalArgumentException("Missing attribute"), "attribute"))
        amount(record["amount"])
        require(record.string("operation") in OPERATIONS) { "Unknown attribute operation ${record["operation"]}" }
    }

    private fun enchantmentEffects(effects: Map<*, *>, references: SyncedReferences) {
        for ((rawKey, value) in effects) {
            val key = rawKey.toString().removePrefix("minecraft:")
            if (key !in ENCHANTMENT_EFFECTS) warn("Unknown enchantment effect component $rawKey")
            when (key) {
                "attributes" -> for (record in value as? List<*> ?: throw IllegalArgumentException("Expected a list of attributes")) attribute(record.compound(), references, ::levelBased)
                "crossbow_charge_time", "trident_spin_attack_strength" -> valueEffect(value)
                "mob_experience" -> if (value is List<*>) value.forEach { conditional(it, references, ::valueEffect) } else valueEffect(value)
                "crossbow_charging_sounds" -> for (record in value as? List<*> ?: throw IllegalArgumentException("Expected charging sounds")) {
                    val sounds = record.compound()
                    for (name in arrayOf("start", "end")) sounds[name]?.let { soundHolder(it, references) }
                    sounds["mid"]?.let { levelSound("crossbow mid", it, references) }
                }

                "trident_sound" -> for (sound in value as? List<*> ?: throw IllegalArgumentException("Expected trident sounds")) levelSound("trident", sound, references)
                "prevent_armor_change", "prevent_equipment_drop" -> require(value is Map<*, *>) { "Expected unit compound for $key" }
                "damage_immunity" -> for (record in value as? List<*> ?: throw IllegalArgumentException("Expected conditional effects")) conditional(record, references) { effect ->
                    if (effect is Map<*, *> && effect["type"] != null) entityEffect(effect, references) else require(effect is Map<*, *> && effect.isEmpty()) { "Invalid damage immunity effect $effect" }
                }

                in ENCHANTMENT_VALUE_COMPONENTS -> for (record in value as? List<*> ?: throw IllegalArgumentException("Expected conditional effects")) conditional(record, references) { effect -> valueEffect(effect) }
                in ENCHANTMENT_ENTITY_COMPONENTS -> for (record in value as? List<*> ?: throw IllegalArgumentException("Expected conditional effects")) conditional(record, references) { effect -> entityEffect(effect.compound(), references) }
            }
        }
    }

    /** A sound of one enchantment level. What is not a sound stays as it is, so that the sounds of the other levels keep their places. */
    private fun levelSound(kind: String, sound: Any?, references: SyncedReferences) {
        try {
            soundHolder(sound, references)
        } catch (error: IllegalArgumentException) {
            warn("Unreadable $kind sound (${error.message})")
        }
    }

    private fun conditional(value: Any?, references: SyncedReferences, effect: (Any?) -> Unit) {
        val map = value.compound()
        effect(map["effect"] ?: throw IllegalArgumentException("Missing effect"))
        map["requirements"]?.let { lootCondition(it, references) }
    }

    private fun entityEffect(effect: Map<*, *>, references: SyncedReferences) {
        when (effect.string("type").removePrefix("minecraft:")) {
            "all_of" -> for (child in effect["effects"] as? List<*> ?: throw IllegalArgumentException("Missing effects")) entityEffect(child.compound(), references)
            "ignite" -> levelBased(effect["duration"] ?: throw IllegalArgumentException("Missing duration"))
            "apply_mob_effect" -> {
                holderSet(MOB_EFFECT, effect["to_apply"], references)
                levelBased(effect["min_duration"] ?: throw IllegalArgumentException("Missing min_duration"))
                levelBased(effect["max_duration"] ?: throw IllegalArgumentException("Missing max_duration"))
                levelBased(effect["min_amplifier"] ?: throw IllegalArgumentException("Missing min_amplifier"))
                levelBased(effect["max_amplifier"] ?: throw IllegalArgumentException("Missing max_amplifier"))
            }

            "summon_entity" -> holderSet(ENTITY_TYPE, effect["entity"], references)
            "play_sound" -> {
                val sound = effect["sound"] ?: throw IllegalArgumentException("Missing sound")
                if (sound is List<*>) sound.forEach { soundHolder(it, references) } else soundHolder(sound, references)
                floatProviderBounds(effect["volume"] ?: throw IllegalArgumentException("Missing volume"))
                floatProviderBounds(effect["pitch"] ?: throw IllegalArgumentException("Missing pitch"))
            }

            "attribute" -> {
                identifier(effect["id"] ?: throw IllegalArgumentException("Missing id"), "id")
                references.element(ATTRIBUTE, identifier(effect["attribute"] ?: throw IllegalArgumentException("Missing attribute"), "attribute"))
                levelBased(effect["amount"] ?: throw IllegalArgumentException("Missing amount"))
                require(effect.string("operation") in OPERATIONS) { "Unknown attribute operation ${effect["operation"]}" }
            }

            "change_item_damage", "apply_exhaustion" -> levelBased(effect["amount"] ?: throw IllegalArgumentException("Missing amount"))
            "damage_entity" -> {
                references.element(DAMAGE_TYPE, identifier(effect["damage_type"] ?: throw IllegalArgumentException("Missing damage type"), "damage_type"))
                levelBased(effect["min_damage"] ?: throw IllegalArgumentException("Missing min_damage"))
                levelBased(effect["max_damage"] ?: throw IllegalArgumentException("Missing max_damage"))
            }

            "apply_impulse" -> {
                vector3(effect["direction"] ?: throw IllegalArgumentException("Missing direction"), "direction")
                vector3(effect["coordinate_scale"] ?: throw IllegalArgumentException("Missing coordinate_scale"), "coordinate_scale")
                levelBased(effect["magnitude"] ?: throw IllegalArgumentException("Missing magnitude"))
            }

            "spawn_particles" -> {
                particle(effect["particle"], references)
                for (key in arrayOf("horizontal_position", "vertical_position")) require(effect[key].compound().isNotEmpty()) { "Empty $key" }
                for (key in arrayOf("horizontal_velocity", "vertical_velocity")) effect[key].compound()
                effect["speed"]?.let(::floatProviderBounds)
            }

            "explode" -> {
                effect.string("block_interaction")
                effect["immune_blocks"]?.let { holderSet(BLOCK, it, references) }
                effect["knockback_multiplier"]?.let(::levelBased)
                levelBased(effect["radius"] ?: throw IllegalArgumentException("Missing radius"))
                for (key in arrayOf("small_particle", "large_particle")) effect[key]?.let { particle(it, references) }
                holders(effect["block_particles"] ?: emptyList<Any>()) { particle(it.compound()["particle"], references) }
                effect["sound"]?.let { soundHolder(it, references) }
            }

            "replace_disk" -> {
                provider(effect["block_state"] ?: throw IllegalArgumentException("Missing block_state"), references)
                levelBased(effect["radius"] ?: throw IllegalArgumentException("Missing radius"))
                levelBased(effect["height"] ?: throw IllegalArgumentException("Missing height"))
                effect["offset"]?.let { vector3(it, "offset") }
                effect["predicate"]?.let { blockPredicate(it, references) }
                effect["trigger_game_event"]?.let { event -> references.element(GAME_EVENT, identifier(event, "trigger_game_event")) }
            }

            "replace_block" -> {
                provider(effect["block_state"] ?: throw IllegalArgumentException("Missing block_state"), references)
                effect["predicate"]?.let { blockPredicate(it, references) }
            }

            "run_function", "set_block_properties" -> Unit
            else -> keep("entity effect", effect)
        }
    }

    private fun particle(value: Any?, references: SyncedReferences) {
        val map = value.compound()
        val type = identifier(map["type"] ?: throw IllegalArgumentException("Missing particle type"), "particle")
        references.element(PARTICLE, type)
        if (ResourceLocation.of(type) in ParticleDataFactories.BLOCK_TYPES) blockState(map["block_state"] ?: throw IllegalArgumentException("Missing block_state"), references)
    }

    private fun blockPredicate(value: Any?, references: SyncedReferences) =
        BlockPredicates.validate(value, { references.element(BLOCK, it) }, { references.element(FLUID, it) }, { references.holderSet(BIOME, it) }, { references.tag(BLOCK, it) }, { references.tag(FLUID, it) })

    private fun vector3(value: Any?, field: String) {
        val list = when (value) {
            is IntArray -> value.asList()
            is DoubleArray -> value.asList()
            else -> value as? List<*>
        }
        require(list != null && list.size == 3 && list.all { it is Number }) { "Invalid $field" }
    }

    /** An id, a tag, a list or one bare inline element; the client has none of the registries the ids name. */
    private fun holders(value: Any?, inline: (Any?) -> Unit) = when (value) {
        is String -> requireIdentifier(value.removePrefix("#"))
        is List<*> -> value.forEach(inline)
        else -> inline(value)
    }

    private fun lootCondition(value: Any?, references: SyncedReferences) {
        if (value is String) return requireIdentifier(value)
        val map = value.compound()
        when (map.string("type").removePrefix("minecraft:")) {
            "all_of", "any_of" -> holders(map["terms"]) { lootCondition(it, references) }
            "inverted" -> lootCondition(map["term"], references)
            "entity_properties" -> {
                map.string("entity")
                map["predicate"]?.let { entityPredicate(it, references) }
            }

            "entity_scores" -> {
                map.string("entity")
                map["scores"].compound().values.forEach { numberTest(it, false, references) }
            }

            "damage_source_properties" -> map["predicate"]?.let { damagePredicate(it, references) }
            "match_tool" -> map["predicate"]?.let { itemPredicate(it, references) }
            "match_block" -> map["blocks"]?.let { holderSet(BLOCK, it, references) }
            "weather_check" -> {
                map["thundering"]?.let { boolValue(it) }
                map["raining"]?.let { boolValue(it) }
            }

            "time_check" -> {
                references.element(WORLD_CLOCK, identifier(map["clock"], "clock"))
                numberTest(map["value"], false, references)
            }

            "location_check" -> map["predicate"]?.let { locationPredicate(it, references) }
            "random_chance" -> numberProvider(map["chance"], true, references)
            "random_chance_with_enchanted_bonus" -> {
                require(map.float("unenchanted_chance") in 0.0f..1.0f) { "Chance out of range" }
                levelBased(map["enchanted_chance"])
                references.element(ENCHANTMENT, identifier(map["enchantment"], "enchantment"))
            }

            "table_bonus" -> {
                references.element(ENCHANTMENT, identifier(map["enchantment"], "enchantment"))
                require((map["chances"] as? List<*>)?.let { it.isNotEmpty() && it.all { chance -> chance is Number } } == true) { "Invalid chances" }
            }

            "int_value_check", "float_value_check" -> {
                val float = map.string("type").endsWith("float_value_check")
                numberProvider(map["value"], float, references)
                numberTest(map["test"], float, references)
            }

            "environment_attribute_check" -> {
                identifier(map["attribute"], "attribute")
                map.required("value")
            }

            "enchantment_active_check" -> map.bool("active")
            "killed_by_player", "survives_explosion" -> Unit
            else -> {
                requireIdentifier(map.string("type"))
                keep("loot condition", map)
            }
        }
    }

    /** One number provider, or inclusive bounds of them. */
    private fun numberTest(value: Any?, float: Boolean, references: SyncedReferences) {
        if (value !is Map<*, *> || "type" in value) return numberProvider(value, float, references)
        for (key in arrayOf("min", "max")) value[key]?.let { numberProvider(it, float, references) }
    }

    private fun numberProvider(value: Any?, float: Boolean, references: SyncedReferences) {
        if (value is Number) return
        if (value is String) return requireIdentifier(value)
        val map = value.compound()
        val type = map.string("type").removePrefix("minecraft:")
        if (type !in FLOAT_PROVIDERS && type !in INT_PROVIDERS) {
            requireIdentifier(map.string("type"))
            return keep("number provider", map)
        }
        require(type in if (float) FLOAT_PROVIDERS else INT_PROVIDERS) { "Number provider type ${map["type"]} has the wrong number kind" }
        fun provider(value: Any?) = numberProvider(value, float, references)
        when (type) {
            "constant" -> map.number("value")
            "from_int", "from_float" -> numberProvider(map["input"], type == "from_float", references)
            "avg", "max", "min", "mul", "add", "length" -> holders(map["inputs"], ::provider)
            "sub", "div", "mod", "floor_div", "floor_mod" -> { provider(map["left"]); provider(map["right"]) }
            "pow" -> { provider(map["base"]); provider(map["exponent"]) }
            "binomial" -> { provider(map["n"]); numberProvider(map["p"], true, references) }
            "conditional" -> {
                lootCondition(map["condition"], references)
                provider(map["on_true"])
                map["on_false"]?.let(::provider)
            }

            "number_dispatcher" -> {
                for (case in map["cases"] as? List<*> ?: throw IllegalArgumentException("Missing cases")) {
                    lootCondition(case.compound()["condition"], references)
                    provider(case.compound()["value"])
                }
                map["default"]?.let(::provider)
            }

            "enchantment_level" -> levelBased(map["amount"])
            "environment_attribute" -> identifier(map["attribute"], "attribute")
            "score" -> { map.required("target"); map.string("score"); map["fallback"]?.let(::provider) }
            "storage" -> { identifier(map["storage"], "storage"); map.string("path"); map["fallback"]?.let(::provider) }
            "uniform" -> { provider(map["min"]); provider(map["max"]) }
            "weighted_list" -> {
                val entries = (map["distribution"] as? List<*> ?: throw IllegalArgumentException("Missing distribution")).map { it.compound() }
                entries.forEach { provider(it["data"]) }
                val weights = entries.map { it.int("weight") }
                require(weights.all { it >= 0 } && weights.any { it > 0 }) { "Invalid weights" }
            }

            else -> provider(map["input"])
        }
    }

    private fun entityPredicate(predicate: Any?, references: SyncedReferences) {
        val map = predicate.compound()
        for ((rawKey, value) in map) when (rawKey.toString().removePrefix("minecraft:")) {
            "entity_type" -> holderSet(ENTITY_TYPE, value, references)
            "location" -> locationPredicate(value, references)
            "flags" -> value.compound().forEach { (_, flag) -> boolValue(flag) }
            "movement" -> value.compound()
            "movement_affected_by" -> value.compound().let { source ->
                val predicate = source["block"] as? Map<*, *> ?: source
                if (predicate["blocks"] != null) holderSet(BLOCK, predicate["blocks"], references)
            }
            "vehicle" -> entityPredicate(value, references)
            "type_specific/player" -> value.compound().let { player ->
                player["food"]?.compound()?.let { food -> food["level"]?.let(::checkRangeBounds) }
            }

            "periodic_tick" -> require(value is Number) { "Invalid periodic tick" }
        }
    }

    private fun checkRangeBounds(bounds: Any) {
        if (bounds is Number) return
        val map = bounds.compound()
        map["min"]?.let { require(it is Number) { "Invalid bound" } }
        map["max"]?.let { require(it is Number) { "Invalid bound" } }
    }

    private fun damagePredicate(predicate: Any?, references: SyncedReferences) {
        val map = predicate.compound()
        for ((key, value) in map) when (key.toString()) {
            "tags" -> for (entry in value as? List<*> ?: throw IllegalArgumentException("Invalid tags")) {
                val record = entry.compound()
                holderSet(DAMAGE_TYPE, record["id"], references)
                record["expected"]?.let { boolValue(it) }
            }

            "is_direct", "is_explosion", "bypasses_armor", "bypasses_invulnerability", "bypasses_magic", "bypasses_cooldown", "bypasses_effects", "bypasses_resistance", "bypasses_enchantments", "is_fire", "is_projectile", "is_lightning", "is_freezing" -> boolValue(value)
            else -> Unit
        }
    }

    private fun itemPredicate(predicate: Any?, references: SyncedReferences) {
        val map = predicate.compound()
        map["items"]?.let { holderSet(ITEM, it, references) }
        map["count"]?.let(::checkRangeBounds)
        map["components"]?.let { require(it is Map<*, *>) { "Invalid item predicate components" } }
        map["predicates"]?.let { require(it is Map<*, *>) { "Invalid item predicate predicates" } }
    }

    private fun locationPredicate(predicate: Any?, references: SyncedReferences) {
        val map = predicate.compound()
        map["block"]?.let { block ->
            val blockMap = block as? Map<*, *> ?: throw IllegalArgumentException("Invalid block predicate")
            blockMap["blocks"]?.let { holderSet(BLOCK, it, references) }
        }
        map["biomes"]?.let { holderSet(BIOME, it, references) }
        map["can_see_sky"]?.let { boolValue(it) }
    }

    private fun valueEffect(effect: Any?) {
        val map = effect.compound()
        when (map.string("type")?.removePrefix("minecraft:")) {
            "add", "set" -> levelBased(map["value"])
            "multiply" -> levelBased(map["factor"])
            "exponential" -> { levelBased(map["base"]); levelBased(map["exponent"]) }
            "all_of" -> (map["effects"] as? List<*> ?: throw IllegalArgumentException("Missing effects")).forEach { valueEffect(it) }
            "remove_binomial" -> levelBased(map["chance"])
            else -> keep("value effect", map)
        }
    }

    internal fun levelBased(value: Any?) {
        if (value is Number) return
        val map = value.compound()
        when (map.string("type")?.removePrefix("minecraft:")) {
            "linear" -> { map.float("base"); map.float("per_level_above_first") }
            "clamped" -> { levelBased(map["value"]); require(map.float("max") > map.float("min")) { "Clamped maximum must exceed its minimum" } }
            "fraction" -> { levelBased(map["numerator"]); levelBased(map["denominator"]) }
            "levels_squared" -> map.float("added")
            "exponent" -> { levelBased(map["base"]); levelBased(map["power"]) }
            "lookup" -> {
                require((map["values"] as? List<*>)?.all { it is Number } == true) { "Invalid lookup values" }
                levelBased(map["fallback"])
            }

            else -> throw IllegalArgumentException("Unknown level-based value type ${map["type"]}")
        }
    }

    /** Validates a float provider and returns its canonical data form; [normalize] converts numbers to the data form's float type. */
    private fun canonicalFloatProvider(value: Any?, normalize: Boolean = false): Any {
        floatProviderBounds(value)
        if (value is Number) return if (normalize) value.toFloat() else value
        val map = value as? Map<*, *> ?: throw IllegalArgumentException("Missing float provider")
        val type = map.string("type").removePrefix("minecraft:")
        if (type == "constant") return if (normalize) map.float("value") else map["value"] ?: throw IllegalArgumentException("Missing constant value")
        fun field(key: String): Any = if (normalize) map.float(key) else map[key] ?: throw IllegalArgumentException("Missing $key")
        val out = linkedMapOf<String, Any?>("type" to "minecraft:$type")
        when (type) {
            "uniform" -> { out["min_inclusive"] = field("min_inclusive"); out["max_exclusive"] = field("max_exclusive") }
            "clamped_normal" -> { out["mean"] = field("mean"); out["deviation"] = field("deviation"); out["min"] = field("min"); out["max"] = field("max") }
            "trapezoid" -> { out["min"] = field("min"); out["max"] = field("max"); out["plateau"] = field("plateau") }
            else -> throw IllegalArgumentException("Unknown float provider type $type")
        }
        return out
    }

    private fun floatProviderBounds(value: Any?): Pair<Float, Float> {
        if (value is Number) return value.toFloat().let { it to it }
        val map = value.compound()
        return when (map.string("type")?.removePrefix("minecraft:")) {
            "constant" -> map.float("value").let { it to it }
            "uniform" -> (map.float("min_inclusive") to map.float("max_exclusive")).also { (min, max) -> require(!(max <= min)) { "Uniform maximum must exceed its minimum" } }
            "clamped_normal" -> (map.float("min") to map.float("max")).also { (min, max) -> map.float("mean"); map.float("deviation"); require(!(max < min)) { "Clamped normal maximum below its minimum" } }
            "trapezoid" -> (map.float("min") to map.float("max")).also { (min, max) -> require(!(max < min) && !(map.float("plateau") > max - min)) { "Invalid trapezoid" } }
            else -> throw IllegalArgumentException("Unknown float provider type ${map["type"]}")
        }
    }

    private fun variant(data: Any?, vararg models: String): Map<String, Any?> = data.compound().let {
        val model = it.stringOr("model", "normal")
        require(model in models) { "Unknown model $model" }
        linkedMapOf("model" to model, "asset_id" to identifier(it["asset_id"], "asset_id"), "baby_asset_id" to identifier(it["baby_asset_id"], "baby_asset_id"))
    }

    private fun sounds(map: Map<*, *>, keys: List<String>, references: SyncedReferences): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (key in keys) if (key in map) out[key] = soundHolder(map[key], references)
        return out
    }

    private fun soundHolder(value: Any?, references: SyncedReferences): Any = when (value) {
        is String -> SoundEvents.identifier(value).also { references.element(SOUND_EVENT, it) }
        is Map<*, *> -> {
            val name = SoundEvents.identifier(value["sound_id"] ?: throw IllegalArgumentException("Sound event without sound_id"))
            val out = linkedMapOf<String, Any?>("sound_id" to name)
            SoundEvents.range(value["range"])?.let { out["range"] = it }
            out
        }

        else -> throw IllegalArgumentException("Not a sound event: $value")
    }

    private fun locationEffects(value: Any?, references: SyncedReferences): List<Any?> {
        if (value == null) return emptyList()
        val list = value as? List<*> ?: throw IllegalArgumentException("Expected location_based_effects list")
        return list.map { conditional(it, references) { effect -> entityEffect(effect.compound(), references) }; it }
    }

    private fun blockTransformer(data: Any?, references: SyncedReferences): List<Map<String, Any?>> {
        require(data is List<*> && data.size in 1..200) { "Block transformer needs 1 to 200 records" }
        return data.map { record ->
            val map = record.compound()
            val out = LinkedHashMap<String, Any?>()
            out["block_state_provider"] = provider(map["block_state_provider"] ?: throw IllegalArgumentException("Missing block state provider"), references)
            map["sound"]?.let { out["sound"] = soundHolder(it, references) }
            val particle = map.stringOr("particle", "none")
            require(particle in setOf("none", "scrape", "wax_on", "wax_off")) { "Unknown particle $particle" }
            out["particle"] = particle
            val faces = map["disallowed_faces"]?.let { value ->
                val list = value as? List<*> ?: throw IllegalArgumentException("Invalid disallowed_faces")
                list.map { directionName(it) }
            } ?: emptyList()
            out["disallowed_faces"] = faces
            map["loot"]?.let { out["loot"] = identifier(it, "loot") }
            val drop = map.stringOr("drop_strategy", "from_middle")
            require(drop in setOf("from_middle", "clicked_face")) { "Unknown drop strategy $drop" }
            out["drop_strategy"] = drop
            val transform = map.stringOr("transform_type", "single_block")
            require(transform in setOf("single_block", "copper_chest")) { "Unknown transform type $transform" }
            out["transform_type"] = transform
            out["update_from_neighbors"] = map.bool("update_from_neighbors", true)
            out["consume_on_use"] = map.bool("consume_on_use", true)
            val damage = map.int("item_damage_per_use", 0)
            require(damage >= 0) { "Negative item damage" }
            out["item_damage_per_use"] = damage
            out
        }
    }

    private fun directionName(value: Any?): String {
        val name = (value as? String ?: throw IllegalArgumentException("Invalid direction $value")).removePrefix("minecraft:")
        require(name in DIRECTIONS) { "Unknown direction $name" }
        return name
    }

    /** Validates dispense behaviors and returns their canonical data form; [normalize] converts numbers to the data form's types. */
    internal fun dispenseBehaviors(data: Any?, references: SyncedReferences = SyncedReferences(), normalize: Boolean = false): List<Map<String, Any?>> {
        val list = data as? List<*> ?: throw IllegalArgumentException("Expected a list of dispense behaviors")
        return list.map { behavior ->
            val map = behavior.compound()
            val rawType = map.string("type")
            val type = rawType.removePrefix("minecraft:")
            require(type in DISPENSE_TYPES) { "Unknown dispense behavior type $rawType" }
            val out = linkedMapOf<String, Any?>("type" to "minecraft:$type")
            when (type) {
                "shoot_projectile" -> {
                    val offset = map["offset"] as? List<*> ?: throw IllegalArgumentException("Missing offset")
                    require(offset.size == 3 && offset.all { it is Number }) { "Invalid offset $offset" }
                    val scale = map["scale"] as? Number ?: throw IllegalArgumentException("Missing scale")
                    val uncertainty = map.float("uncertainty")
                    val power = map.float("power")
                    require(totalCompare(uncertainty, 0.0f) >= 0 && totalCompare(uncertainty, 128.0f) <= 0) { "Uncertainty out of range" }
                    require(totalCompare(power, 0.0f) >= 0 && totalCompare(power, 128.0f) <= 0) { "Power out of range" }
                    out["offset"] = if (normalize) offset.map { (it as Number).toDouble() } else offset
                    out["scale"] = if (normalize) scale.toDouble() else scale
                    out["uncertainty"] = if (normalize) uncertainty else map["uncertainty"]
                    out["power"] = if (normalize) power else map["power"]
                    map["sound"]?.let { sound ->
                        val s = sound.compound()
                        val volume = canonicalFloatProvider(s["volume"] ?: throw IllegalArgumentException("Missing volume"), normalize)
                        val pitch = canonicalFloatProvider(s["pitch"] ?: throw IllegalArgumentException("Missing pitch"), normalize)
                        out["sound"] = linkedMapOf(
                            "sound" to soundHolder(s["sound"] ?: throw IllegalArgumentException("Missing sound"), references),
                            "volume" to volume, "pitch" to pitch,
                        )
                    }
                }

                "transform_block" -> {
                    val transformer = identifier(map["transformer"] ?: throw IllegalArgumentException("Missing transformer"), "transformer")
                    references.element(BLOCK_TRANSFORMER, transformer)
                    out["transformer"] = transformer
                }
            }
            out
        }
    }

    private fun dialog(data: Map<*, *>, references: SyncedReferences, registries: Registries?): Map<*, *> {
        val lookup = object : DialogCodec.DialogLookup {
            override fun contains(id: ResourceLocation): Boolean {
                references.element(DIALOG, id.toString())
                return true
            }

            override fun containsTag(id: ResourceLocation): Boolean {
                references.tag(DIALOG, id.toString())
                return true
            }
        }
        DialogCodec.decode(data, registries, null, lookup, referenceCallback(references))
        return data
    }

    private fun totalCompare(a: Float, b: Float): Int = a.compareTo(b)

    private fun boolValue(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        else -> throw IllegalArgumentException("Expected boolean $value")
    }

    private fun requireIdentifier(value: String) {
        identifier(value, "identifier")
    }

    private fun identifier(value: Any?, field: String): String {
        val text = value as? String ?: throw IllegalArgumentException("Expected identifier for $field: $value")
        val identifier = try {
            ResourceLocationUtil.identifier(text)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid identifier for $field: $text", error)
        }
        require(identifier.path.isNotEmpty()) { "Invalid identifier for $field: $text" }
        return identifier.toString()
    }

    fun keyframes(ticks: List<Int>, period: Int?) {
        require(ticks.isNotEmpty()) { "Empty keyframes" }
        for ((index, tick) in ticks.withIndex()) {
            require(tick >= 0) { "Negative keyframe tick" }
            if (period != null) require(tick <= period) { "Keyframe $tick outside period $period" }
            if (index > 0) require(tick >= ticks[index - 1]) { "Keyframes out of order" }
        }
        if (ticks.size <= 1) return
        var prior = ticks.last()
        var repeats = 0
        for (tick in ticks) {
            if (tick == prior) {
                require(++repeats <= 2) { "Too many keyframes on tick $tick" }
            } else {
                repeats = 0
            }
            prior = tick
        }
    }

    private fun Any?.compound() = this as? Map<*, *> ?: throw IllegalArgumentException("Expected a compound: $this")
    private fun Map<*, *>.number(key: String) = this[key] as? Number ?: throw IllegalArgumentException("Missing number $key")
    private fun Map<*, *>.int(key: String): Int = number(key).toInt()
    private fun Map<*, *>.int(key: String, default: Int?): Int = if (key in this) int(key) else default ?: throw IllegalArgumentException("Missing $key")
    private fun Map<*, *>.intOrNull(key: String): Int? = if (key in this) int(key) else null
    private fun Map<*, *>.float(key: String): Float = number(key).toFloat()
    private fun Map<*, *>.float(key: String, default: Float): Float = if (key in this) float(key) else default
    private fun Map<*, *>.double(key: String): Double = number(key).toDouble()
    private fun Map<*, *>.double(key: String, default: Double): Double = if (key in this) double(key) else default
    private fun Map<*, *>.string(key: String): String = this[key] as? String ?: throw IllegalArgumentException("Expected string $key: ${this[key]}")
    private fun Map<*, *>.stringOrNull(key: String): String? = if (key in this) string(key) else null
    private fun Map<*, *>.stringOr(key: String, default: String): String = if (key in this) string(key) else default
    private fun Map<*, *>.required(vararg keys: String) {
        for (key in keys) require(this[key] != null) { "Missing $key" }
    }

    private fun Map<*, *>.enum(key: String, vararg values: String) {
        stringOrNull(key)?.let { require(it in values) { "Unknown $key $it" } }
    }

    private fun Map<*, *>.bool(key: String): Boolean = boolValue(this[key] ?: throw IllegalArgumentException("Missing boolean $key"))
    private fun Map<*, *>.bool(key: String, default: Boolean): Boolean = if (key in this) bool(key) else default
}

/** Registry references made while decoding, checked once registries and tags are bound: entries and tags of synchronized and of built-in registries. */
class SyncedReferences {
    private val elements = ArrayList<Pair<ResourceLocation, ResourceLocation>>()
    private val tags = ArrayList<Pair<ResourceLocation, ResourceLocation>>()

    operator fun plusAssign(other: SyncedReferences) {
        elements += other.elements
        tags += other.tags
    }

    fun element(registry: ResourceLocation, id: String) {
        elements += registry to ResourceLocation.of(id)
    }

    fun tag(registry: ResourceLocation, id: String) {
        tags += registry to ResourceLocation.of(id.removePrefix("#"))
    }

    fun holderSet(registry: ResourceLocation, value: Any) {
        fun identifier(raw: String): String {
            val text = raw.removePrefix("#")
            val id = try { ResourceLocationUtil.identifier(text) } catch (error: IllegalArgumentException) { throw IllegalArgumentException("Invalid identifier: $raw", error) }
            require(id.path.isNotEmpty()) { "Invalid identifier: $raw" }
            return id.toString()
        }
        when (value) {
            is String -> if (value.startsWith("#")) tag(registry, identifier(value)) else element(registry, identifier(value))
            is List<*> -> value.forEach {
                val text = it as? String ?: throw IllegalArgumentException("Invalid holder set element $it")
                element(registry, identifier(text))
            }
            else -> throw IllegalArgumentException("Invalid holder set $value")
        }
    }

    /**
     * The references of enchantment effects and their requirements that the built-in pack makes (data/core-pack-items 9.3):
     * item, block, fluid, biome and entity type holder sets of predicates, damage type tags of damage source predicates and the damage type of a damage effect.
     * The block predicate of a replace disk effect decodes like a transformer's.
     */
    fun effects(value: Any?) {
        when (value) {
            is List<*> -> value.forEach { effects(it) }
            is Map<*, *> -> {
                if (value["type"]?.toString()?.removePrefix("minecraft:") in setOf("replace_block", "replace_disk")) value["predicate"]?.let { BlockPredicates.validate(it) }
                for ((key, child) in value) {
                    val registry = HOLDER_SETS[key]
                    when {
                        child == null -> Unit
                        registry != null && (child is String || child is List<*> && child.all { it is String }) -> holderSet(registry, child)
                        key == "damage_type" && child is String -> element(DAMAGE_TYPE, child)
                        key == "tags" && child is List<*> -> for (tag in child) ((tag as? Map<*, *>)?.get("id") as? String)?.let { tag(DAMAGE_TYPE, it) }
                        else -> effects(child)
                    }
                }
            }
        }
    }

    /** Warns about references that name nothing. Built-in tables and registries cover the references made by the built-in registries. */
    fun check(registries: Registries, bound: TagManager) {
        for ((registry, id) in elements.toSet()) {
            if (registries.syncedRegistry(registry)?.has(id) != true && !builtIn(registries, registry, id)) SyncedSchemas.warn("Unbound reference $id in $registry")
        }
        for ((registry, tag) in tags.toSet()) if (!bound.bound(registry, tag)) SyncedSchemas.warn("Unbound tag reference #$tag in $registry")
    }

    fun checkBuiltIn(registries: Registries, previous: TagManager, received: Map<ResourceLocation, Map<ResourceLocation, IntArray>>) {
        for ((registry, id) in elements) {
            if (registry in SyncedRegistries) continue
            require(builtIn(registries, registry, id)) { "Unbound reference $id in $registry" }
        }
        for ((registry, tag) in tags) {
            if (registry in SyncedRegistries) continue
            require(received[registry]?.containsKey(tag) ?: previous.bound(registry, tag)) { "Unbound tag reference #$tag in $registry" }
        }
    }

    fun checkSynced(registries: Registries, received: Map<ResourceLocation, Map<ResourceLocation, IntArray>>, errors: RegistryLoadErrors) {
        for ((registry, entries) in elements.filter { it.first in SyncedRegistries }.groupBy({ it.first }, { it.second })) {
            val missing = entries.filter { it !in registries.syncedData[registry].orEmpty() }
            if (missing.isNotEmpty()) errors.registry(registry, unbound("values", registry, missing))
        }
        for ((registry, entries) in tags.filter { it.first in SyncedRegistries }.groupBy({ it.first }, { it.second })) {
            val missing = entries.filter { it !in received[registry].orEmpty() }
            if (missing.isNotEmpty() && elements.none { (target, id) -> target == registry && id !in registries.syncedData[target].orEmpty() }) {
                errors.registry(registry, unbound("tags", registry, missing))
            }
        }
    }

    private fun unbound(kind: String, registry: ResourceLocation, ids: List<ResourceLocation>) =
        "Unbound $kind in registry ResourceKey[minecraft:root / $registry]: ${ids.distinct().sortedWith(RegistryLoadErrors.ID)}"

    private fun builtIn(registries: Registries, registry: ResourceLocation, id: ResourceLocation) =
        (BuiltinRegistries.find(registry.path)?.registry?.getId(id) ?: -1) >= 0 ||
            when (registry.path) {
                "item" -> ItemDefaultsTable[id] != null || registries.item[id] != null
                "block" -> BlockStateTable[id] != null || registries.block[id] != null
                "entity_type" -> registries.entityType[id] != null
                "enchantment" -> registries.enchantment[id] != null
                else -> false
            }

    private companion object {
        val DAMAGE_TYPE = minecraft("damage_type")
        val HOLDER_SETS = mapOf(
            "items" to minecraft("item"), "blocks" to minecraft("block"), "immune_blocks" to minecraft("block"), "fluids" to minecraft("fluid"), "biomes" to minecraft("worldgen/biome"), "minecraft:entity_type" to minecraft("entity_type"),
        )
    }
}
