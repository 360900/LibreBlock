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

package org.libreblock.data.container.creative

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.stack.DefaultComponentReader
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.codec.TextDataForm
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.json.Jackson
import org.libreblock.util.nbt.ItemNbt
import org.libreblock.util.nbt.Snbt

/** Reads a component patch in data form (protocol/item-components) into network values; unsupported types fail. */
object ComponentDataFormReader {
    class UnsupportedComponent(type: ResourceLocation) : IllegalArgumentException("Unsupported component $type")

    private val RARITIES = listOf("common", "uncommon", "rare", "epic")
    private val INTS = setOf("max_stack_size", "max_damage", "damage", "repair_cost", "ominous_bottle_amplifier", "map_id")
    private val UNITS = setOf("unbreakable", "glider", "intangible_projectile", "waxed")
    /** Without registries, names that nothing resolves are kept, as in [DataFormCodec.patch]. */
    fun patch(nbt: Map<String, Any>, registries: Registries?): ItemComponents = patch(nbt, DefaultComponentReader(registries, keepNames = true))

    private object Removed

    internal fun patch(nbt: Map<String, Any>, reader: DefaultComponentReader): ItemComponents {
        val entries = LinkedHashMap<ResourceLocation, Any?>()
        for ((key, value) in nbt) {
            val removal = key.startsWith("!")
            val type = (if (removal) key.substring(1) else key).toResourceLocation()
            if (!ComponentDataForm.hasDataForm(type.toString())) continue
            if (removal) {
                require((value as? Map<*, *>)?.isEmpty() == true) { "Removed component value must be empty" }
                entries[type] = Removed
            } else {
                val parsed = read(type, value, reader)
                if (entries[type] !== Removed) entries[type] = parsed
            }
        }
        val added = LinkedHashMap<ResourceLocation, Any?>()
        val removed = LinkedHashSet<ResourceLocation>()
        for ((type, value) in entries) {
            if (value === Removed) removed += type else added[type] = value
        }
        return ItemComponents(added, removed)
    }

    private fun id(reader: DefaultComponentReader, registry: String, name: Any?) = reader.id(registry, name).also {
        if (reader.registries != null) require(it >= 0) { "Unknown $registry: $name" }
    }
    private fun ref(reader: DefaultComponentReader, registry: String, name: Any?) = reader.ref(registry, name).also {
        if (reader.registries != null) require(it != -1) { "Unknown $registry: $name" }
    }
    private fun bool(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        else -> throw IllegalArgumentException("Expected a boolean: $value")
    }
    private fun filterableString(value: Any?) = if (value is Map<*, *> && ("raw" in value || "filtered" in value)) Pair(value["raw"] as String, value["filtered"] as String?) else Pair(value as String, null)
    private fun pageText(value: Any?, reader: DefaultComponentReader) = text(value, reader).also { require(Jackson.MAPPER.writeValueAsString(it).length <= 32767) { "Book page JSON too long" } }
    private fun text(value: Any?, reader: DefaultComponentReader) = TextDataForm.of(value, reader.registries, !reader.contextFree)
    private fun compound(value: Any?, what: String): Map<*, *> = value as? Map<*, *> ?: throw IllegalArgumentException("Invalid $what $value")
    private fun withoutId(map: Map<*, *>) = map.entries.filter { it.key != "id" }.associateTo(LinkedHashMap()) { it.key.toString() to it.value }
    private fun componentId(name: Any?) = BuiltinRegistries["data_component_type"].id(DataFormCodec.identifier(name).toResourceLocation()).also { require(it >= 0) { "Unknown item component $name" } }
    private fun enumValue(value: Any?, names: List<String>) = names.indexOf(DataFormCodec.string(value).removePrefix("minecraft:")).also { require(it >= 0) { "Unknown value $value" } }

    fun nbtCompound(value: Any?): Map<String, Any?> {
        val compound = if (value is String) Snbt.read(value) as? Map<*, *> ?: throw IllegalArgumentException("SNBT is not a compound") else compound(value, "NBT compound")
        val normalized = ItemNbt.normalize(compound) as? Map<*, *> ?: throw IllegalArgumentException("NBT is not a compound")
        return normalized.entries.associateTo(LinkedHashMap()) { it.key.toString() to it.value }
    }

    private fun template(value: Any?, reader: DefaultComponentReader): ItemStackTemplate {
        val map = if (value is String) mapOf("id" to value) else compound(value, "item template")
        val components = map["components"]?.let { raw ->
            val components = compound(raw, "item template components")
            @Suppress("UNCHECKED_CAST")
            patch(components.mapKeys { entry -> entry.key.toString() } as Map<String, Any>, reader)
        } ?: ItemComponents.EMPTY
        val count = map["count"]?.let { DataFormCodec.int(it) } ?: 1
        return ItemStackTemplate(id(reader, "item", map["id"]), count, components)
    }

    private fun idSet(value: Any?, reader: DefaultComponentReader, registry: String): Codecs.IdSet {
        reader.requireRegistryContext(registry)
        if (value is String && value.startsWith("#")) return Codecs.IdSet(DataFormCodec.identifier(value.substring(1)), null)
        val names = if (value is String) listOf(value) else DataFormCodec.list(value)
        return Codecs.IdSet(null, names.map { id(reader, registry, it) }.toIntArray())
    }

    private fun stateProperty(name: String, value: Any?): Map<String, Any?> {
        if (value is String) return linkedMapOf("name" to name, "exact" to true, "value" to value, "min" to null, "max" to null)
        val bounds = compound(value, "block state bound")
        return linkedMapOf(
            "name" to name,
            "exact" to false,
            "value" to null,
            "min" to bounds["min"]?.let { DataFormCodec.string(it) },
            "max" to bounds["max"]?.let { DataFormCodec.string(it) },
        )
    }

    private fun exactComponent(key: Any?, value: Any?, reader: DefaultComponentReader): Map<String, Any?> {
        val id = DataFormCodec.identifier(key.toString())
        require(id in ItemComponentCodecs.CODECS) { "Unknown item component $id" }
        if (!ComponentDataForm.hasDataForm(id)) return linkedMapOf("type" to componentId(id), "value" to Unit)
        return linkedMapOf("type" to componentId(id), "value" to read(ResourceLocation.of(id), value ?: throw IllegalArgumentException("Null component $id"), reader))
    }

    private fun partialPredicate(key: Any?, value: Any?, reader: DefaultComponentReader): Map<String, Any?> {
        val id = DataFormCodec.identifier(key.toString())
        val index = DataFormCodec.PREDICATE_TYPES.indexOf(id)
        if (index >= 0) return linkedMapOf("direct" to true, "type" to index, "value" to DataFormCodec.partialPredicate(id, value ?: emptyMap<String, Any>(), reader.registries, !reader.contextFree))
        require(id in ItemComponentCodecs.CODECS) { "Unknown item component $id" }
        return linkedMapOf("direct" to false, "type" to componentId(id), "value" to DataFormCodec.presence(value))
    }

    private fun blockPredicate(value: Any?, reader: DefaultComponentReader): Map<String, Any?> {
        val map = compound(value, "block predicate")
        val out = linkedMapOf<String, Any?>()
        map["blocks"]?.let { out["blocks"] = idSet(it, reader, "block") }
        map["state"]?.let { state -> out["state"] = compound(state, "block state predicate").map { (key, child) -> stateProperty(DataFormCodec.string(key), child) } }
        map["nbt"]?.let { out["nbt"] = nbtCompound(it) }
        map["components"]?.let { components -> out["components"] = compound(components, "block predicate components").map { (key, child) -> exactComponent(key, child, reader) } }
        map["predicates"]?.let { predicates ->
            val entries = compound(predicates, "block predicate predicates")
            DataFormCodec.requireDistinctPredicates(entries.keys.map { DataFormCodec.identifier(it.toString()) })
            out["predicates"] = entries.map { (key, child) -> partialPredicate(key, child, reader) }
        }
        return out
    }

    private fun holder(reader: DefaultComponentReader, registry: String, value: Any?, inline: (Map<*, *>) -> Any): Codecs.IdOr<Any?> = when (value) {
        is String -> reader.holder(registry, value).also { require(it.id >= 0 || it.value != null) { "Unknown $registry: $value" } }
        is Map<*, *> -> Codecs.IdOr(-1, inline(value))
        else -> throw IllegalArgumentException("Invalid $registry holder $value")
    }

    private fun sound(value: Any?, reader: DefaultComponentReader): Codecs.IdOr<Any?> = when (value) {
        is String -> {
            val id = reader.id("sound_event", value)
            if (id >= 0) return Codecs.IdOr(id, null)
            if (reader.registries == null) Codecs.IdOr(-1, DataFormCodec.identifier(value)) else Codecs.IdOr(-1, null)
        }
        is Map<*, *> -> Codecs.IdOr(-1, linkedMapOf(
            "sound_name" to DataFormCodec.identifier(value["sound_id"]),
            "fixed_range" to (value["range"] as? Number)?.toFloat(),
        ))
        else -> throw IllegalArgumentException("Invalid sound $value")
    }

    private fun trim(registry: String, raw: Map<*, *>, reader: DefaultComponentReader): Map<String, Any?> {
        val description = text(raw["description"], reader)
        if (registry == "trim_material") return linkedMapOf("palette_id" to DataFormCodec.identifier(raw["palette_id"]), "description" to description)
        return linkedMapOf("asset_id" to DataFormCodec.identifier(raw["asset_id"]), "description" to description, "decal" to (raw["decal"]?.let(DataFormCodec::bool) ?: false))
    }

    private fun instrument(raw: Map<*, *>, reader: DefaultComponentReader) = linkedMapOf(
        "sound_event" to sound(raw["sound_event"], reader), "use_duration" to DataFormCodec.float(raw["use_duration"]), "range" to DataFormCodec.float(raw["range"]),
        "durability_damage" to DataFormCodec.int(raw["durability_damage"] ?: 0), "description" to text(raw["description"], reader),
    )

    private fun fireworkExplosion(value: Any?): Map<String, Any?> {
        val map = compound(value, "firework explosion")
        fun colors(key: String) = (map[key]?.let(DataFormCodec::list) ?: emptyList<Any>()).map(DataFormCodec::int)
        fun flag(key: String) = map[key]?.let(DataFormCodec::bool) ?: false
        val rawShape = map["shape"] ?: throw IllegalArgumentException("Missing firework shape")
        val shape = ItemComponentCodecs.FIREWORK_SHAPES.indexOf(rawShape.toString().removePrefix("minecraft:")).also { require(it >= 0) { "Unknown firework shape $rawShape" } }
        return linkedMapOf("shape" to shape, "colors" to colors("colors"), "fade_colors" to colors("fade_colors"), "has_trail" to flag("has_trail"), "has_twinkle" to flag("has_twinkle"))
    }

    /** A resolvable profile; property limits follow [DataFormCodec.profileProperties]. */
    private fun profile(value: Any?): Map<String, Any?> {
        val profile = DataFormCodec.profile(value)
        return linkedMapOf(
            "complete" to (profile.name != null && profile.uuid != null),
            "name" to profile.name,
            "uuid" to profile.uuid,
            "properties" to profile.properties,
            "body" to profile.texture,
            "cape" to profile.cape,
            "elytra" to profile.elytra,
            "model" to profile.model,
        )
    }

    private fun container(value: Any?, reader: DefaultComponentReader): List<ItemStackTemplate?> {
        val entries = DataFormCodec.list(value).map { raw ->
            val entry = compound(raw, "container entry")
            val slot = DataFormCodec.int(entry["slot"]).also { require(it in 0..255) { "Container slot $it" } }
            slot to template(entry["item"], reader)
        }
        require(entries.size <= 256) { "Container too long" }
        val bySlot = entries.toMap()
        return if (bySlot.isEmpty()) emptyList() else List(bySlot.keys.max() + 1) { bySlot[it] }
    }

    private fun lodestoneTracker(value: Any?): Map<String, Any?> {
        val map = compound(value, "lodestone_tracker")
        val target = map["target"]?.let { compound(it, "lodestone target") }
        val position = target?.let {
            val pos = DataFormCodec.list(it["pos"] ?: throw IllegalArgumentException("Lodestone target without position"))
            require(pos.size == 3) { "Lodestone position needs three ints" }
            val (x, y, z) = pos.map { DataFormCodec.int(it).toLong() }
            ((x and 0x3FFFFFF) shl 38) or ((z and 0x3FFFFFF) shl 12) or (y and 0xFFF)
        }
        val dimension = target?.let { DataFormCodec.identifier(it["dimension"] ?: throw IllegalArgumentException("Lodestone target without dimension")) }
        return linkedMapOf("has_global_position" to (target != null), "dimension" to dimension, "position" to position, "tracked" to (map["tracked"]?.let(DataFormCodec::bool) ?: true))
    }

    private fun bee(value: Any?, reader: DefaultComponentReader): Map<String, Any?> {
        val map = compound(value, "bee")
        val data = nbtCompound(map["entity_data"] ?: throw IllegalArgumentException("Missing entity_data"))
        val ticks = DataFormCodec.int(map["ticks_in_hive"] ?: throw IllegalArgumentException("Missing ticks_in_hive"))
        val minTicks = DataFormCodec.int(map["min_ticks_in_hive"] ?: throw IllegalArgumentException("Missing min_ticks_in_hive"))
        return linkedMapOf("entity_type" to id(reader, "entity_type", requireNotNull(data["id"]) { "Entity data without id" }), "entity_data" to withoutId(data), "ticks_in_hive" to ticks, "min_ticks_in_hive" to minTicks)
    }

    private fun bannerLayer(layer: Map<*, *>, reader: DefaultComponentReader): Map<String, Any?> {
        val pattern = holder(reader, "banner_pattern", layer["pattern"]) { linkedMapOf("asset_id" to DataFormCodec.identifier(it["asset_id"]), "translation_key" to DataFormCodec.string(it["translation_key"])) }
        return mapOf("pattern" to pattern, "color" to enumValue(layer["color"], ComponentDataForm.DYE_COLORS))
    }

    @Suppress("UNCHECKED_CAST")
    internal fun read(type: ResourceLocation, value: Any?, reader: DefaultComponentReader): Any? {
        if (type.namespace != "minecraft") throw UnsupportedComponent(type)
        val path = type.path
        return when {
            path in INTS -> (value as Number).toInt().also { number -> when (path) {
                "max_stack_size" -> require(number in 1..99) { "Value must be within range [1;99]: $number" }
                "max_damage" -> require(number >= 1) { "Value must be positive: $number" }
                "damage", "repair_cost" -> require(number >= 0) { "Value must be non-negative: $number" }
                "ominous_bottle_amplifier" -> require(number in 0..4) { "Value must be within range [0;4]: $number" }
            } }
            path in UNITS -> compound(value, path)
            path == "enchantable" -> DataFormCodec.int(compound(value, "enchantable")["value"]).also { require(it >= 1) { "Value must be positive: $it" } }
            path == "dyed_color" -> if (value is List<*>) TextDataForm.color(value) else (value as Number).toInt()
            path == "custom_model_data" -> DataFormCodec.customModelData(value)
            path == "map_decorations" -> DataFormCodec.mapDecorations(value)
            path == "recipes" -> DataFormCodec.recipes(value)
            path == "debug_stick_state" -> DataFormCodec.debugStickState(value, reader.registries)
            path == "lock" -> DataFormCodec.itemPredicate(value, reader.registries, !reader.contextFree)
            path == "dispense_behavior" -> DataFormCodec.dispenseBehavior(value)
            path == "custom_data" || path == "bucket_entity_data" -> nbtCompound(value)
            path == "rarity" -> RARITIES.indexOf(value).also { require(it >= 0) }
            path == "custom_name" || path == "item_name" -> text(value, reader)
            path == "lore" -> (value as List<Any?>).map { text(it, reader) }
            path == "enchantments" || path == "stored_enchantments" -> (value as Map<String, Any>).entries.associateTo(LinkedHashMap()) { (name, level) -> ref(reader, "enchantment", name) to (level as Number).toInt().also { require(it in 1..255) { "Enchantment level $it" } } }
            path == "suspicious_stew_effects" -> (value as List<Map<String, Any?>>).map { linkedMapOf(
                "type_id" to id(reader, "mob_effect", it["id"]),
                "duration" to ((it["duration"] as? Number)?.toInt() ?: 160),
            ) }
            path == "block_state" -> compound(value, "block_state").map { (name, state) ->
                mapOf("name" to DataFormCodec.string(name), "value" to DataFormCodec.string(state))
            }
            path == "writable_book_content" -> {
                val pages = compound(value, "writable_book_content")["pages"]?.let { it as? List<*> ?: throw IllegalArgumentException("Book pages must be a list") } ?: emptyList<Any>()
                require(pages.size <= 100) { "Too many pages: ${pages.size}" }
                linkedMapOf("pages" to pages.map { page ->
                    val (raw, filtered) = filterableString(page)
                    require(raw.length <= ItemComponentCodecs.BOOK_PAGE_LIMIT && (filtered?.length ?: 0) <= ItemComponentCodecs.BOOK_PAGE_LIMIT) { "Book page too long" }
                    linkedMapOf("raw" to raw, "filtered" to filtered)
                })
            }
            path == "written_book_content" -> {
                val map = value as Map<String, Any?>
                val (rawTitle, filteredTitle) = filterableString(map["title"])
                require(rawTitle.length <= ItemComponentCodecs.BOOK_TITLE_LIMIT && (filteredTitle?.length ?: 0) <= ItemComponentCodecs.BOOK_TITLE_LIMIT) { "Title too long" }
                val author = map["author"] as String
                require(author.length <= 32767) { "Author too long" }
                val generation = map["generation"]?.let { DataFormCodec.int(it) } ?: 0
                require(generation in 0..3) { "Generation $generation outside 0..3" }
                val pages = map["pages"]?.let { it as? List<*> ?: throw IllegalArgumentException("Book pages must be a list") } ?: emptyList<Any>()
                linkedMapOf(
                    "title" to linkedMapOf("raw" to rawTitle, "filtered" to filteredTitle), "author" to author, "generation" to generation,
                    "pages" to pages.map { page ->
                        val pageMap = if (page is Map<*, *> && ("raw" in page || "filtered" in page) && "text" !in page && "translate" !in page) page else null
                        linkedMapOf("raw" to pageText(pageMap?.get("raw") ?: page, reader), "filtered" to pageMap?.get("filtered")?.let { pageText(it, reader) })
                    },
                    "resolved" to (map["resolved"]?.let(::bool) ?: false),
                )
            }
            path == "profile" -> profile(value)
            path == "fireworks" -> {
                val map = value as Map<String, Any?>
                val explosions = ((map["explosions"] as List<*>?) ?: emptyList<Any>()).map(::fireworkExplosion)
                require(explosions.size <= 256) { "Too many fireworks explosions" }
                linkedMapOf("flight_duration" to ((map["flight_duration"] as Number?)?.toInt() ?: 0), "explosions" to explosions)
            }
            path == "firework_explosion" -> fireworkExplosion(value)
            path == "can_place_on" || path == "can_break" -> if (value is List<*>) value.map { blockPredicate(it, reader) } else listOf(blockPredicate(value, reader))
            path == "container" -> container(value, reader)
            path == "lodestone_tracker" -> lodestoneTracker(value)
            path == "container_loot" -> DataFormCodec.containerLoot(value)
            path == "block_entity_data" -> nbtCompound(value).let { linkedMapOf("block_entity_type" to id(reader, "block_entity_type", requireNotNull(it["id"]) { "Block entity data without id" }), "data" to withoutId(it)) }
            path == "bees" -> DataFormCodec.list(value).map { bee(it, reader) }
            path == "instrument" -> holder(reader, "instrument", value) { instrument(it, reader) }
            path == "provides_trim_material" -> holder(reader, "trim_material", value) { trim("trim_material", it, reader) }
            path == "trim" -> compound(value, "trim").let { map ->
                linkedMapOf(
                    "material" to holder(reader, "trim_material", map["material"]) { trim("trim_material", it, reader) },
                    "pattern" to holder(reader, "trim_pattern", map["pattern"]) { trim("trim_pattern", it, reader) },
                )
            }
            path == "jukebox_playable" -> holder(reader, "jukebox_song", value) { throw IllegalArgumentException("Inline jukebox song") }
            path == "painting/variant" -> holder(reader, "painting_variant", value) { throw IllegalArgumentException("Inline painting variant") }
            path == "rabbit/variant" || path == "tropical_fish/pattern" -> sparseId(value, ComponentDataForm.sparseVariants(type))
            ComponentDataForm.variantNames(type).isNotEmpty() -> enumValue(value, ComponentDataForm.variantNames(type))
            path in DYE_NAMES -> enumValue(value, ComponentDataForm.DYE_COLORS)
            path in SYNCED_VARIANTS -> ref(reader, SYNCED_VARIANTS.getValue(path), value)
            path == "banner_patterns" -> (value as List<Map<*, *>>).map { bannerLayer(it, reader) }
            path == "tooltip_display" -> {
                val map = value as Map<String, Any?>
                linkedMapOf(
                    "split_lines" to ((map["split_lines"] as Number?)?.toInt() ?: 1).let { it != 0 },
                    "hide_tooltip" to ((map["hide_tooltip"] as Number?)?.toInt() ?: 0).let { it != 0 },
                    "hidden_components" to ((map["hidden_components"] as List<*>?) ?: emptyList<Any>()).map(::componentId).distinct(),
                )
            }
            path == "sulfur_cube_content" -> template(value, reader)
            else -> try {
                reader.read(type.toString(), value)
            } catch (error: IllegalArgumentException) {
                throw if (error.message?.startsWith("Unsupported default component") == true) UnsupportedComponent(type) else error
            }
        }
    }

    private fun sparseId(value: Any?, names: Map<Int, String>): Int {
        val name = DataFormCodec.string(value).removePrefix("minecraft:")
        return names.entries.firstOrNull { it.value == name }?.key ?: throw IllegalArgumentException("Unknown value $value")
    }

    private val DYE_NAMES = setOf("dye", "base_color", "wolf/collar", "cat/collar", "sheep/color", "shulker/color", "tropical_fish/base_color", "tropical_fish/pattern_color", "cushion/color")
    private val SYNCED_VARIANTS = listOf("wolf", "pig", "cow", "chicken", "cat").flatMap { listOf("$it/variant", "$it/sound_variant") }.plus(listOf("zombie_nautilus/variant", "frog/variant"))
        .associateWith { it.replace('/', '_') } + mapOf("villager/variant" to "villager_type", "provides_pottery_pattern" to "decorated_pot_pattern")
}
