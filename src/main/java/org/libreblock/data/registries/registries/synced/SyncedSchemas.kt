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

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector.Companion.has
import org.libreblock.tags.TagManager

/** Network schema checks of synchronized registry entries (data/synced-registries, section 5). */
object SyncedSchemas {
    private val WORLD_CLOCK = minecraft("world_clock")
    private val TIMELINE = minecraft("timeline")
    private val ENCHANTMENT = minecraft("enchantment")
    private val DAMAGE_TYPE = minecraft("damage_type")
    private val TEST_ENVIRONMENT = minecraft("test_environment")
    private val BLOCK_STATE_PROVIDER = minecraft("worldgen/block_state_provider")
    private val BLOCK = minecraft("block")
    private val FLUID = minecraft("fluid")
    private val BIOME = minecraft("worldgen/biome")
    private val ITEM = minecraft("item")
    private val BLOCK_TRANSFORMER = minecraft("block_transformer")
    private val DIALOG = minecraft("dialog")
    private val PROVIDER_TYPES = setOf("simple", "rule_based", "copy_properties", "weighted", "random_block", "rotated", "randomized_int", "noise", "noise_threshold", "dual_noise")
    private val SCALING = setOf("never", "when_caused_by_living_non_player", "always")
    private val SLOTS = setOf("any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body", "saddle")
    private val SOUND_EVENT = minecraft("sound_event")
    private val ATTRIBUTE = minecraft("attribute")
    private val OPERATIONS = setOf("add_value", "add_multiplied_base", "add_multiplied_total")
    private val SOUND_VARIANTS = mapOf(
        "wolf_sound_variant" to listOf("ambient_sound", "death_sound", "growl_sound", "hurt_sound", "pant_sound", "whine_sound", "step_sound"),
        "pig_sound_variant" to listOf("ambient_sound", "hurt_sound", "death_sound", "step_sound", "eat_sound"),
        "cat_sound_variant" to listOf("ambient_sound", "stray_ambient_sound", "hiss_sound", "hurt_sound", "death_sound", "eat_sound", "beg_for_food_sound", "purr_sound", "purreow_sound"),
        "chicken_sound_variant" to listOf("ambient_sound", "hurt_sound", "death_sound", "step_sound"),
    )
    private val COW_SOUNDS = listOf("ambient_sound", "hurt_sound", "death_sound", "step_sound")
    private const val MIN_SCALE = 1.0E-5f
    private val CHAT_PARAMETERS = setOf("sender", "target", "content")

    fun validate(registry: ResourceLocation, data: Any?, references: SyncedReferences = SyncedReferences()) {
        if (registry.namespace != "minecraft") return
        when (registry.path) {
            "worldgen/biome" -> biome(data.compound())
            "dimension_type" -> dimensionType(data.compound(), references)
            "timeline" -> timeline(data.compound(), references)
            "painting_variant" -> data.compound().let {
                require(it.int("width") in 1..16 && it.int("height") in 1..16) { "Painting size out of range" }
                it.required("asset_id")
            }

            "wolf_variant" -> data.compound().let { variant -> for (key in arrayOf("assets", "baby_assets")) variant[key].compound().required("wild", "tame", "angry") }
            "pig_variant", "chicken_variant" -> variant(data, "normal", "cold")
            "cow_variant" -> variant(data, "normal", "cold", "warm")
            "cat_variant" -> data.compound().required("asset_id", "baby_asset_id")
            "frog_variant" -> data.compound().required("asset_id")
            "zombie_nautilus_variant" -> data.compound().let { it.required("asset_id"); it.enum("model", "normal", "warm") }
            "wolf_sound_variant", "pig_sound_variant", "cat_sound_variant", "chicken_sound_variant" -> data.compound().let {
                for (age in arrayOf("adult_sounds", "baby_sounds")) sounds(it[age].compound(), SOUND_VARIANTS[registry.path]!!, references)
            }

            "cow_sound_variant" -> sounds(data.compound(), COW_SOUNDS, references)
            "world_clock" -> data.compound()
            "trim_material" -> data.compound().required("palette_id", "description")
            "trim_pattern" -> data.compound().required("asset_id", "description")
            "banner_pattern" -> data.compound().required("asset_id", "translation_key")
            "decorated_pot_pattern" -> data.compound().required("asset_id")
            "damage_type" -> data.compound().let {
                it.required("message_id"); it.float("exhaustion")
                require(it.string("scaling") in SCALING) { "Unknown damage scaling ${it["scaling"]}" }
                it.enum("effects", "hurt", "thorns", "drowning", "burning", "poking", "freezing")
                it.enum("death_message_type", "default", "fall_variants", "intentional_game_design")
            }

            "enchantment" -> data.compound().let {
                it.required("description")
                references.holderSet(ITEM, it["supported_items"] ?: throw IllegalArgumentException("Missing supported_items"))
                it["primary_items"]?.let { set -> references.holderSet(ITEM, set) }
                require(it.int("weight") in 1..1024) { "Enchantment weight out of range" }
                require(it.int("max_level") in 1..255) { "Enchantment max level out of range" }
                for (cost in arrayOf("min_cost", "max_cost")) it[cost].compound().let { c -> c.int("base"); c.int("per_level_above_first") }
                require(it.int("anvil_cost") >= 0) { "Negative anvil cost" }
                val slots = it["slots"] as? List<*> ?: throw IllegalArgumentException("Missing slots")
                for (slot in slots) require(slot in SLOTS) { "Unknown slot group $slot" }
                it["exclusive_set"]?.let { set -> references.holderSet(ENCHANTMENT, set) }
                it["effects"]?.let { effects -> enchantmentEffects(effects.compound(), references) }
            }

            "instrument" -> data.compound().let {
                it.required("sound_event", "description")
                require(it.float("use_duration") >= 0.0f) { "Negative use duration" }
                require(it.float("range") > 0.0f) { "Non-positive range" }
                require((it.intOrNull("durability_damage") ?: 0) >= 0) { "Negative durability damage" }
            }

            "jukebox_song" -> data.compound().let {
                it.required("sound_event", "description")
                require(it.float("length_in_seconds") > 0.0f) { "Non-positive song length" }
                require(it.int("comparator_output") in 0..15) { "Comparator output out of range" }
            }

            "sulfur_cube_archetype" -> data.compound().let {
                references.holderSet(ITEM, it["items"] ?: throw IllegalArgumentException("Missing items"))
                for (modifier in it["attribute_modifiers"] as? List<*> ?: throw IllegalArgumentException("Missing attribute_modifiers")) attribute(modifier.compound(), references) { amount -> require(amount is Number) { "Invalid amount $amount" } }
                if ("buoyant" in it) it.bool("buoyant")
                it["explosion"]?.compound()?.let { explosion ->
                    require(explosion.int("power") >= 0 && explosion.int("fuse") >= 1) { "Explosion out of range" }
                    explosion.bool("causes_fire")
                }
                it["contact_damage"]?.compound()?.let { damage ->
                    references.element(DAMAGE_TYPE, damage.string("damage_type") ?: throw IllegalArgumentException("Missing damage type"))
                    floatProviderBounds(damage["amount"]).let { (min, max) -> require(min >= 0.0f && max.isFinite()) { "Contact damage out of range" } }
                    damage.bool("attribute_to_source")
                }
                it["knockback_modifiers"].compound().let { k -> k.float("horizontal_power"); k.float("vertical_power") }
                it["sound_settings"].compound().let { s ->
                    sounds(s, listOf("hit_sound", "push_sound"), references)
                    s.float("push_sound_impulse_threshold"); s.float("push_sound_cooldown")
                }
                references.effects(it["location_based_effects"])
            }

            "test_environment" -> testEnvironment(data, references)
            "test_instance" -> data.compound().let {
                require(it.string("type")?.removePrefix("minecraft:") in setOf("block_based", "function")) { "Unknown test instance type ${it["type"]}" }
                testEnvironment(it["environment"] ?: throw IllegalArgumentException("Missing environment"), references)
                it.required("structure")
                require(it.int("max_ticks") >= 1) { "max_ticks must be positive" }
                require((it.intOrNull("setup_ticks") ?: 0) >= 0) { "Negative setup_ticks" }
                require((it.intOrNull("max_attempts") ?: 1) >= 1 && (it.intOrNull("required_successes") ?: 1) >= 1) { "Attempts must be positive" }
                require((it.intOrNull("padding") ?: 0) in 0..128) { "Padding out of range" }
                it.enum("rotation", "none", "clockwise_90", "180", "counterclockwise_90")
            }

            "block_sound_set" -> data.compound().let {
                require((it.floatOrNull("volume") ?: 1.0f) in 1.0E-5f..10.0f) { "Volume out of range" }
                require((it.floatOrNull("pitch") ?: 1.0f) in 1.0E-5f..2.0f) { "Pitch out of range" }
            }

            "chat_type" -> data.compound().let { type ->
                for (key in arrayOf("chat", "narration")) {
                    val decoration = type[key].compound()
                    require(decoration["translation_key"] is String) { "Missing translation key in $key" }
                    val parameters = decoration["parameters"] as? List<*> ?: throw IllegalArgumentException("Missing parameters in $key")
                    for (parameter in parameters) require(parameter in CHAT_PARAMETERS) { "Unknown chat parameter $parameter" }
                }
            }

            "worldgen/block_state_provider" -> provider(data ?: throw IllegalArgumentException("Missing block state provider"), references, root = true)
            "dispense_behavior" -> for (behavior in data as? List<*> ?: throw IllegalArgumentException("Expected a list of dispense behaviors")) behavior.compound().let {
                when (it.string("type")?.removePrefix("minecraft:") ?: throw IllegalArgumentException("Missing dispense behavior type")) {
                    "transform_block" -> references.element(BLOCK_TRANSFORMER, it.string("transformer") ?: throw IllegalArgumentException("Missing transformer"))
                }
            }

            "dialog" -> dialog(data.compound(), references)
            "block_transformer" -> {
                require(data is List<*> && data.size in 1..200) { "Block transformer needs 1 to 200 records" }
                for (record in data) record.compound().let {
                    provider(it["block_state_provider"] ?: throw IllegalArgumentException("Missing block state provider"), references)
                    it.enum("particle", "none", "scrape", "wax_on", "wax_off")
                    it.enum("drop_strategy", "from_middle", "clicked_face")
                    it.enum("transform_type", "single_block", "copper_chest")
                    require((it.intOrNull("item_damage_per_use") ?: 0) >= 0) { "Negative item damage" }
                }
            }
        }
    }

    /**
     * A block state provider holder (data/synced-registries 5.17; data/core-pack-blocks 21 to 24): a string references a registry entry,
     * a compound is a block state in full form (data/block-states 6.6) or a typed provider, never both. Rule predicates decode by item/use-gaps statements 1 to 7.
     */
    private fun provider(provider: Any, references: SyncedReferences, root: Boolean = false) {
        if (provider is String) {
            require(!root) { "A block state provider entry can not be a reference" }
            return references.element(BLOCK_STATE_PROVIDER, provider)
        }
        val map = provider.compound()
        val type = map.string("type")?.removePrefix("minecraft:")
        require((type == null) != ("id" !in map)) { "Expected a block state or a typed block state provider: $map" }
        if (type == null) return state(map, references)
        require(type in PROVIDER_TYPES) { "Unknown block state provider type ${map["type"]}" }
        fun nested(key: String) = provider(map[key] ?: throw IllegalArgumentException("Missing $key"), references)
        fun states(key: String) = (map[key] as? List<*>)?.takeIf { it.isNotEmpty() }?.forEach { state(it, references) } ?: throw IllegalArgumentException("Missing $key")
        when (type) {
            "simple" -> state(map["state"], references)
            "copy_properties" -> nested("source")
            "rotated" -> nested("state")
            "random_block" -> references.holderSet(BLOCK, map["blocks"] ?: throw IllegalArgumentException("Missing blocks"))
            "randomized_int" -> {
                nested("source")
                map.required("property", "values")
            }

            "weighted" -> for (entry in (map["entries"] as? List<*>)?.takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("Missing entries")) entry.compound().let {
                state(it["data"], references)
                require(it.int("weight") >= 0) { "Negative weight" }
            }

            "rule_based" -> {
                for (rule in map["rules"] as? List<*> ?: throw IllegalArgumentException("Missing rules")) {
                    val compound = rule.compound()
                    BlockPredicates.validate(compound["if_true"], { references.element(BLOCK, it) }, { references.element(FLUID, it) }, { references.holderSet(BIOME, it) })
                    provider(compound["then"] ?: throw IllegalArgumentException("Missing then"), references)
                }
                map["fallback"]?.let { provider(it, references) }
            }

            else -> {
                map.number("seed")
                noise(map["noise"].compound())
                require(map.float("scale") > 0.0f) { "Non-positive noise scale" }
                if (type == "noise_threshold") {
                    require(map.float("threshold") in -1.0f..1.0f && map.float("high_chance") in 0.0f..1.0f) { "Noise threshold out of range" }
                    state(map["default_state"], references); states("low_states"); states("high_states")
                    return
                }
                states("states")
                if (type != "dual_noise") return
                noise(map["slow_noise"].compound())
                require(map.float("slow_scale") > 0.0f) { "Non-positive slow noise scale" }
                val variety = when (val variety = map["variety"]) {
                    is Number -> listOf(variety, variety)
                    is List<*> -> variety.also { require(it.size == 2) { "Variety needs two bounds" } }
                    is Map<*, *> -> listOf(variety["min_inclusive"], variety["max_inclusive"])
                    else -> throw IllegalArgumentException("Missing variety")
                }.map { (it as? Number)?.toInt() ?: throw IllegalArgumentException("Invalid variety $it") }
                require(variety[0] in 1..64 && variety[1] in variety[0]..64) { "Variety out of range" }
            }
        }
    }

    /** A block state in compact form: a bare block id, or `{id, properties?}`. */
    private fun state(state: Any?, references: SyncedReferences) {
        if (state is String) return references.element(BLOCK, state)
        val map = state as? Map<*, *> ?: throw IllegalArgumentException("Expected a block state: $state")
        references.element(BLOCK, map.string("id") ?: throw IllegalArgumentException("Missing block id: $map"))
        require(map["properties"] is Map<*, *>?) { "Invalid block state properties" }
    }

    /** Noise settings (data/core-pack-blocks 23). */
    private fun noise(noise: Map<*, *>) {
        require((noise.doubleOrNull("base_amplitude") ?: 1.0) in MIN_SCALE.toDouble()..1000000.0) { "Base amplitude out of range" }
        require(noise.int("base_octave") in -32..32) { "Base octave out of range" }
        val octaves = noise.intOrNull("octave_count") ?: 1
        require(octaves in 1..32) { "Octave count out of range" }
        noise["normalize"]?.let { require(it is Boolean || it is Number || it == "legacy") { "Invalid normalize $it" } }
        val modifiers = noise["amplitude_modifiers"] as List<*>? ?: return
        require(modifiers.size <= 32 && modifiers.all { it is Number && it.toDouble() in 0.0..1000000.0 }) { "Amplitude modifiers out of range" }
        require(modifiers.isEmpty() || modifiers.size == octaves) { "Amplitude modifiers do not match the octave count" }
    }

    /** The registry references of a dialog (data/synced-registries 5.18): `dialogs` of a dialog list names entries, a tag or inline dialogs. */
    private fun dialog(dialog: Map<*, *>, references: SyncedReferences) {
        if (dialog.string("type")?.removePrefix("minecraft:") != "dialog_list") return
        when (val dialogs = dialog["dialogs"] ?: throw IllegalArgumentException("Missing dialogs")) {
            is String -> references.holderSet(DIALOG, dialogs)
            is Map<*, *> -> dialog(dialogs, references)
            is List<*> -> for (entry in dialogs) if (entry is Map<*, *>) dialog(entry, references) else references.element(DIALOG, entry.toString())
            else -> throw IllegalArgumentException("Invalid dialog set $dialogs")
        }
    }

    /** The present [keys] of [map] are sound event holders: a built-in sound event id or an inline `{sound_id, range?}`. */
    private fun sounds(map: Map<*, *>, keys: List<String>, references: SyncedReferences) {
        for (key in keys) when (val sound = map[key] ?: continue) {
            is String -> references.element(SOUND_EVENT, sound)
            else -> require(sound.compound()["sound_id"] is String) { "Missing sound_id in $key" }
        }
    }

    /** An attribute modifier record `{id, attribute, amount, operation}`. */
    private fun attribute(record: Map<*, *>, references: SyncedReferences, amount: (Any?) -> Unit) {
        record.required("id")
        references.element(ATTRIBUTE, record.string("attribute") ?: throw IllegalArgumentException("Missing attribute"))
        amount(record["amount"])
        require(record.string("operation") in OPERATIONS) { "Unknown attribute operation ${record["operation"]}" }
    }

    /** Enchantment effect components: the shapes of those the client evaluates, the references of all. */
    private fun enchantmentEffects(effects: Map<*, *>, references: SyncedReferences) {
        for ((key, value) in effects) when (key.toString().removePrefix("minecraft:")) {
            "attributes" -> for (record in value as? List<*> ?: throw IllegalArgumentException("Expected a list of attributes")) attribute(record.compound(), references, ::levelBased)
            "crossbow_charge_time", "trident_spin_attack_strength" -> valueEffect(value)
        }
        references.effects(effects)
    }

    private fun valueEffect(effect: Any?) {
        val map = effect.compound()
        when (map.string("type")?.removePrefix("minecraft:")) {
            "add", "set" -> levelBased(map["value"])
            "multiply" -> levelBased(map["factor"])
            "exponential" -> { levelBased(map["base"]); levelBased(map["exponent"]) }
            "all_of" -> (map["effects"] as? List<*> ?: throw IllegalArgumentException("Missing effects")).forEach { valueEffect(it) }
            "remove_binomial" -> levelBased(map["chance"])
            else -> throw IllegalArgumentException("Unknown value effect type ${map["type"]}")
        }
    }

    /** A level-based value: a bare float, or a typed compound other than `constant`. */
    private fun levelBased(value: Any?) {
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

    /**
     * The lowest and highest value of a float provider. Its own min/max checks are plain comparisons, which are false for not-a-number,
     * so a not-a-number field gets through them and is left to the caller's range check.
     */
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

    private fun variant(data: Any?, vararg models: String) = data.compound().let { it.required("asset_id", "baby_asset_id"); it.enum("model", *models) }

    fun testEnvironment(data: Any?, references: SyncedReferences) {
        if (data is String) return references.element(TEST_ENVIRONMENT, data)
        val environment = data.compound()
        when (environment.string("type")?.removePrefix("minecraft:")) {
            "all_of" -> (environment["definitions"] as? List<*> ?: throw IllegalArgumentException("Missing definitions")).forEach { testEnvironment(it, references) }
            "clock_time" -> {
                references.element(WORLD_CLOCK, environment.string("clock") ?: throw IllegalArgumentException("Missing clock"))
                require(environment.int("time") >= 0) { "Negative time" }
            }

            "difficulty" -> require(environment.string("difficulty") in setOf("peaceful", "easy", "normal", "hard")) { "Unknown difficulty" }
            "function" -> Unit
            "game_rules" -> environment["rules"].compound()
            "timeline_attributes" -> (environment["timelines"] as? List<*> ?: throw IllegalArgumentException("Missing timelines")).forEach { references.element(TIMELINE, it.toString()) }
            "weather" -> require(environment.string("weather") in setOf("clear", "rain", "thunder")) { "Unknown weather" }
            else -> throw IllegalArgumentException("Unknown test environment type ${environment["type"]}")
        }
    }

    fun biome(data: Map<*, *>) {
        data.bool("has_precipitation"); data.float("temperature"); data.float("downfall")
        data.string("temperature_modifier")?.let { require(it in setOf("none", "frozen")) { "Unknown temperature modifier $it" } }
        val effects = data["effects"].compound()
        requireNotNull(effects["water_color"]) { "Missing water color" }
        effects.string("grass_color_modifier")?.let { require(it in setOf("none", "dark_forest", "swamp")) { "Unknown grass color modifier $it" } }
    }

    fun dimensionType(data: Map<*, *>, references: SyncedReferences) {
        data.bool("has_skylight"); data.bool("has_ceiling"); data.bool("has_ender_dragon_fight")
        data.float("ambient_light")
        require(data.double("coordinate_scale") in MIN_SCALE.toDouble()..3.0E7) { "Coordinate scale out of range" }
        val minY = data.int("min_y")
        val height = data.int("height")
        require(minY in -2032..2031 && minY % 16 == 0) { "Invalid min_y $minY" }
        require(height in 16..4064 && height % 16 == 0) { "Invalid height $height" }
        require(minY + height <= 2032) { "min_y + height exceeds 2032" }
        require(data.int("logical_height") in 0..height) { "Logical height out of range" }
        references.holderSet(BLOCK, data["infiniburn"] ?: throw IllegalArgumentException("Missing infiniburn"))
        requireNotNull(data["monster_spawn_light_level"]) { "Missing monster_spawn_light_level" }
        require(data.int("monster_spawn_block_light_limit") in 0..15) { "Monster spawn block light limit out of range" }
        data.string("skybox")?.let { require(it in setOf("none", "overworld", "end")) { "Unknown skybox $it" } }
        data.string("cardinal_light")?.let { require(it in setOf("default", "nether")) { "Unknown cardinal light $it" } }
        data.string("default_clock")?.let { references.element(WORLD_CLOCK, it) }
        data["timelines"]?.let { references.holderSet(TIMELINE, it) }
    }

    fun timeline(data: Map<*, *>, references: SyncedReferences) {
        references.element(WORLD_CLOCK, data.string("clock") ?: throw IllegalArgumentException("Missing clock"))
        val period = data.intOrNull("period_ticks")
        if (period != null) require(period >= 1) { "Period must be positive" }
        (data["tracks"] as Map<*, *>?)?.values?.forEach { track ->
            val keyframes = (track.compound()["keyframes"] as? List<*>)?.map { it.compound().int("ticks") } ?: throw IllegalArgumentException("Missing keyframes")
            keyframes(keyframes, period)
        }
        (data["time_markers"] as Map<*, *>?)?.values?.forEach { marker ->
            val ticks = if (marker is Map<*, *>) marker.int("ticks") else (marker as Number).toInt()
            require(ticks >= 0) { "Negative time marker" }
            if (period != null) require(ticks < period) { "Time marker $ticks outside period $period" }
        }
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
    private fun Map<*, *>.int(key: String) = number(key).toInt()
    private fun Map<*, *>.intOrNull(key: String) = (this[key] as Number?)?.toInt()
    private fun Map<*, *>.float(key: String) = number(key).toFloat()
    private fun Map<*, *>.floatOrNull(key: String) = (this[key] as Number?)?.toFloat()
    private fun Map<*, *>.double(key: String) = number(key).toDouble()
    private fun Map<*, *>.doubleOrNull(key: String) = (this[key] as Number?)?.toDouble()
    private fun Map<*, *>.string(key: String) = this[key]?.toString()
    private fun Map<*, *>.required(vararg keys: String) {
        for (key in keys) requireNotNull(this[key]) { "Missing $key" }
    }

    private fun Map<*, *>.enum(key: String, vararg values: String) {
        string(key)?.let { require(it in values) { "Unknown $key $it" } }
    }
    private fun Map<*, *>.bool(key: String) = when (val value = this[key]) {
        is Boolean -> value
        is Number -> value.toInt() != 0
        else -> throw IllegalArgumentException("Missing boolean $key")
    }
}

/** Registry references made while decoding, checked once registries and tags are bound: entries and tags of synchronized and of built-in registries. */
class SyncedReferences {
    private val elements = ArrayList<Pair<ResourceLocation, ResourceLocation>>()
    private val tags = ArrayList<Pair<ResourceLocation, ResourceLocation>>()

    fun element(registry: ResourceLocation, id: String) {
        elements += registry to ResourceLocation.of(id)
    }

    fun tag(registry: ResourceLocation, id: String) {
        tags += registry to ResourceLocation.of(id.removePrefix("#"))
    }

    fun holderSet(registry: ResourceLocation, value: Any) {
        when (value) {
            is String -> if (value.startsWith("#")) tag(registry, value) else element(registry, value)
            is List<*> -> value.forEach { element(registry, it.toString()) }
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
                if (value["type"]?.toString()?.removePrefix("minecraft:") == "replace_disk") value["predicate"]?.let { BlockPredicates.validate(it) }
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

    /** Built-in tables cover the built-in registries the client keeps no registry for, such as attributes. */
    fun check(registries: Registries, bound: TagManager) {
        for ((registry, id) in elements) {
            val known = registries.syncedRegistry(registry)?.has(id) == true || (BuiltinRegistries.find(registry.path)?.registry?.getId(id) ?: -1) >= 0
            require(known) { "Unbound reference $id in $registry" }
        }
        for ((registry, tag) in tags) require(bound.bound(registry, tag)) { "Unbound tag reference #$tag in $registry" }
    }

    private companion object {
        val DAMAGE_TYPE = minecraft("damage_type")
        val HOLDER_SETS = mapOf(
            "items" to minecraft("item"), "blocks" to minecraft("block"), "immune_blocks" to minecraft("block"), "fluids" to minecraft("fluid"), "biomes" to minecraft("worldgen/biome"), "minecraft:entity_type" to minecraft("entity_type"),
        )
    }
}
