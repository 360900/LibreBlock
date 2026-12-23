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


package org.libreblock.commands.arguments

import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.container.stack.DefaultComponentReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.data.world.environment.AttributeKind
import org.libreblock.data.world.environment.EnvironmentAttribute
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.bool
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.float
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.identifier
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.int
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.list
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.map
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.string
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.codec.TextDataForm
import org.libreblock.util.json.Jackson
import org.libreblock.util.nbt.ItemNbt

private typealias Codec = (Any?) -> Any?

/**
 * The inline data forms of the command and loot registries. A value is read into its canonical data form, only to
 * decide whether it is valid; nothing is evaluated. References are looked up in the parse getters of [registries].
 */
class InlineRegistryValues(private val registries: CommandRegistryView) {
    private class Field(val key: String, val required: Boolean, val default: Any?, val read: Codec)

    private fun req(key: String, read: Codec) = Field(key, true, null, read)
    private fun opt(key: String, read: Codec) = Field(key, false, null, read)
    private fun def(key: String, default: Any, read: Codec) = Field(key, false, default, read)

    private fun fields(value: Any?, vararg fields: Field): LinkedHashMap<String, Any?> {
        val map = map(value)
        val out = LinkedHashMap<String, Any?>()
        for (field in fields) {
            val raw = map[field.key]
            if (raw == null) {
                require(!field.required) { "Missing ${field.key}" }
                continue
            }
            val read = field.read(raw)
            if (field.default == null || read != field.default) out[field.key] = read
        }
        return out
    }

    private fun typed(type: String, value: Any?, vararg fields: Field): Map<String, Any?> = linkedMapOf<String, Any?>("type" to "minecraft:$type").also { it += fields(value, *fields) }
    private fun type(value: Any?): String = identifier(map(value)["type"] ?: fail("Missing type")).removePrefix("minecraft:")

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)
    private fun long(value: Any?): Long = (value as? Number ?: fail("Expected a number: $value")).toLong()
    private fun min(min: Int): Codec = { value -> int(value).also { require(it >= min) { "Value $it below $min" } } }
    private fun name(vararg names: String): Codec = { value -> string(value).also { require(it in names) { "Unknown name $it" } } }
    private fun each(read: Codec): Codec = each(read, Int.MAX_VALUE)
    private fun each(read: Codec, max: Int): Codec = { value -> list(value).also { require(it.size <= max) { "List of ${it.size} longer than $max" } }.map(read) }
    private fun nonEmpty(read: Codec): Codec = { value -> list(value).also { require(it.isNotEmpty()) { "Empty list" } }.map(read) }
    private fun limited(max: Int): Codec = { value -> string(value).also { require(it.length <= max) { "String longer than $max" } } }

    private fun keyed(key: Codec, value: Codec): Codec = { raw ->
        map(raw).entries.associateTo(LinkedHashMap<Any?, Any?>()) { key(it.key.toString()) to value(it.value) }
    }

    private inline fun first(read: () -> Any?, fallback: () -> Any?): Any? = try {
        read()
    } catch (error: Exception) {
        try {
            fallback()
        } catch (_: Exception) {
            throw error
        }
    }

    private fun reference(registry: String): Codec = { value ->
        val id = identifier(value)
        require(registries.hasElementInParseGetters(minecraft(registry), ResourceLocation.of(id))) { "Unknown registry key in minecraft:$registry: $id" }
        id
    }

    private fun holder(registry: String, inline: Codec): Codec {
        val reference = reference(registry)
        return { value -> if (value is String && isIdentifier(value)) reference(value) else inline(value) }
    }

    private fun isIdentifier(value: String) = try {
        identifier(value)
        true
    } catch (_: IllegalArgumentException) {
        false
    }

    /** A tag, a list or one bare element. */
    private fun holders(registry: String, element: Codec): Codec = { value ->
        when {
            value is String && value.startsWith("#") -> {
                val id = identifier(value.substring(1))
                require(registries.hasTagInParseGetters(minecraft(registry), ResourceLocation.of(id))) { "Unknown tag in minecraft:$registry: $id" }
                "#$id"
            }

            value is List<*> || value is ByteArray || value is IntArray || value is LongArray -> list(value).map(element).let { it.singleOrNull() ?: it }
            else -> element(value)
        }
    }

    private fun ids(registry: String): Codec = holders(registry, reference(registry))

    private val entity = name("this", "attacker", "direct_attacker", "attacking_player", "target_entity", "interacting_entity")
    private val blockOrEntity: Codec = { if (it == BLOCK_ENTITY) it else entity(it) }
    private val containerComponent: Codec = { value -> identifier(value).also { require(it in CONTAINERS) { "Not a container component: $it" } } }
    private val component: Codec = { DataFormCodec.componentId(string(it)) }
    private val path: Codec = { value ->
        val reader = BrigadierReader(string(value))
        try {
            NbtPathParser.parse(reader)
        } catch (error: CommandSyntaxError) {
            throw IllegalArgumentException("Invalid NBT path $value", error)
        }
        require(!reader.canRead()) { "Invalid NBT path $value" }
        value
    }
    private val scoreName: Codec = { value ->
        if (value is String) entity(value) else when (val type = type(value)) {
            "context" -> typed(type, value, req("target", entity))
            "fixed" -> typed(type, value, req("name", ::string))
            else -> fail("Unknown score name type $type")
        }
    }
    private val nbtSource: Codec = { value ->
        if (value is String) blockOrEntity(value) else when (val type = type(value)) {
            "context" -> typed(type, value, req("target", blockOrEntity))
            "storage" -> typed(type, value, req("source", ::identifier))
            else -> fail("Unknown NBT source type $type")
        }
    }
    private val levelValue: Codec = { SyncedSchemas.levelBased(it); it }
    private val compound: Codec = { ItemNbt.normalize(if (it is String) ItemNbt.predicateCompound(it) else map(it)) }
    private val text: Codec = { TextDataForm.read(it) }
    private val intBounds: Codec = { DataFormCodec.bounds(it, ::int) }
    private val doubleBounds: Codec = { DataFormCodec.bounds(it, DataFormCodec::double) }

    private fun range(provider: Codec): Codec = { fields(it, opt("min", provider), opt("max", provider)) }
    private fun test(provider: Codec): Codec = { value -> first({ provider(value) }, { range(provider)(value) }) }

    private fun operation(value: Any?, max: Int): Map<String, Any?> {
        val size: Codec = { raw -> min(0)(raw).also { require(it as Int <= max) { "Size $it above $max" } } }
        return when (val mode = string(map(value)["mode"] ?: fail("Missing mode"))) {
            "replace_all", "append" -> linkedMapOf("mode" to mode)
            "replace_section" -> linkedMapOf<String, Any?>("mode" to mode).also { it += fields(value, def("offset", 0, min(0)), opt("size", size)) }
            "insert" -> linkedMapOf<String, Any?>("mode" to mode).also { it += fields(value, def("offset", 0, min(0))) }
            else -> fail("Unknown list operation $mode")
        }
    }

    private fun operated(read: Codec, max: Int = Int.MAX_VALUE): Codec = { fields(it, req("values", each(read, max))) + operation(it, max) }

    private fun filterable(read: Codec): Codec = { value ->
        if (value is Map<*, *> && "raw" in value) first({ fields(value, req("raw", read), opt("filtered", read)) }, { linkedMapOf("raw" to read(value)) }) else linkedMapOf("raw" to read(value))
    }

    private fun attribute(value: Any?): EnvironmentAttribute<*> = EnvironmentAttributes[ResourceLocation.of(identifier(value))] ?: fail("Unknown environment attribute $value")

    // Predicates of protocol/item-components, Data form rules
    private val itemPredicate: Codec = { value ->
        val references = ComponentReferences(registries)
        checked { references.itemPredicate(value) }
        map(value)["items"]?.let(ids("item"))
        DataFormCodec.itemPredicate(value, null, aliases = true)
    }

    private fun blockPredicate(value: Any?): Map<String, Any?> {
        checked { ComponentReferences(registries).blockPredicate(value) }
        map(value)["blocks"]?.let(ids("block"))
        val predicate = listOf(map(value))
        val read = ComponentDataFormReader.read(CAN_BREAK, predicate, DefaultComponentReader(null, keepNames = true, aliases = true))
        ComponentDataForm.of(CAN_BREAK, read, null)
        return BLOCK_PREDICATE.mapNotNull { key -> map(value)[key]?.let { key to it } }.toMap(LinkedHashMap())
    }

    private fun checked(action: () -> Unit) = try {
        action()
    } catch (error: ComponentReferences.Invalid) {
        throw IllegalArgumentException(error.message, error)
    }

    private fun provider(float: Boolean): Codec = holder(if (float) "context_float_provider" else "context_int_provider") { number(it, float) }

    private val intProvider: Codec = provider(false)
    private val floatProvider: Codec = provider(true)

    private fun number(value: Any?, float: Boolean): Any? {
        val constant: Codec = if (float) ::float else ::int
        if (value !is Map<*, *>) return constant(value)
        val number = if (float) floatProvider else intProvider
        val zero: Any = if (float) 0.0f else 0
        val registry = if (float) "context_float_provider" else "context_int_provider"
        val type = type(value)
        return when {
            type == "abs" || type == "negate" || float && type in FLOAT_FUNCTIONS -> typed(type, value, req("input", number))
            type == "from_float" && !float -> typed(type, value, req("input", floatProvider))
            type == "from_int" && float -> typed(type, value, req("input", intProvider))
            type in REDUCTIONS || type == "length" && float -> typed(type, value, req("inputs", holders(registry, number)))
            type == "sub" || type == "div" || type == "mod" || !float && (type == "floor_div" || type == "floor_mod") -> typed(type, value, req("left", number), req("right", number))
            type == "pow" -> typed(type, value, req("base", number), req("exponent", number))
            type == "binomial" && !float -> typed(type, value, req("n", number), req("p", floatProvider))
            type == "conditional" -> typed(type, value, req("condition", predicate), req("on_true", number), def("on_false", zero, number))
            type == "constant" -> constant(value["value"] ?: fail("Missing value"))
            type == "enchantment_level" && float -> typed(type, value, req("amount", levelValue))
            // No attribute has the integer type, the only one that converts to an int.
            type == "environment_attribute" -> typed(type, value, req("attribute") { raw ->
                val attribute = attribute(raw)
                require(float && (attribute.kind is AttributeKind.FloatKind || attribute.kind === AttributeKind.Angle)) { "Attribute ${attribute.identifier} is not a number here" }
                attribute.identifier.toString()
            })

            type == "number_dispatcher" -> typed(type, value, req("cases", each { fields(it, req("condition", predicate), req("value", number)) }), def("default", zero, number))
            type == "score" && !float -> typed(type, value, req("target", scoreName), req("score", ::string), def("fallback", zero, number))
            type == "storage" -> typed(type, value, req("storage", ::identifier), req("path", path), def("fallback", zero, number))
            type == "uniform" -> typed(type, value, req("min", number), req("max", number))
            type == "weighted_list" -> typed(type, value, req("distribution") { raw ->
                val entries = list(raw).map { fields(it, req("data", number), req("weight", min(0))) }
                require(entries.sumOf { (it["weight"] as Int).toLong() } in 1L..Int.MAX_VALUE) { "Total weight outside 1..${Int.MAX_VALUE}" }
                entries
            })

            else -> fail("Unknown $registry type $type")
        }
    }

    private val fluidPredicate: Codec = { value -> fields(value, opt("fluids", ids("fluid")), opt("state") { blockPredicate(mapOf("state" to it))["state"] }) }
    private val locationPredicate: Codec = { value ->
        fields(
            value,
            opt("position") { fields(it, opt("x", doubleBounds), opt("y", doubleBounds), opt("z", doubleBounds)) },
            opt("biomes", ids("worldgen/biome")), opt("structures", ids("worldgen/structure")), opt("dimension", ::identifier), opt("smokey", ::bool),
            opt("light") { fields(it, opt("light", intBounds)) },
            opt("block", ::blockPredicate), opt("fluid", fluidPredicate), opt("can_see_sky", ::bool),
        )
    }
    private val damagePredicate: Codec = { value ->
        fields(
            value,
            def("tags", emptyList<Any>(), each { fields(it, req("id", ids("damage_type")), req("expected", ::bool)) }),
            opt("direct_entity", ::entityPredicate), opt("source_entity", ::entityPredicate), opt("is_direct", ::bool),
        )
    }

    private fun flags(vararg keys: String): Codec = { value -> fields(value, *keys.map { opt(it, ::bool) }.toTypedArray()) }
    private fun bounds(vararg keys: String): Codec = { value -> fields(value, *keys.map { opt(it, doubleBounds) }.toTypedArray()) }

    /** An unknown key fails. */
    private fun entityPredicate(value: Any?): Map<String, Any?> = map(value).entries.associateTo(LinkedHashMap()) { (key, raw) ->
        val id = identifier(key.toString())
        val read = when (id.removePrefix("minecraft:")) {
            "entity_type" -> ids("entity_type")(raw)
            "location", "stepping_on", "movement_affected_by" -> locationPredicate(raw)
            "distance" -> bounds("x", "y", "z", "horizontal", "absolute")(raw)
            "movement" -> bounds("x", "y", "z", "speed", "horizontal_speed", "vertical_speed", "fall_distance")(raw)
            "effects" -> keyed(reference("mob_effect")) { fields(it, opt("amplifier", intBounds), opt("duration", intBounds), opt("ambient", ::bool), opt("visible", ::bool)) }(raw)
            "nbt" -> compound(raw)
            "flags" -> flags("is_on_ground", "is_on_fire", "is_sneaking", "is_sprinting", "is_swimming", "is_flying", "is_baby", "is_in_water", "is_fall_flying")(raw)
            "equipment" -> fields(raw, *EQUIPMENT.map { opt(it, itemPredicate) }.toTypedArray())
            "periodic_tick" -> min(1)(raw)
            "vehicle", "passenger", "targeted_entity" -> entityPredicate(raw)
            "team" -> string(raw)
            "slots" -> keyed(slots, itemPredicate)(raw)
            "components" -> (itemPredicate(mapOf("components" to raw)) as Map<*, *>)["components"]
            "predicates" -> (itemPredicate(mapOf("predicates" to raw)) as Map<*, *>)["predicates"]
            "entity_tags" -> each(::string).let { fields(raw, opt("any_of", it), opt("all_of", it), opt("none_of", it)) }
            "type_specific/lightning" -> fields(raw, opt("blocks_set_on_fire", intBounds), opt("entity_struck", ::entityPredicate))
            "type_specific/fishing_hook" -> fields(raw, opt("in_open_water", ::bool))
            "type_specific/player" -> playerPredicate(raw)
            "type_specific/cube_mob" -> fields(raw, opt("size", intBounds))
            "type_specific/raider" -> fields(raw, def("has_raid", false, ::bool), def("is_captain", false, ::bool))
            "type_specific/sheep" -> fields(raw, opt("sheared", ::bool))
            else -> fail("Unknown entity predicate $id")
        }
        id to read
    }

    private fun playerPredicate(value: Any?) = fields(
        value,
        opt("level", intBounds),
        opt("food") { fields(it, opt("level", intBounds), opt("saturation", doubleBounds)) },
        opt("gamemode", each(name("survival", "creative", "adventure", "spectator"))),
        opt("stats", each(::stat)),
        opt("recipes", keyed(::identifier, ::bool)),
        opt("advancements", keyed(::identifier) { if (it is Map<*, *>) keyed(::string, ::bool)(it) else bool(it) }),
        opt("looking_at", ::entityPredicate),
        opt("input", flags("forward", "backward", "left", "right", "jump", "sneak", "sprint")),
    )

    private fun stat(value: Any?): Any = fields(value, req("type", ::identifier), req("stat", ::identifier), opt("value", intBounds)).also {
        val type = ResourceLocation.of(it["type"] as String)
        require(type in registries.statTypes()) { "Unknown stat type $type" }
        val values = registries.statTypeValues(type)
        require(values == null || ResourceLocation.of(it["stat"] as String) in values) { "Unknown $type stat ${it["stat"]}" }
    }

    private val slots: Codec = { value -> string(value).also { require(it in ItemSlotTable.ALL_SLOTS) { "Unknown slot range $it" } } }

    /** A typed map, or else a group in its holder set form, whose elements are ids or typed maps. */
    private val slotSource: Codec = holder("slot_source", ::inlineSlotSource)
    private val slotSources = holders("slot_source", holder("slot_source", ::typedSlotSource))

    private fun inlineSlotSource(value: Any?): Any? = if (value is Map<*, *>) typedSlotSource(value) else slotSources(value)

    private fun typedSlotSource(value: Any?): Any? = when (val type = type(value)) {
        "group" -> slotSources(map(value)["terms"] ?: fail("Missing terms"))
        "filtered" -> typed(type, value, req("slot_source", slotSource), req("item_filter", itemPredicate))
        "limit_slots" -> typed(type, value, req("slot_source", slotSource), req("limit", min(1)))
        "contents" -> typed(type, value, req("slot_source", slotSource), req("component", containerComponent))
        "slot_range" -> typed(type, value, def("source", CONTAINER) { if (it == CONTAINER) it else blockOrEntity(it) }, req("slots", slots))
        "empty" -> typed(type, value)
        else -> fail("Unknown slot source type $type")
    }

    /** No bare form. */
    private val predicate: Codec = holder("predicate", ::inlinePredicate)

    private fun inlinePredicate(value: Any?): Any = when (val type = type(value)) {
        "inverted" -> typed(type, value, req("term", predicate))
        "any_of", "all_of" -> typed(type, value, req("terms", holders("predicate", predicate)))
        "random_chance" -> typed(type, value, req("chance", floatProvider))
        "random_chance_with_enchanted_bonus" -> typed(
            type, value,
            req("unenchanted_chance") { raw -> float(raw).also { require(it in 0.0f..1.0f) { "Chance $it outside 0..1" } } },
            req("enchanted_chance", levelValue), req("enchantment", reference("enchantment")),
        )

        "entity_properties" -> typed(type, value, opt("predicate", ::entityPredicate), req("entity", entity))
        "entity_scores" -> typed(type, value, req("scores", keyed(::string, test(intProvider))), req("entity", entity))
        "match_block" -> linkedMapOf<String, Any?>("type" to "minecraft:$type").also { it += blockPredicate(value) }
        "match_tool" -> typed(type, value, opt("predicate", itemPredicate))
        "table_bonus" -> typed(type, value, req("enchantment", reference("enchantment")), req("chances", nonEmpty(::float)))
        "damage_source_properties" -> typed(type, value, opt("predicate", damagePredicate))
        "location_check" -> typed(type, value, opt("predicate", locationPredicate), def("offsetX", 0, ::int), def("offsetY", 0, ::int), def("offsetZ", 0, ::int))
        "weather_check" -> typed(type, value, opt("raining", ::bool), opt("thundering", ::bool))
        "time_check" -> typed(type, value, req("clock", reference("world_clock")), opt("period", ::long), req("value", test(intProvider)))
        "int_value_check" -> typed(type, value, req("value", intProvider), req("test", test(intProvider)))
        "float_value_check" -> typed(type, value, req("value", floatProvider), req("test", test(floatProvider)))
        "enchantment_active_check" -> typed(type, value, req("active", ::bool))
        "environment_attribute_check" -> {
            val attribute = attribute(map(value)["attribute"])
            linkedMapOf("type" to "minecraft:$type", "attribute" to attribute.identifier.toString(), "value" to map(value)["value"].also { raw ->
                val parsed = attribute.kind.parse(raw)
                require(parsed != null && attribute.kind.valid(parsed)) { "Invalid value $raw for ${attribute.identifier}" }
            })
        }

        "killed_by_player", "survives_explosion" -> typed(type, value)
        else -> fail("Unknown loot predicate type $type")
    }

    /** A typed map, or else a sequence without condition in its holder set form. */
    private val modifier: Codec = holder("item_modifier", ::inlineModifier)
    private val modifiers = holders("item_modifier", holder("item_modifier", ::typedModifier))

    private fun inlineModifier(value: Any?): Any? = if (value is Map<*, *>) typedModifier(value) else modifiers(value)

    private fun typedModifier(value: Any?): Any? {
        val type = type(value)
        if (type == "sequence" && map(value)["condition"] == null) return modifiers(map(value)["functions"] ?: fail("Missing functions"))
        val out = LinkedHashMap(typed(type, value, *modifierFields(type)))
        when (type) {
            "apply_bonus" -> bonus(out["formula"] as String, map(value)["parameters"] ?: emptyMap<String, Any>()).takeIf { it.isNotEmpty() }?.let { out["parameters"] = it }
            "set_lore" -> out += operation(value, LORE)
            "set_written_book_pages" -> out += operation(value, Int.MAX_VALUE)
            "set_writable_book_pages" -> out += operation(value, WRITABLE_PAGES)
        }
        out += fields(value, opt("condition", predicate))
        return out
    }

    private fun bonus(formula: String, parameters: Any): Map<String, Any?> = when (formula) {
        "minecraft:binomial_with_bonus_count" -> fields(parameters, req("extra", ::int), req("probability", ::float))
        "minecraft:uniform_bonus_count" -> fields(parameters, req("bonusMultiplier", ::int))
        "minecraft:ore_drops" -> fields(parameters)
        else -> fail("Unknown bonus formula $formula")
    }

    private fun modifierFields(type: String): Array<Field> = when (type) {
        "sequence" -> arrayOf(req("functions", modifiers))
        "filtered" -> arrayOf(req("item_filter", itemPredicate), opt("on_pass", modifier), opt("on_fail", modifier))
        "set_count" -> arrayOf(req("count", intProvider), def("add", false, ::bool))
        "limit_count" -> arrayOf(req("limit", range(intProvider)))
        "set_item" -> arrayOf(req("item", solidItem))
        "set_components" -> arrayOf(req("components") {
            checked { ComponentReferences(registries).patch(it) }
            DataFormCodec.patch(it, aliases = true)
        })

        "set_custom_data" -> arrayOf(req("tag", compound))
        "set_damage" -> arrayOf(req("damage", floatProvider), def("add", false, ::bool))
        "furnace_smelt" -> arrayOf(def("use_input_count", true, ::bool))
        "enchant_with_levels" -> arrayOf(req("levels", intProvider), opt("options", ids("enchantment")), def("include_additional_cost_component", false, ::bool))
        "enchant_randomly" -> arrayOf(opt("options", ids("enchantment")), def("only_compatible", true, ::bool), def("include_additional_cost_component", false, ::bool))
        "set_enchantments" -> arrayOf(def("enchantments", emptyMap<Any, Any>(), keyed(reference("enchantment"), intProvider)), def("add", false, ::bool))
        "enchanted_count_increase" -> arrayOf(req("enchantment", reference("enchantment")), req("count", floatProvider), def("limit", 0, ::int))
        "apply_bonus" -> arrayOf(req("enchantment", reference("enchantment")), req("formula", ::identifier))
        "set_attributes" -> arrayOf(
            req("modifiers", each {
                fields(
                    it, req("id", ::identifier), req("attribute", reference("attribute")), req("operation", name(*SyncedSchemas.OPERATIONS.toTypedArray())), req("amount", floatProvider),
                    req("slot") { slot -> if (slot is List<*>) nonEmpty(slotGroup)(slot) else slotGroup(slot) },
                )
            }),
            def("replace", true, ::bool),
        )

        "set_name" -> arrayOf(opt("name", text), opt("entity", entity), def("target", "custom_name", name("custom_name", "item_name")))
        "set_lore" -> arrayOf(req("lore", each(text, LORE)), opt("entity", entity))
        "copy_name" -> arrayOf(req("source", blockOrEntity))
        "copy_components" -> arrayOf(req("source") { if (it == "tool") it else blockOrEntity(it) }, opt("include", each(component)), opt("exclude", each(component)))
        "copy_custom_data" -> arrayOf(req("source", nbtSource), req("ops", each { fields(it, req("source", path), req("target", path), req("op", name("replace", "append", "merge"))) }))
        "copy_state" -> arrayOf(req("block", reference("block")), req("properties", each(::string)))
        "set_contents" -> arrayOf(req("component", containerComponent), req("entries", each(::entry)))
        "modify_contents" -> arrayOf(req("component", containerComponent), req("modifier", modifier))
        "set_loot_table" -> arrayOf(req("loot_table_id", ::identifier), def("seed", 0L, ::long))
        "exploration_map" -> arrayOf(
            req("destination", ids("worldgen/structure")), def("decoration", "minecraft:mansion", reference("map_decoration_type")),
            def("zoom", 2.toByte()) { int(it).toByte() }, def("search_radius", 50, ::int), def("skip_existing_chunks", true, ::bool),
        )

        "fill_player_head" -> arrayOf(req("entity", entity))
        "set_stew_effect" -> arrayOf(def("effects", emptyList<Any>()) { raw ->
            list(raw).map { fields(it, req("type", reference("mob_effect")), req("duration", intProvider)) }.also { effects ->
                require(effects.distinctBy { it["type"] }.size == effects.size) { "Repeated stew effect" }
            }
        })

        "set_potion" -> arrayOf(req("id", reference("potion")))
        "set_random_potion" -> arrayOf(opt("options", ids("potion")))
        "set_random_dyes" -> arrayOf(req("number_of_dyes", intProvider))
        "set_instrument" -> arrayOf(req("options", ids("instrument")))
        "set_banner_pattern" -> arrayOf(req("patterns") { patch(BANNER_PATTERNS, it) }, req("append", ::bool))
        "set_fireworks" -> arrayOf(opt("explosions", operated({ patch(FIREWORK_EXPLOSION, it) }, EXPLOSIONS)), opt("flight_duration", DataFormCodec::unsignedByte))
        "set_firework_explosion" -> arrayOf(
            opt("shape", name(*ItemComponentCodecs.FIREWORK_SHAPES.toTypedArray())), opt("colors", each(::int)), opt("fade_colors", each(::int)),
            opt("trail", ::bool), opt("twinkle", ::bool),
        )

        "set_book_cover" -> arrayOf(
            opt("title", filterable(limited(ItemComponentCodecs.BOOK_TITLE_LIMIT))), opt("author", ::string),
            opt("generation") { raw -> int(raw).also { require(it in 0..3) { "Generation $it outside 0..3" } } },
        )

        "set_written_book_pages" -> arrayOf(req("pages", each(filterable { raw -> text(raw).also { require(Jackson.MAPPER.writeValueAsString(it).length <= PAGE_JSON) { "Book page JSON too long" } } })))
        "set_writable_book_pages" -> arrayOf(req("pages", each(filterable(limited(ItemComponentCodecs.BOOK_PAGE_LIMIT)), WRITABLE_PAGES)))
        "toggle_tooltips" -> arrayOf(req("toggles", keyed(component, ::bool)))
        "set_ominous_bottle_amplifier" -> arrayOf(req("amplifier", intProvider))
        "set_custom_model_data" -> arrayOf(
            opt("floats", operated(floatProvider)), opt("flags", operated(::bool)), opt("strings", operated(::string)),
            opt("colors", operated({ if (it is List<*>) TextDataForm.color(it) else intProvider(it) })),
        )

        "explosion_decay", "discard" -> emptyArray()
        else -> fail("Unknown loot modifier type $type")
    }

    private val item = reference("item")
    private val solidItem: Codec = { value -> item(value).also { require(it != AIR) { "Item is air" } } }
    private val slotGroup = name(*SyncedSchemas.SLOTS.toTypedArray())

    /** The canonical value of the item component [type]. */
    private fun patch(type: String, value: Any?): Any? {
        checked { ComponentReferences(registries).component(ResourceLocation.of(type), value ?: fail("Missing $type")) }
        return DataFormCodec.patch(mapOf(type to value), aliases = true)[type]
    }

    private fun table(value: Any?): Any = fields(
        value,
        def("type", GENERIC) { raw ->
            val id = (raw as? String)?.takeIf(::isIdentifier)?.let(::identifier) ?: GENERIC
            if (registries.hasElementInParseGetters(minecraft("context_key_set"), ResourceLocation.of(id))) id else GENERIC
        },
        opt("random_sequence", ::identifier), def("pools", emptyList<Any>(), each(::pool)), opt("modifier", modifier),
    )

    private fun pool(value: Any?): Any = fields(value, req("rolls", intProvider), def("bonus_rolls", 0.0f, floatProvider), req("entries", each(::entry)), opt("condition", predicate), opt("modifier", modifier))

    private fun entry(value: Any?): Any {
        val type = type(value)
        val own = when (type) {
            "item" -> arrayOf(req("name", solidItem))
            "tag" -> arrayOf(req("items", ids("item")), def("expand", false, ::bool))
            "loot_table" -> arrayOf(req("value", holders("loot_table", holder("loot_table", ::table))), def("expand", false, ::bool))
            "dynamic" -> arrayOf(req("name", ::identifier))
            "slots" -> arrayOf(req("slot_source", slotSource))
            "empty" -> emptyArray()
            "alternatives", "sequence", "group" -> arrayOf(def("children", emptyList<Any>(), each(::entry)))
            else -> fail("Unknown loot entry type $type")
        }
        val weight = if (type == "alternatives" || type == "sequence" || type == "group") emptyArray() else arrayOf(def("weight", 1, ::int), def("quality", 0, ::int))
        return typed(type, value, *own, *weight, opt("condition", predicate), opt("modifier", modifier))
    }

    /** The canonical data form of the inline [value] of [registry]; fails when it is not one. */
    fun decode(registry: ResourceLocation, value: Any): Any? {
        ItemComponentSnbtValidator.ensureAssets()
        val plain = ItemNbt.normalize(value)
        return when (registry.path) {
            "context_int_provider" -> number(plain, false)
            "context_float_provider" -> number(plain, true)
            "slot_source" -> inlineSlotSource(plain)
            "predicate" -> inlinePredicate(plain)
            "item_modifier" -> inlineModifier(plain)
            "loot_table" -> table(plain)
            // The fields of an inline feature are not specified.
            "worldgen/configured_feature" -> map(plain).also { type(it) }
            else -> plain
        }
    }

    companion object {
        private const val BLOCK_ENTITY = "block_entity"
        private const val CONTAINER = "container"
        private const val GENERIC = "minecraft:generic"
        private const val AIR = "minecraft:air"
        private const val BANNER_PATTERNS = "minecraft:banner_patterns"
        private const val FIREWORK_EXPLOSION = "minecraft:firework_explosion"
        private const val LORE = 256
        private const val EXPLOSIONS = 256
        private const val WRITABLE_PAGES = 100
        private const val PAGE_JSON = 32767
        private val CAN_BREAK = minecraft("can_break")
        private val BLOCK_PREDICATE = listOf("blocks", "state", "nbt", "components", "predicates")
        private val CONTAINERS = setOf("minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles")
        private val EQUIPMENT = listOf("head", "chest", "legs", "feet", "body", "saddle", "mainhand", "offhand")
        private val FLOAT_FUNCTIONS = setOf("ceil", "floor", "round", "truncate", "sin", "cos", "sqrt")
        private val REDUCTIONS = setOf("avg", "max", "min", "mul", "add")
    }
}
