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

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.container.stack.DefaultComponentReader
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.util.nbt.ItemNbt
import org.libreblock.util.nbt.Snbt
import java.util.UUID

/**
 * Data-form conversions shared by the reader, the codecs and the hash path (protocol/item-components). Without registries, names that nothing
 * resolves are kept as strings.
 */
object DataFormCodec {
    val PREDICATE_TYPES = BuiltinRegistries["data_component_predicate_type"].entries.map { it.toString() }

    fun int(value: Any?): Int = number(value).toInt()
    fun unsignedByte(value: Any?): Int = int(value).toByte().toInt() and 0xFF
    fun float(value: Any?): Float = number(value).toFloat()
    fun double(value: Any?): Double = number(value).toDouble()
    private fun number(value: Any?): Number = value as? Number ?: throw IllegalArgumentException("Expected a number: $value")
    fun string(value: Any?): String = value as? String ?: throw IllegalArgumentException("Expected a string: $value")
    fun map(value: Any?): Map<*, *> = value as? Map<*, *> ?: throw IllegalArgumentException("Expected a compound: $value")
    fun bool(value: Any?): Boolean = if (value is Number) value.toDouble() != 0.0 else value as? Boolean ?: throw IllegalArgumentException("Expected a boolean: $value")

    fun list(value: Any?): List<*> = when (value) {
        is List<*> -> value
        is ByteArray -> value.toList()
        is IntArray -> value.toList()
        is LongArray -> value.toList()
        else -> throw IllegalArgumentException("Expected a list: $value")
    }

    fun identifier(value: Any?): String {
        val id = ResourceLocationUtil.identifier(string(value))
        require(id.path.isNotEmpty()) { "Empty identifier: $value" }
        return id.toString()
    }

    fun uuid(value: Any?): IntArray {
        val ints = if (value is IntArray) value else list(value).map(::int).toIntArray()
        require(ints.size == 4) { "Invalid UUID $value" }
        return ints
    }

    fun uuidInts(value: UUID): IntArray = intArrayOf(
        (value.mostSignificantBits shr 32).toInt(),
        value.mostSignificantBits.toInt(),
        (value.leastSignificantBits shr 32).toInt(),
        value.leastSignificantBits.toInt(),
    )

    private fun uuidValue(value: Any?): UUID {
        if (value is UUID) return value
        val parts = uuid(value).map { it.toLong() and 0xFFFFFFFFL }
        return UUID((parts[0] shl 32) or parts[1], (parts[2] shl 32) or parts[3])
    }

    private fun normalizedFloat(value: Any?) = float(value).let { if (it == 0.0f) 0.0f else it }

    /** A min/max bound: a bare number when both ends are equal, the empty map when unbounded. */
    private fun <T : Comparable<T>> bounds(value: Any?, read: (Any?) -> T): Any {
        if (value == null) return emptyMap<String, Any>()
        if (value is Number) return read(value)
        val min = map(value)["min"]?.let(read)
        val max = map(value)["max"]?.let(read)
        require(min == null || max == null || min <= max) { "Lower bound above the upper bound" }
        if (min != null && min == max) return min
        return listOfNotNull(min?.let { "min" to it }, max?.let { "max" to it }).toMap(LinkedHashMap())
    }

    /** Bounds that accept any value are left out (null). */
    private fun intRange(value: Any?) = bounds(value, ::int).takeUnless { it == emptyMap<String, Any>() }
    private fun doubleRange(value: Any?) = bounds(value, ::double).takeUnless { it == emptyMap<String, Any>() }

    /** A tag, a single id, or an id list; an empty compound is the empty list (an empty NBT list reads as one). */
    fun holderSet(value: Any?): Any {
        if (value is String) return if (value.startsWith("#")) "#${identifier(value.substring(1))}" else identifier(value)
        if (value is Map<*, *> && value.isEmpty()) return emptyList<String>()
        val ids = list(value).map { id -> identifier(id).also { require(!string(id).startsWith("#")) { "Tag in a holder set list: $id" } } }
        return ids.singleOrNull() ?: ids
    }

    fun mapDecorations(value: Any?): Map<String, Any> = map(value).entries.associateTo(LinkedHashMap()) { (key, entry) ->
        val decoration = map(entry)
        string(key) to linkedMapOf("type" to identifier(decoration["type"]), "x" to double(decoration["x"]), "z" to double(decoration["z"]), "rotation" to normalizedFloat(decoration["rotation"]))
    }

    fun recipes(value: Any?): List<String> = list(value).map(::identifier)

    /** Block id to property name; every block must have its property (session registries first, then the built-in table). */
    fun debugStickState(value: Any?, registries: Registries?): Map<String, String> = map(value).entries.associateTo(LinkedHashMap()) { (key, property) ->
        val block = identifier(key.toString())
        require(ItemComponentCodecs.blockHasProperty(registries, block, string(property))) { "Block $block has no property $property" }
        block to string(property)
    }

    /**
     * A dispense behavior reference, or the inline list checked and canonicalized by the synced registry schema: offset and scale as doubles,
     * uncertainty, power and the float providers as floats. Negative zero reads as positive zero, as from an NBT float tag, before the range checks.
     */
    fun dispenseBehavior(value: Any?): Any {
        if (value is String) return identifier(value)
        return ItemNbt.normalize(SyncedSchemas.dispenseBehaviors(ItemNbt.normalize(list(value)), normalize = true))!!
    }

    /** The loot table id, and the seed when it is not 0. */
    fun containerLoot(value: Any?): Map<String, Any> {
        val map = map(value)
        val loot = linkedMapOf<String, Any>("loot_table" to identifier(map["loot_table"] ?: throw IllegalArgumentException("Missing loot_table")))
        map["seed"]?.let { number(it).toLong() }?.takeIf { it != 0L }?.let { loot["seed"] = it }
        return loot
    }

    /**
     * Profile properties as the regrouped property list. The list form is checked on read, unless [check] is false for a value that was already
     * read. The map form (name to value list, ordered by hash-map bucket) checks only its name count on read; its produced properties are checked
     * by [checkProfileProperties] on re-encode and hash, which read them back in the list form.
     */
    fun profileProperties(value: Any?, check: Boolean = true): List<Map<String, Any?>> {
        if (value !is Map<*, *>) {
            val properties = list(value).map { raw ->
                val property = map(raw)
                linkedMapOf("name" to string(property["name"]), "value" to string(property["value"]), "signature" to property["signature"]?.let(::string))
            }
            val regrouped = properties.groupBy { it["name"] }.values.flatten()
            return if (check) checkProfileProperties(regrouped) else regrouped
        }
        require(value.size <= 16) { "Too many profile property names" }
        val buckets = if (value.size <= 12) 16 else 32
        val names = value.entries.sortedBy { string(it.key).hashCode().let { hash -> (buckets - 1) and (hash xor (hash ushr 16)) } }
        return names.flatMap { (name, values) -> list(values).map { linkedMapOf<String, Any?>("name" to name, "value" to string(it), "signature" to null) } }
    }

    /** The profile property limits: at most 16 properties, names up to 64, values up to 32767 and signatures up to 1024 characters. */
    fun checkProfileProperties(properties: List<Map<String, Any?>>): List<Map<String, Any?>> {
        require(properties.size <= 16) { "Too many profile properties" }
        for (property in properties) {
            require((property["name"] as String).length <= 64) { "Profile property name too long" }
            require((property["value"] as String).length <= 32767) { "Profile property value too long" }
            require(((property["signature"] as String?)?.length ?: 0) <= 1024) { "Profile property signature too long" }
        }
        return properties
    }

    fun profileName(value: Any?): String {
        val name = string(value)
        require(name.length <= 16 && name.all { it.code in 33..126 }) { "Illegal profile name $name" }
        return name
    }

    data class Profile(
        val name: String?,
        val uuid: UUID?,
        val properties: List<Map<String, Any?>>,
        val texture: String?,
        val cape: String?,
        val elytra: String?,
        /** True for slim, false for wide, null when the skin does not specify a model. */
        val model: Boolean?,
    )

    /** A resolvable profile read from its data form; a property list is checked only with [check] (see [profileProperties]). */
    fun profile(value: Any?, check: Boolean = true): Profile {
        val raw = if (value is String) mapOf("name" to value) else map(value)
        val name = raw["name"]?.let(::profileName)
        val uuid = raw["id"]?.let(::uuidValue)
        val properties = profileProperties(raw["properties"] ?: emptyList<Any>(), check)
        val texture = raw["texture"]?.let(::identifier)
        val cape = raw["cape"]?.let(::identifier)
        val elytra = raw["elytra"]?.let(::identifier)
        val model = raw["model"]?.let {
            when (it) {
                "slim" -> true
                "wide" -> false
                else -> throw IllegalArgumentException("Illegal profile model $it")
            }
        }
        return Profile(name, uuid, properties, texture, cape, elytra, model)
    }

    /** Custom model data with all four lists, colors read as their int. */
    fun customModelData(value: Any?): Map<String, List<Any>> {
        fun <T : Any> field(key: String, read: (Any?) -> T) = key to (map(value)[key]?.let(::list) ?: emptyList<Any>()).map(read)
        return linkedMapOf(field("floats", ::float), field("flags", ::bool), field("strings", ::string), field("colors") { if (it is List<*>) TextDataForm.color(it) else int(it) })
    }

    /** A presence-form value: any compound, read as a new empty map (each occurrence keeps its own identity). */
    fun presence(value: Any?): Map<String, Any> = linkedMapOf<String, Any>().also { map(value) }

    private fun componentId(key: Any?): String = identifier(key.toString()).also { require(it in ItemComponentCodecs.CODECS) { "Unknown item component $it" } }

    /**
     * A map whose entries may repeat a key, as a dispatched map with repeated presence-form entries: hashing sees every entry, [get] and NBT, whose
     * compounds cannot repeat a key, the last.
     */
    class RepeatedKeyMap(private val list: List<Pair<String, Any?>>) : AbstractMap<String, Any?>() {
        override val entries: Set<Map.Entry<String, Any?>> = object : AbstractSet<Map.Entry<String, Any?>>() {
            private val elements = list.map { java.util.AbstractMap.SimpleImmutableEntry(it.first, it.second) }
            override val size get() = elements.size
            override fun iterator(): Iterator<Map.Entry<String, Any?>> = elements.iterator()
        }

        override fun get(key: String): Any? = list.lastOrNull { it.first == key }?.second
    }

    /**
     * The empty exact-component map of an item predicate whose listed components all lack a data form. Unlike a map that was empty when read, it is
     * written and hashed, and reading it again keeps it; it equals any other empty map.
     */
    private object DroppedComponents : AbstractMap<String, Any?>() {
        override val entries: Set<Map.Entry<String, Any?>> = emptySet()
    }

    /** Entries as a map, or as a [RepeatedKeyMap] when a key repeats (a dispatched map hashes every repeated key). */
    private fun keyed(entries: List<Pair<String, Any?>>): Map<String, Any?> = if (entries.distinctBy { it.first }.size == entries.size) entries.toMap(LinkedHashMap()) else RepeatedKeyMap(entries)

    private fun entries(value: Any?): List<Pair<Any?, Any?>> = map(value).entries.map { it.key to it.value }

    /** Without [registryAccess], every registry-bound reference or reference set fails, as in [patch]; [check] is as in [patch]. */
    fun itemPredicate(value: Any?, registries: Registries?, registryAccess: Boolean = true, check: Boolean = true): Map<String, Any?> = fields(
        value,
        "items" to holderSets(registryAccess),
        "count" to ::intRange,
        "components" to { raw ->
            val listed = entries(raw)
            val kept = listed.map { componentId(it.first) to it.second }.filter { ComponentDataForm.hasDataForm(it.first) }
            when {
                kept.isNotEmpty() -> kept.associateTo(LinkedHashMap()) { (id, child) -> id to componentValue(id, child, registries, registryAccess, check) }
                raw === DroppedComponents || listed.isNotEmpty() -> DroppedComponents
                else -> null
            }
        },
        "predicates" to { raw ->
            entries(raw).map { (key, child) ->
                val id = identifier(key.toString())
                if (id in PREDICATE_TYPES) id to partialPredicate(id, child, registries, registryAccess, check) else componentId(id) to presence(child)
            }.also { requireDistinctPredicates(it.map { (id, _) -> id }) }.ifEmpty { null }?.let(::keyed)
        },
    )

    /** Reads a holder set, which is always registry-bound, so it fails without [registryAccess]. */
    private fun holderSets(registryAccess: Boolean): (Any?) -> Any = { value ->
        require(registryAccess) { "A holder set needs registry context" }
        holderSet(value)
    }

    /** A repeated predicate type is an error; repeated presence-form entries are kept. */
    fun requireDistinctPredicates(ids: List<String>) {
        val direct = ids.filter { it in PREDICATE_TYPES }
        require(direct.size == direct.toSet().size) { "Repeated predicate type" }
    }

    private fun collection(value: Any?, element: (Any?) -> Any?): Map<String, Any?> = fields(
        value,
        "contains" to { list(it).map(element) },
        "count" to { counts -> list(counts).map { linkedMapOf("test" to element(map(it)["test"]), "count" to bounds(map(it)["count"], ::int)) } },
        "size" to { bounds(it, ::int) },
    )

    /** Copies the [keys] present in [value] through their readers, leaving out what a reader turns into null. */
    private fun fields(value: Any?, vararg keys: Pair<String, (Any?) -> Any?>): Map<String, Any?> {
        val map = map(value)
        return keys.mapNotNull { (key, read) -> map[key]?.let(read)?.let { key to it } }.toMap(LinkedHashMap())
    }

    private fun explosion(value: Any?) = fields(value, "shape" to { enumName(it, ItemComponentCodecs.FIREWORK_SHAPES, "firework shape") }, "has_twinkle" to ::bool, "has_trail" to ::bool)

    private fun enumName(value: Any?, names: Collection<String>, what: String) = string(value).removePrefix("minecraft:").also { require(it in names) { "Unknown $what $it" } }

    /** Without [registryAccess], every registry-bound reference or reference set fails, as in [patch]; [check] is as in [patch]. */
    fun partialPredicate(name: String, value: Any?, registries: Registries?, registryAccess: Boolean = true, check: Boolean = true): Any? {
        val holderSet = holderSets(registryAccess)
        return when (identifier(name).removePrefix("minecraft:")) {
            "damage" -> fields(value, "durability" to ::intRange, "damage" to ::intRange)
            "enchantments", "stored_enchantments" -> list(value).map { fields(it, "enchantments" to holderSet, "levels" to ::intRange) }
            "potion_contents" -> fields(value, "potions" to holderSet, "effects" to { raw ->
                collection(raw) { effects ->
                    map(effects).entries.associateTo(LinkedHashMap()) { (key, effect) ->
                        require(registryAccess) { "A mob effect reference needs registry context" }
                        identifier(key.toString()) to fields(effect, "amplifier" to ::intRange, "duration" to ::intRange, "ambient" to ::bool, "visible" to ::bool)
                    }
                }
            })
            "custom_data" -> Snbt.write(ItemNbt.normalize(if (value is String) Snbt.read(value) as? Map<*, *> ?: throw IllegalArgumentException("custom_data SNBT is not a compound") else map(value))!!)
            "container", "bundle_contents" -> fields(value, "items" to { raw -> collection(raw) { itemPredicate(it, registries, registryAccess, check) } })
            "firework_explosion" -> explosion(value)
            "fireworks" -> fields(value, "explosions" to { collection(it, ::explosion) }, "flight_duration" to ::intRange)
            "writable_book_content" -> fields(value, "pages" to { collection(it, ::string) })
            "written_book_content" -> fields(
                value,
                "pages" to { raw -> collection(raw) { TextDataForm.of(it, registries, registryAccess, check) } },
                "author" to ::string,
                "title" to ::string,
                "generation" to ::intRange,
                "resolved" to ::bool,
            )
            "attribute_modifiers" -> fields(value, "modifiers" to { raw ->
                collection(raw) {
                    fields(
                        it, "attribute" to holderSet, "id" to ::identifier, "amount" to ::doubleRange,
                        "operation" to { op -> enumName(op, SyncedSchemas.OPERATIONS, "attribute operation") }, "slot" to { slot -> enumName(slot, SyncedSchemas.SLOTS, "equipment slot") },
                    )
                }
            })
            "trim" -> fields(value, "material" to holderSet, "pattern" to holderSet)
            "jukebox_playable" -> fields(value, "song" to holderSet)
            "villager/variant" -> holderSet(value)
            else -> throw IllegalArgumentException("Unknown partial predicate $name")
        }
    }

    /**
     * Canonical data form of a component value: read through the shared schema, then written back from its hash tree. The write-back does not check
     * profile property limits: a property map read here passes, and its limits apply when the value is re-encoded or hashed.
     */
    private fun componentValue(type: String, value: Any?, registries: Registries?, registryAccess: Boolean, check: Boolean): Any? {
        val id = ResourceLocation.of(type)
        val network = ComponentDataFormReader.read(id, value, DefaultComponentReader(registries, keepNames = registryAccess, contextFree = !registryAccess, check = check))
        return ComponentDataForm.of(id, network, registries, check = false)?.toDataForm() ?: emptyMap<String, Any>()
    }

    /**
     * Canonical data form of a component patch; types without a data form are left out. Without [registryAccess], every registry-bound reference
     * or reference set fails, even into a built-in registry, as in a text component decoded without registry context. Without [check], profile
     * property lists are not checked against their limits, for a value that was already read and is only canonicalized again.
     */
    fun patch(value: Any?, registries: Registries? = null, registryAccess: Boolean = true, check: Boolean = true): Map<String, Any?> {
        val entries = LinkedHashMap<String, Any?>()
        for ((key, child) in map(value)) {
            val id = componentId(string(key).removePrefix("!"))
            if (!ComponentDataForm.hasDataForm(id)) continue
            if (string(key).startsWith("!")) {
                require(map(child).isEmpty()) { "Removed component value must be empty" }
                entries[id] = REMOVED
            } else {
                val parsed = componentValue(id, child, registries, registryAccess, check)
                if (entries[id] !== REMOVED) entries[id] = parsed
            }
        }
        return entries.entries.associateTo(LinkedHashMap()) { (id, child) -> if (child === REMOVED) "!$id" to emptyMap<String, Any>() else id to child }
    }

    private val REMOVED = Any()

    private fun HashNode.toDataForm(): Any = when (this) {
        HashNode.Empty -> emptyMap<String, Any>()
        is HashNode.MapNode -> keyed(entries.map { (key, value) -> (key as HashNode.StringNode).value to value.toDataForm() })
        is HashNode.ListNode -> elements.map { it.toDataForm() }
        is HashNode.ByteNode -> value
        is HashNode.ShortNode -> value
        is HashNode.IntNode -> value
        is HashNode.LongNode -> value
        is HashNode.FloatNode -> value
        is HashNode.DoubleNode -> value
        is HashNode.StringNode -> value
        is HashNode.BooleanNode -> value
        is HashNode.ByteListNode -> value
        is HashNode.IntListNode -> value
        is HashNode.LongListNode -> value
    }

    /**
     * Canonical data form of an inline dialog: decoded and written back by [DialogCodec]. With registry access, dialog
     * references are accepted without a lookup; without it, references and registry-backed values are rejected. [check] is as in [patch].
     */
    fun dialogDataForm(value: Any?, registries: Registries? = null, registryAccess: Boolean = true, check: Boolean = true): Map<String, Any?> =
        DialogCodec.encode(DialogCodec.decode(value, registries, lookup = if (registryAccess) DialogCodec.ANY else null, registryAccess = registryAccess), { TextDataForm.of(it.toNbt(), registries, registryAccess, check) }, { patch(it, registries, registryAccess, check) })
}
