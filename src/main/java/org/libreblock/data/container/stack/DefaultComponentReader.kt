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

package org.libreblock.data.container.stack

import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.registries.registries.registry.ResourceLocationRegistry
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.TextDataForm
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.tags.TagManager

/**
 * Binds a default component in its data form (spec `data/item-defaults`) to the network value a received patch is compared with:
 * ids against [registries], tags against [tags]. Without registries only the built-in tables resolve; an entry that does not resolve is id -1,
 * which no received value equals. With [keepNames], for a received value, a name into a registry that neither the session nor a built-in table has
 * is kept as its string, and with registries a name its registry does not have fails.
 * With [contextFree], every registry-bound reference or reference set fails, even one into a built-in registry. Without [check], profile property
 * lists are not checked against their limits, for a value that was already read and is only canonicalized again.
 */
class DefaultComponentReader(val registries: Registries?, private val tags: TagManager? = null, private val keepNames: Boolean = false, val contextFree: Boolean = false, val check: Boolean = true, val aliases: Boolean = false) {

    internal var onTag: ((ResourceLocation, ResourceLocation) -> Unit)? = null

    /** Fails a registry-bound reference into [registry] when reading without registry context. */
    fun requireRegistryContext(registry: String) {
        require(!contextFree) { "A $registry reference needs registry context" }
    }

    private fun text(value: Any?) = TextDataForm.read(value, registries, !contextFree, check)

    fun read(type: String, value: Any?): Any? = when (type) {
        "minecraft:max_stack_size", "minecraft:max_damage", "minecraft:damage", "minecraft:repair_cost", "minecraft:ominous_bottle_amplifier", "minecraft:map_id", "minecraft:dyed_color" -> int(value)
        "minecraft:enchantable" -> int(map(value)["value"])
        "minecraft:villager_food" -> int(map(value)["nutrition"])
        "minecraft:minimum_attack_charge", "minecraft:potion_duration_scale" -> float(value)
        "minecraft:enchantment_glint_override" -> bool(value, false)
        "minecraft:unbreakable", "minecraft:glider", "minecraft:waxed", "minecraft:creative_slot_lock" -> Unit
        "minecraft:intangible_projectile" -> emptyMap<String, Any>()
        "minecraft:item_name", "minecraft:custom_name" -> text(value)
        "minecraft:lore" -> list(value).map { text(it) }
        "minecraft:item_model", "minecraft:tooltip_style", "minecraft:note_block_sound" -> DataFormCodec.identifier(value)
        "minecraft:rarity" -> index(RARITIES, value)
        "minecraft:dye", "minecraft:base_color", "minecraft:cushion/color" -> index(ComponentDataForm.DYE_COLORS, value)
        "minecraft:enchantments", "minecraft:stored_enchantments" -> map(value).entries.associateTo(LinkedHashMap()) { (name, level) -> ref("enchantment", name) to int(level) }
        "minecraft:use_effects" -> map(value).let { linkedMapOf("can_sprint" to bool(it["can_sprint"], false), "interact_vibrations" to bool(it["interact_vibrations"], true), "speed_multiplier" to float(it["speed_multiplier"], 0.2f)) }
        "minecraft:attribute_modifiers" -> list(value).map { modifier(map(it)) }
        "minecraft:tooltip_display" -> map(value).let { map ->
            linkedMapOf("split_lines" to bool(map["split_lines"], true), "hide_tooltip" to bool(map["hide_tooltip"], false), "hidden_components" to list(map["hidden_components"] ?: emptyList<Any>()).map { id("data_component_type", it) }.distinct())
        }
        "minecraft:attack_animation", "minecraft:interact_animation" -> map(value).let { linkedMapOf("type" to index(SWING_TYPES, it["type"] ?: "whack"), "duration" to int(it["duration"] ?: 6)) }
        "minecraft:break_sound" -> sound(value)
        "minecraft:dispense_behavior", "minecraft:map_decorations", "minecraft:debug_stick_state", "minecraft:recipes", "minecraft:bucket_entity_data" -> value
        "minecraft:repairable" -> mapOf("items" to holderSet(map(value)["items"], "item"))
        "minecraft:damage_resistant" -> mapOf("types" to holderSet(map(value)["types"], "damage_type"))
        "minecraft:provides_banner_patterns" -> holderSet(value, "banner_pattern")
        "minecraft:tool" -> map(value).let { map ->
            linkedMapOf(
                "rules" to list(map["rules"]).map { rule -> map(rule).let { linkedMapOf("blocks" to holderSet(it["blocks"], "block"), "speed" to it["speed"]?.let(::float), "correct_for_drops" to it["correct_for_drops"]?.let { value -> bool(value, false) }) } },
                "default_mining_speed" to float(map["default_mining_speed"], 1.0f),
                "damage_per_block" to int(map["damage_per_block"] ?: 1),
                "can_destroy_blocks_in_creative" to bool(map["can_destroy_blocks_in_creative"], true),
            )
        }
        "minecraft:weapon" -> map(value).let { linkedMapOf("item_damage_per_attack" to int(it["item_damage_per_attack"] ?: 1), "disable_blocking_for_seconds" to float(it["disable_blocking_for_seconds"], 0.0f)) }
        "minecraft:block_transformer", "minecraft:damage_type", "minecraft:provides_pottery_pattern", "minecraft:chicken/variant" -> ref(SYNCED_IDS.getValue(type), value)
        "minecraft:jukebox_playable", "minecraft:instrument", "minecraft:provides_trim_material" -> holder(SYNCED_IDS.getValue(type), value)
        "minecraft:kinetic_weapon" -> map(value).let { map ->
            linkedMapOf(
                "contact_cooldown_ticks" to int(map["contact_cooldown_ticks"] ?: 10),
                "delay_ticks" to int(map["delay_ticks"] ?: 0),
                "dismount_conditions" to map["dismount_conditions"]?.let(::condition),
                "knockback_conditions" to map["knockback_conditions"]?.let(::condition),
                "damage_conditions" to map["damage_conditions"]?.let(::condition),
                "forward_movement" to float(map["forward_movement"], 0.0f),
                "damage_multiplier" to float(map["damage_multiplier"], 1.0f),
                "sound" to map["sound"]?.let(::sound),
                "hit_sound" to map["hit_sound"]?.let(::sound),
            )
        }
        "minecraft:piercing_weapon" -> map(value).let {
            linkedMapOf("deals_knockback" to bool(it["deals_knockback"], true), "dismounts" to bool(it["dismounts"], false), "sound" to it["sound"]?.let(::sound), "hit_sound" to it["hit_sound"]?.let(::sound))
        }
        "minecraft:attack_range" -> map(value).let { map -> RANGE.entries.associateTo(LinkedHashMap()) { (key, default) -> key to float(map[key], default) } }
        "minecraft:equippable" -> equippable(map(value))
        "minecraft:food" -> map(value).let { linkedMapOf("nutrition" to int(it["nutrition"]), "saturation" to float(it["saturation"]), "can_always_eat" to bool(it["can_always_eat"], false)) }
        "minecraft:consumable" -> map(value).let { map ->
            linkedMapOf(
                "consume_seconds" to float(map["consume_seconds"], 1.6f),
                "animation" to index(ItemData.ANIMATIONS, map["animation"] ?: "eat"),
                "sound" to map["sound"]?.let(::sound),
                "has_consume_particles" to bool(map["has_consume_particles"], true),
                "effects" to list(map["on_consume_effects"] ?: emptyList<Any>()).map { consumeEffect(map(it)) },
            )
        }
        "minecraft:death_protection" -> mapOf("death_effects" to list(map(value)["death_effects"] ?: emptyList<Any>()).map { consumeEffect(map(it)) })
        "minecraft:use_remainder" -> template(value)
        "minecraft:use_cooldown" -> map(value).let { linkedMapOf("seconds" to float(it["seconds"]), "cooldown_group" to it["cooldown_group"]?.let(DataFormCodec::identifier)) }
        "minecraft:blocks_attacks" -> blocksAttacks(map(value))
        "minecraft:cooking_fuel" -> map(value).let { linkedMapOf("burn_time" to resolvable(it["burn_time"], false), "speed_multiplier" to resolvable(it["speed_multiplier"], true)) }
        "minecraft:brewing_fuel" -> map(value).let { linkedMapOf("uses" to resolvable(it["uses"], false), "speed_multiplier" to resolvable(it["speed_multiplier"], true)) }
        "minecraft:compostable" -> mapOf("layers" to resolvable(map(value)["layers"], false))
        "minecraft:mob_visibility" -> map(value).let { linkedMapOf("targeting_entity_types" to holderSet(it["targeting_entity_types"], "entity_type"), "visibility" to float(it["visibility"])) }
        "minecraft:sign_text_front", "minecraft:sign_text_back" -> map(value).let { map ->
            fun lines(raw: Any?) = list(raw).also { require(it.size == 4) { "Sign text needs 4 lines" } }.map { text(it) }
            val messages = lines(map["messages"])
            val filtered = map["filtered_messages"]?.let { raw -> runCatching { lines(raw) }.getOrNull() }?.takeIf { it != messages }
            linkedMapOf(
                "messages" to messages,
                "filtered_messages" to filtered,
                "color" to index(ComponentDataForm.DYE_COLORS, map["color"] ?: "black"),
                "has_glowing_text" to bool(map["has_glowing_text"], false),
            )
        }
        "minecraft:entity_data" -> ComponentDataFormReader.nbtCompound(value).let { map -> linkedMapOf("entity_type" to id("entity_type", requireNotNull(map["id"]) { "Entity data without id" }), "data" to map.filterKeys { it != "id" }) }
        "minecraft:pot_decorations" -> map(value).let { map -> SIDES.associateWithTo(LinkedHashMap()) { side -> map[side]?.let(::template) } }
        "minecraft:container" -> list(value).also { require(it.isEmpty()) { "Container entries" } }.map { null }
        "minecraft:bundle_contents", "minecraft:charged_projectiles" -> list(value).map(::template)
        "minecraft:banner_patterns", "minecraft:bees" -> list(value).also { require(it.isEmpty()) { "Entries in $type" } }
        "minecraft:suspicious_stew_effects" -> list(value).map { effect -> map(effect).let { linkedMapOf("type_id" to id("mob_effect", it["id"]), "duration" to ((it["duration"] as? Number)?.toInt() ?: 160)) } }
        "minecraft:potion_contents" -> if (value is String) {
            linkedMapOf("potion_id" to id("potion", value), "custom_color" to null, "custom_effects" to emptyList<Any>(), "custom_name" to null)
        } else map(value).let { map ->
            linkedMapOf(
                "potion_id" to map["potion"]?.let { id("potion", it) },
                "custom_color" to map["custom_color"]?.let(::int),
                "custom_effects" to list(map["custom_effects"] ?: emptyList<Any>()).map { potionEffect(map(it)) },
                "custom_name" to map["custom_name"]?.let(DataFormCodec::string),
            )
        }
        "minecraft:writable_book_content" -> mapOf("pages" to list(map(value)["pages"] ?: emptyList<Any>()).also { require(it.isEmpty()) { "Pages" } })
        "minecraft:fireworks" -> map(value).let { map ->
            require(list(map["explosions"] ?: emptyList<Any>()).isEmpty()) { "Explosions" }
            linkedMapOf("flight_duration" to int(map["flight_duration"] ?: 0), "explosions" to emptyList<Any>())
        }
        "minecraft:block_state" -> map(value).map { (name, state) -> linkedMapOf("name" to name, "value" to state.toString()) }
        else -> throw IllegalArgumentException("Unsupported default component $type")
    }

    private fun modifier(map: Map<String, Any?>): Map<String, Any?> {
        val display = map["display"]?.let(::map)
        return linkedMapOf(
            "attribute" to id("attribute", map["type"]),
            "id" to DataFormCodec.identifier(map["id"]),
            "amount" to DataFormCodec.double(map["amount"]),
            "operation" to index(OPERATIONS, map["operation"]),
            "slot" to index(SLOT_GROUPS, map["slot"] ?: "any"),
            "display_type" to index(DISPLAYS, display?.get("type") ?: "default"),
            "display_value" to display?.get("value")?.let { text(it) },
        )
    }

    private fun condition(value: Any?) = map(value).let { linkedMapOf("max_duration_ticks" to int(it["max_duration_ticks"]), "min_speed" to float(it["min_speed"], 0.0f), "min_relative_speed" to float(it["min_relative_speed"], 0.0f)) }

    private fun equippable(map: Map<String, Any?>) = linkedMapOf(
        "slot" to index(EQUIPMENT_SLOTS, map["slot"]),
        "equip_sound" to map["equip_sound"]?.let(::sound),
        "asset_id" to map["asset_id"]?.let(DataFormCodec::identifier),
        "camera_overlay" to map["camera_overlay"]?.let(DataFormCodec::identifier),
        "allowed_entities" to map["allowed_entities"]?.let { holderSet(it, "entity_type") },
        "dispensable" to bool(map["dispensable"], true),
        "swappable" to bool(map["swappable"], true),
        "damage_on_hurt" to bool(map["damage_on_hurt"], true),
        "equip_on_interact" to bool(map["equip_on_interact"], false),
        "can_be_sheared" to bool(map["can_be_sheared"], false),
        "shearing_sound" to map["shearing_sound"]?.let(::sound),
    )

    private fun blocksAttacks(map: Map<String, Any?>): Map<String, Any?> {
        val damage = map(map["item_damage"] ?: ITEM_DAMAGE)
        val reductions = map["damage_reductions"]?.let { list(it).map(::map) } ?: listOf(DAMAGE_REDUCTION)
        return linkedMapOf(
            "block_delay_seconds" to float(map["block_delay_seconds"], 0.0f),
            "disable_cooldown_scale" to float(map["disable_cooldown_scale"], 1.0f),
            "damage_reductions" to reductions.map {
                linkedMapOf("horizontal_blocking_angle" to float(it["horizontal_blocking_angle"], 90.0f), "type" to it["type"]?.let { type -> holderSet(type, "damage_type") }, "base" to float(it["base"]), "factor" to float(it["factor"]))
            },
            "item_damage_threshold" to float(damage["threshold"]),
            "item_damage_base" to float(damage["base"]),
            "item_damage_factor" to float(damage["factor"]),
            "bypassed_by" to map["bypassed_by"]?.let { holderSet(it, "damage_type") },
            "block_sound" to map["block_sound"]?.let(::sound),
            "disabled_sound" to map["disabled_sound"]?.let(::sound),
        )
    }

    private fun consumeEffect(map: Map<String, Any?>): Map<String, Any?> {
        val type = CONSUME_EFFECTS.indexOf(DataFormCodec.identifier(map["type"])).also { require(it >= 0) { "Unknown consume effect ${map["type"]}" } }
        val result = linkedMapOf<String, Any?>("type" to type)
        when (type) {
            0 -> {
                result["effects"] = list(map["effects"]).map { potionEffect(map(it)) }
                result["probability"] = float(map["probability"], 1.0f)
            }
            1 -> result["effects"] = holderSet(map["effects"], "mob_effect")
            3 -> {
                result["diameter"] = float(map["diameter"], 16.0f)
                result["directional_particles"] = bool(map["directional_particles"], true)
            }
            4 -> result["sound"] = sound(map["sound"])
        }
        return result
    }

    private fun potionEffect(map: Map<String, Any?>): Map<String, Any?> = linkedMapOf("type_id" to id("mob_effect", map["id"]), "details" to effectDetails(map))

    private fun effectDetails(map: Map<String, Any?>): Map<String, Any?> {
        val particles = bool(map["show_particles"], true)
        return linkedMapOf(
            "amplifier" to DataFormCodec.unsignedByte(map["amplifier"] ?: 0),
            "duration" to int(map["duration"] ?: 0),
            "ambient" to bool(map["ambient"], false),
            "show_particles" to particles,
            "show_icon" to bool(map["show_icon"], particles),
            "hidden_effect" to map["hidden_effect"]?.let { effectDetails(map(it)) },
        )
    }

    private fun template(value: Any?): ItemStackTemplate {
        val map = if (value is String) mapOf("id" to value) else map(value)
        val patch = map["components"]?.let { raw ->
            @Suppress("UNCHECKED_CAST")
            ComponentDataFormReader.patch(DataFormCodec.map(raw).mapKeys { it.key.toString() } as Map<String, Any>, this)
        } ?: ItemComponents.EMPTY
        return ItemStackTemplate(id("item", map["id"]), int(map["count"] ?: 1), patch)
    }

    /**
     * A sound event holder: a name is a reference into the session's `minecraft:sound_event`, else the built-in one, and an unknown name fails.
     * A built-in entry the session's older registry lacks becomes the inline event it equals: its name as the location, without a fixed range.
     */
    fun sound(value: Any?): Codecs.IdOr<Any?> {
        val builtin = BuiltinRegistries.find("sound_event")?.registry
        val registry = registries?.soundEvent?.takeIf { it.size > 0 } ?: builtin
        if (value is String) {
            val name = SoundEvents.identifier(value)
            if (registry == null && keepNames) return Codecs.IdOr(-1, name)
            if (registry != null && registry !== builtin && registry.getId(ResourceLocation.of(name)) < 0 && builtin != null && builtin.getId(ResourceLocation.of(name)) >= 0) {
                return Codecs.IdOr(-1, linkedMapOf("sound_name" to name, "fixed_range" to null))
            }
        }
        val sound = SoundEvents.of(value, registry)
        return Codecs.IdOr(sound.id, sound.value)
    }

    private fun holderSet(value: Any?, registry: String): Codecs.IdSet {
        requireRegistryContext(registry)
        return when {
            value is String && value.startsWith("#") -> {
                val name = ResourceLocation.of(value.substring(1))
                val type = if (registry.contains(':')) ResourceLocation.of(registry) else minecraft(registry)
                if (keepNames) DataFormCodec.tag(registry, name.toString()) else DataFormCodec.reference(registry, "#$name")
                onTag?.invoke(type, name)
                Codecs.IdSet(name.toString(), null, tags?.tag(type, name))
            }
            value is String -> Codecs.IdSet(null, intArrayOf(id(registry, value)))
            else -> Codecs.IdSet(null, list(value).map { id(registry, it) }.toIntArray())
        }
    }

    private fun resolvable(value: Any?, float: Boolean): Any = when (value) {
        is String -> ResourceLocation.of(value).toString()
        else -> if (float) float(value) else int(value)
    }

    /** The index of the enum name [value] in [names]; with [aliases], also of that name in the default namespace. */
    fun index(names: List<String>, value: Any?): Int = names.indexOf(enumName(value)).also { require(it >= 0) { "Unknown value $value" } }

    /** [value] as an enum name; with [aliases], a name in the default namespace is its bare name. */
    fun enumName(value: Any?): String = value.toString().let { if (aliases) it.removePrefix("minecraft:") else it }

    /** The id of [name] in [registry], -1 when it has none; with [keepNames] and registries, a received name that does not resolve fails. */
    fun id(registry: String, name: Any?): Int = known(lookup(registry, name), registry, name)

    private fun lookup(registry: String, name: Any?): Int {
        val entry = ResourceLocation.of(DataFormCodec.string(name))
        DataFormCodec.reference(registry, entry.toString())
        return if (registries == null) builtin(registry, entry) else session(registries, registry, entry)
    }

    private fun known(id: Int, registry: String, name: Any?) = id.also { require(it >= 0 || !keepNames || registries == null) { "Unknown $registry: $name" } }

    /** The id of [name], or with [keepNames] its canonical name when no session or built-in registry [registry] exists to resolve it. */
    fun ref(registry: String, name: Any?): Any {
        requireRegistryContext(registry)
        val id = lookup(registry, name)
        val unresolvable = registry != "item" && registry != "block" && BuiltinRegistries.find(registry)?.registry == null && registries?.synced?.get(minecraft(registry)) == null
        return if (id < 0 && keepNames && unresolvable) ResourceLocation.of(DataFormCodec.string(name)).toString() else known(id, registry, name)
    }

    /** A holder by name: its id, or the kept name as the holder value. */
    fun holder(registry: String, name: Any?): Codecs.IdOr<Any?> = ref(registry, name).let { if (it is Int) Codecs.IdOr(it, null) else Codecs.IdOr(-1, it) }

    private fun builtin(registry: String, entry: ResourceLocation): Int = when (registry) {
        "item" -> ItemDefaultsTable[entry]?.id ?: -1
        "block" -> BlockStateTable[entry]?.id ?: -1
        else -> BuiltinRegistries.find(registry)?.registry?.getId(entry) ?: -1
    }

    @Suppress("UNCHECKED_CAST")
    private fun session(registries: Registries, registry: String, entry: ResourceLocation): Int {
        val name = minecraft(registry)
        if (name in SyncedRegistries) return registries.synced[name]?.indexOfFirst { it.first == entry } ?: -1
        return when (val found = if (registry == "attribute") registries.attribute else registries[name]) {
            is ResourceLocationRegistry -> found.getId(entry)
            is Registry<*> -> (found as Registry<Any>)[entry]?.let { found.getId(it) } ?: -1
            else -> -1
        }
    }

    private companion object {
        val RARITIES = listOf("common", "uncommon", "rare", "epic")
        val SWING_TYPES = listOf("none", "whack", "stab")
        val OPERATIONS = listOf("add_value", "add_multiplied_base", "add_multiplied_total")
        val SLOT_GROUPS = listOf("any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body", "saddle")
        val EQUIPMENT_SLOTS = listOf("mainhand", "feet", "legs", "chest", "head", "offhand", "body", "saddle")
        val DISPLAYS = listOf("default", "hidden", "override")
        val CONSUME_EFFECTS = listOf("apply_effects", "remove_effects", "clear_all_effects", "teleport_randomly", "play_sound").map { "minecraft:$it" }
        val DAMAGE_REDUCTION = mapOf("base" to 0.0f, "factor" to 1.0f)
        val ITEM_DAMAGE = mapOf("threshold" to 1.0f, "base" to 0.0f, "factor" to 1.0f)
        val SIDES = listOf("back", "left", "right", "front")
        val RANGE = linkedMapOf("min_reach" to 0.0f, "max_reach" to 3.0f, "min_creative_reach" to 0.0f, "max_creative_reach" to 5.0f, "hitbox_margin" to 0.3f, "mob_factor" to 1.0f)
        val SYNCED_IDS = mapOf(
            "minecraft:block_transformer" to "block_transformer", "minecraft:damage_type" to "damage_type", "minecraft:provides_pottery_pattern" to "decorated_pot_pattern",
            "minecraft:chicken/variant" to "chicken_variant", "minecraft:jukebox_playable" to "jukebox_song", "minecraft:instrument" to "instrument", "minecraft:provides_trim_material" to "trim_material",
        )

        @Suppress("UNCHECKED_CAST")
        fun map(value: Any?) = DataFormCodec.map(value) as Map<String, Any?>

        fun list(value: Any?): List<Any?> = DataFormCodec.list(value)

        fun int(value: Any?) = DataFormCodec.int(value)

        fun float(value: Any?) = DataFormCodec.float(value)

        fun float(value: Any?, default: Float) = value?.let(DataFormCodec::float) ?: default

        fun bool(value: Any?, default: Boolean) = when (value) {
            null -> default
            is Boolean -> value
            is Number -> value.toDouble() != 0.0
            else -> throw IllegalArgumentException("Expected a boolean: $value")
        }
    }
}
