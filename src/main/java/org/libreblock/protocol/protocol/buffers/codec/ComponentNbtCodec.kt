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

import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.nbt.ItemNbt
import org.libreblock.util.nbt.Snbt

/** Canonical data forms of the item components that travel as codec NBT. */
object ComponentNbtCodec {
    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)
    private fun map(value: Any?, what: String): Map<*, *> = value as? Map<*, *> ?: fail("Expected compound for $what")
    private fun list(value: Any?): List<*> = value as? List<*> ?: fail("Expected list")
    private fun number(value: Any?, what: String): Number = value as? Number ?: fail("Expected number for $what")
    private fun int(value: Any?, what: String) = number(value, what).toInt()
    private fun long(value: Any?, what: String) = number(value, what).toLong()
    private fun float(value: Any?, what: String) = number(value, what).toFloat()
    private fun double(value: Any?, what: String) = number(value, what).toDouble()
    private fun bool(value: Any?, what: String) = when (value) { is Boolean -> value; is Number -> value.toDouble() != 0.0; else -> fail("Expected boolean for $what") }
    private fun string(value: Any?, what: String) = value as? String ?: fail("Expected string for $what")
    private fun identifier(value: Any?, what: String): String {
        val text = value as? String ?: fail("Expected identifier for $what")
        val id = ResourceLocationUtil.identifier(text)
        require(id.path.isNotEmpty()) { "Invalid identifier for $what: $text" }
        return id.toString()
    }
    private fun holderSet(value: Any?): Any {
        if (value is Map<*, *> && value.isEmpty()) return mutableListOf<Any>()
        if (value is String) return if (value.startsWith("#")) "#${identifier(value.substring(1), "tag")}" else identifier(value, "holder")
        val ids = list(value).map { element -> val text = element as? String ?: fail("Expected holder id"); require(!text.startsWith("#")) { "Tag in holder set list" }; identifier(text, "holder") }
        return if (ids.size == 1) ids[0] else ids
    }
    private fun intBounds(value: Any?): Any {
        if (value is Number) return value.toInt()
        val bounds = map(value, "int bounds")
        val min = bounds["min"]?.let { int(it, "min") }; val max = bounds["max"]?.let { int(it, "max") }
        require(min == null || max == null || min <= max) { "Minimum above maximum" }
        if (min != null && max != null && min == max) return min
        return linkedMapOf<String, Any?>().apply { min?.let { put("min", it) }; max?.let { put("max", it) } }
    }
    private fun doubleBounds(value: Any?): Any {
        if (value is Number) return value.toDouble()
        val bounds = map(value, "double bounds")
        val min = bounds["min"]?.let { double(it, "min") }; val max = bounds["max"]?.let { double(it, "max") }
        require(min == null || max == null || java.lang.Double.compare(min, max) <= 0) { "Minimum above maximum" }
        if (min != null && max != null && min.toRawBits() == max.toRawBits()) return min
        return linkedMapOf<String, Any?>().apply { min?.let { put("min", it) }; max?.let { put("max", it) } }
    }
    private fun emptyBounds(value: Any?) = value is Map<*, *> && value.isEmpty()
    private fun putIntBounds(out: MutableMap<String, Any?>, key: String, value: Any?) { if (value != null) intBounds(value).takeUnless(::emptyBounds)?.let { out[key] = it } }
    private fun putDoubleBounds(out: MutableMap<String, Any?>, key: String, value: Any?) { if (value != null) doubleBounds(value).takeUnless(::emptyBounds)?.let { out[key] = it } }
    private inline fun record(value: Any?, what: String, block: (Map<*, *>, MutableMap<String, Any?>) -> Unit): Map<String, Any?> {
        val source = map(value, what); val out = linkedMapOf<String, Any?>(); block(source, out); return out
    }
    private fun collection(value: Any?, element: (Any?) -> Any?): Map<String, Any?> = record(value, "collection") { input, out ->
        if ("contains" in input) out["contains"] = list(input["contains"]).map(element)
        if ("count" in input) out["count"] = list(input["count"]).map { entry ->
            val item = map(entry, "count entry")
            linkedMapOf<String, Any?>("test" to element(item["test"] ?: fail("Missing count test")), "count" to intBounds(item["count"] ?: emptyMap<String, Any>()))
        }
        if ("size" in input) out["size"] = intBounds(input["size"] ?: emptyMap<String, Any>())
    }

    fun decode(buffer: InByteBuffer, component: String, value: Any?): Any? = when (component) {
        "minecraft:map_decorations" -> mapDecorations(value)
        "minecraft:recipes" -> list(value).map { identifier(it, "recipe") }
        "minecraft:debug_stick_state" -> debugStickState(buffer, value)
        "minecraft:lock" -> itemPredicate(buffer, value)
        "minecraft:container_loot" -> containerLoot(value)
        "minecraft:dispense_behavior" -> dispenseBehavior(value)
        else -> value
    }
    fun partial(buffer: InByteBuffer, direct: Boolean, type: Int, value: Any?): Any? {
        if (!direct) return linkedMapOf<String, Any>()
        val name = BuiltinRegistries["data_component_predicate_type"].get(type)?.toString() ?: fail("Unknown predicate type $type")
        return partialValue(buffer, name, value)
    }
    private fun mapDecorations(value: Any?): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        for ((key, entry) in map(value, "map_decorations")) {
            val node = map(entry, "map decoration")
            out[key as? String ?: fail("Invalid map decoration key")] = linkedMapOf(
                "type" to identifier(node["type"] ?: fail("Missing decoration type"), "decoration type"),
                "x" to double(node["x"] ?: fail("Missing decoration x"), "x"), "z" to double(node["z"] ?: fail("Missing decoration z"), "z"),
                "rotation" to float(node["rotation"] ?: fail("Missing decoration rotation"), "rotation"))
        }
        return out
    }
    private fun debugStickState(buffer: InByteBuffer, value: Any?): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        for ((key, entry) in map(value, "debug_stick_state")) {
            val block = identifier(key, "block"); val property = string(entry, "property"); val id = ResourceLocation.of(block)
            val sessionBlock = (buffer as? PlayInByteBuffer)?.session?.registries?.block?.get(id)
            if (sessionBlock != null) require(sessionBlock.states.default.properties.keys.any { it.name == property }) { "Block $block has no property $property" }
            else require(BlockStateTable[id]?.schema?.properties?.any { it.name == property } == true) { "Block $block has no property $property" }
            out[block] = property
        }
        return out
    }
    private fun containerLoot(value: Any?): Map<String, Any?> {
        val source = map(value, "container_loot")
        val out = linkedMapOf<String, Any?>("loot_table" to identifier(source["loot_table"] ?: fail("Missing loot_table"), "loot_table"))
        val seed = source["seed"]?.let { long(it, "seed") } ?: 0L
        if (seed != 0L) out["seed"] = seed
        return out
    }
    private fun itemPredicate(buffer: InByteBuffer, value: Any?): Map<String, Any?> = record(value, "item predicate") { input, out ->
        if ("items" in input) out["items"] = holderSet(input["items"])
        putIntBounds(out, "count", input["count"])
        if ("components" in input) {
            val mapped = linkedMapOf<String, Any?>()
            for ((key, entry) in map(input["components"], "components")) mapped[identifier(key, "component")] = entry
            if (mapped.isNotEmpty()) out["components"] = mapped
        }
        if ("predicates" in input) {
            val mapped = linkedMapOf<String, Any?>()
            val types = BuiltinRegistries["data_component_predicate_type"].entries.map { it.toString() }.toSet()
            for ((key, entry) in map(input["predicates"], "predicates")) {
                val id = identifier(key, "predicate")
                mapped[id] = if (id in types) partialValue(buffer, id, entry) else linkedMapOf<String, Any>()
            }
            if (mapped.isNotEmpty()) out["predicates"] = mapped
        }
    }
    private fun partialValue(buffer: InByteBuffer, type: String, value: Any?): Any? = when (type) {
        "minecraft:damage" -> record(value, "damage predicate") { input, out -> putIntBounds(out, "durability", input["durability"]); putIntBounds(out, "damage", input["damage"]) }
        "minecraft:enchantments", "minecraft:stored_enchantments" -> list(value).map { entry ->
            record(entry, "enchantment predicate") { input, out -> if ("enchantments" in input) out["enchantments"] = holderSet(input["enchantments"]); putIntBounds(out, "levels", input["levels"]) }
        }
        "minecraft:potion_contents" -> record(value, "potion predicate") { input, out ->
            if ("potions" in input) out["potions"] = holderSet(input["potions"]); if ("effects" in input) out["effects"] = collection(input["effects"], ::effectMap)
        }
        "minecraft:custom_data" -> {
            val compound = when (value) { is String -> Snbt.read(value) as? Map<*, *> ?: fail("Custom data predicate is not a compound"); is Map<*, *> -> value; else -> fail("Invalid custom data predicate") }
            Snbt.write(ItemNbt.normalize(compound) ?: fail("Invalid custom data predicate"))
        }
        "minecraft:container", "minecraft:bundle_contents" -> record(value, "item collection predicate") { input, out ->
            if ("items" in input) out["items"] = collection(input["items"]) { itemPredicate(buffer, it) }
        }
        "minecraft:firework_explosion" -> fireworkExplosion(value)
        "minecraft:fireworks" -> record(value, "fireworks predicate") { input, out ->
            if ("explosions" in input) out["explosions"] = collection(input["explosions"], ::fireworkExplosion); putIntBounds(out, "flight_duration", input["flight_duration"])
        }
        "minecraft:writable_book_content" -> record(value, "writable book predicate") { input, out ->
            if ("pages" in input) out["pages"] = collection(input["pages"]) { string(it, "page") }
        }
        "minecraft:written_book_content" -> record(value, "written book predicate") { input, out ->
            if ("pages" in input) out["pages"] = collection(input["pages"]) { TextDataForm.of(TextComponentDecoder.decode(it)) }
            if ("author" in input) out["author"] = string(input["author"], "author"); if ("title" in input) out["title"] = string(input["title"], "title")
            putIntBounds(out, "generation", input["generation"]); if ("resolved" in input) out["resolved"] = bool(input["resolved"], "resolved")
        }
        "minecraft:attribute_modifiers" -> record(value, "attribute predicate") { input, out -> if ("modifiers" in input) out["modifiers"] = collection(input["modifiers"], ::attributeModifier) }
        "minecraft:trim" -> record(value, "trim predicate") { input, out ->
            if ("material" in input) out["material"] = holderSet(input["material"]); if ("pattern" in input) out["pattern"] = holderSet(input["pattern"])
        }
        "minecraft:jukebox_playable" -> record(value, "jukebox predicate") { input, out -> if ("song" in input) out["song"] = holderSet(input["song"]) }
        "minecraft:villager/variant" -> holderSet(value)
        else -> fail("Unknown partial predicate type $type")
    }
    private fun effectMap(value: Any?): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        for ((key, entry) in map(value, "effect map")) out[identifier(key, "effect")] = record(entry, "effect bounds") { input, fields ->
            putIntBounds(fields, "amplifier", input["amplifier"]); putIntBounds(fields, "duration", input["duration"])
            if ("ambient" in input) fields["ambient"] = bool(input["ambient"], "ambient"); if ("visible" in input) fields["visible"] = bool(input["visible"], "visible")
        }
        return out
    }
    private fun fireworkExplosion(value: Any?): Map<String, Any?> = record(value, "firework explosion") { input, out ->
        if ("shape" in input) { val shape = string(input["shape"], "shape"); require(shape in ItemComponentCodecs.FIREWORK_SHAPES) { "Unknown firework shape $shape" }; out["shape"] = shape }
        if ("has_twinkle" in input) out["has_twinkle"] = bool(input["has_twinkle"], "has_twinkle"); if ("has_trail" in input) out["has_trail"] = bool(input["has_trail"], "has_trail")
    }
    private fun attributeModifier(value: Any?): Map<String, Any?> = record(value, "attribute modifier") { input, out ->
        if ("attribute" in input) out["attribute"] = holderSet(input["attribute"]); if ("id" in input) out["id"] = identifier(input["id"], "modifier id")
        putDoubleBounds(out, "amount", input["amount"])
        if ("operation" in input) { val op = string(input["operation"], "operation").removePrefix("minecraft:"); require(op in SyncedSchemas.OPERATIONS) { "Unknown attribute operation $op" }; out["operation"] = op }
        if ("slot" in input) { val slot = string(input["slot"], "slot").removePrefix("minecraft:"); require(slot in SyncedSchemas.SLOTS) { "Unknown equipment slot $slot" }; out["slot"] = slot }
    }
    private fun dispenseBehavior(value: Any?): Any = when (value) {
        is String -> identifier(value, "dispense behavior")
        is List<*> -> SyncedSchemas.dispenseBehaviors(value, normalize = true)
        else -> fail("Expected dispense behavior id or list")
    }
}
