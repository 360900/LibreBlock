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

package org.libreblock.data.predicates

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.properties.VerticalDirections
import org.libreblock.data.registries.blocks.properties.primitives.BooleanProperty
import org.libreblock.data.registries.blocks.properties.primitives.IntProperty
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.Snbt

/** Adventure block predicates, result reuse and placement overrides (spec `block/adventure-predicates`). */
object AdventurePredicates {
    private val PREDICATE_TYPES by lazy { BuiltinRegistries["data_component_predicate_type"].entries.map { it.toString() }.toSet() }
    private val ENCHANTMENT_PREDICATES = setOf("minecraft:enchantments", "minecraft:stored_enchantments")
    private val DIRECTION_ORDER = listOf("down", "up", "north", "south", "west", "east")

    private class ObservationRecord(val state: BlockState, val result: Boolean, val sensitive: Boolean, val entity: BlockEntity?)

    /** A decoded adventure predicate list that keeps its identity marks and last evaluation on the value itself. */
    private class DecodedPredicates(val raw: List<Any?>) : List<Any?> by raw {
        var history: ObservationRecord? = null
        private val marked = ArrayList<Any?>()

        fun mark(value: Any?) {
            if (value == null || value is String || value is Number || value is Boolean || value is Char || value is Enum<*> || value is Unit) return
            marked += value
        }

        fun isMarked(value: Any?): Boolean = marked.any { it === value }

        /** Marks identity-bearing occurrences inside partial predicate NBT. */
        fun markNested(type: String?, value: Any?) {
            val map = value as? Map<*, *> ?: return
            when (type) {
                "minecraft:container", "minecraft:bundle_contents" -> map["items"]?.let { markCollection(it, true) }
                "minecraft:potion_contents" -> map["effects"]?.let { markCollection(it, false) }
                "minecraft:fireworks" -> map["explosions"]?.let { markCollection(it, false) }
                "minecraft:writable_book_content", "minecraft:written_book_content" -> map["pages"]?.let { markCollection(it, false) }
                "minecraft:attribute_modifiers" -> map["modifiers"]?.let { markCollection(it, false) }
            }
        }

        private fun markCollection(value: Any?, predicates: Boolean) {
            val map = value as? Map<*, *> ?: return
            val contains = map["contains"] as? List<*>
            if (contains != null) {
                if (contains.isEmpty()) mark(contains)
                else if (predicates) for (entry in contains) markItemPredicate(entry)
            }
            val count = map["count"] as? List<*>
            if (count != null) {
                if (count.isEmpty()) mark(count)
                else if (predicates) for (entry in count) markItemPredicate((entry as? Map<*, *>)?.get("test"))
            }
        }

        private fun markItemPredicate(value: Any?) {
            val predicates = (value as? Map<*, *>)?.get("predicates") as? Map<*, *> ?: return
            for ((rawKey, child) in predicates) {
                val key = normalizeIdentifier(rawKey?.toString()) ?: continue
                if (key !in PREDICATE_TYPES || key in ENCHANTMENT_PREDICATES) mark(child)
                else markNested(key, child)
            }
        }

        override fun equals(other: Any?): Boolean = this === other
        override fun hashCode(): Int = System.identityHashCode(this)
    }

    /** Wraps freshly decoded `can_break`/`can_place_on` alternatives and records their identity-bearing occurrences. */
    @Suppress("UNCHECKED_CAST")
    fun decodePredicates(value: List<Map<String, Any?>>): List<Map<String, Any?>> {
        val raw = value as List<Any?>
        val decoded = DecodedPredicates(raw)
        for (alternative in raw) {
            val map = alternative as? Map<*, *> ?: continue
            val predicates = map["predicates"] as? List<*> ?: continue
            for (entry in predicates) {
                val predicate = entry as? Map<*, *> ?: continue
                val direct = predicate["direct"] as? Boolean ?: continue
                val type = (predicate["type"] as? Number)?.toInt() ?: continue
                val name = BuiltinRegistries["data_component_predicate_type"].get(type)?.toString()
                if (!direct || name in ENCHANTMENT_PREDICATES) decoded.mark(predicate)
                if (direct) decoded.markNested(name, predicate["value"])
            }
        }
        return decoded as List<Map<String, Any?>>
    }

    class Observation(val session: PlaySession, val position: BlockPosition, val state: BlockState) {
        private var lookedUp = false
        private var value: BlockEntity? = null

        fun entity(): BlockEntity? {
            if (!lookedUp) {
                value = session.world.getBlockEntity(position)
                lookedUp = true
            }
            return value
        }
    }

    /** Reads the block state at [position]; invalid positions and unavailable chunks read as `minecraft:void_air`. */
    fun stateAt(session: PlaySession, position: BlockPosition): BlockState {
        val world = session.world
        val air = session.registries.block[minecraft("air")]?.states?.default
            ?: session.registries.block[minecraft("void_air")]?.states?.default
            ?: error("No air block")
        if (!world.isValidPosition(position)) return session.registries.block[minecraft("void_air")]?.states?.default ?: air
        val chunk = world.chunks[position.chunkPosition] ?: return session.registries.block[minecraft("void_air")]?.states?.default ?: air
        return chunk[position.inChunkPosition] ?: air
    }

    fun observation(session: PlaySession, position: BlockPosition): Observation =
        Observation(session, position, stateAt(session, position))

    fun component(stack: ItemStack?, type: ResourceLocation, session: PlaySession): Any? {
        if (stack == null) return null
        return InteractionComponents[stack, type, session.registries]
    }

    /** Tests a `can_break` or `can_place_on` component on a fresh observation at [position]. */
    fun test(session: PlaySession, stack: ItemStack?, type: ResourceLocation, position: BlockPosition): Boolean =
        test(observation(session, position), stack, type)

    /** Outline permission checks: can_break, then only on false can_place_on on the same observation. */
    fun outline(session: PlaySession, stack: ItemStack?, position: BlockPosition): Boolean {
        if (stack == null) return false
        val observation = observation(session, position)
        return test(observation, stack, InteractionComponents.CAN_BREAK) || test(observation, stack, InteractionComponents.CAN_PLACE_ON)
    }

    fun test(observation: Observation, stack: ItemStack?, type: ResourceLocation): Boolean {
        val component = component(stack, type, observation.session) ?: return false
        val decoded = component as? DecodedPredicates
        val state = observation.state
        val remembered = decoded?.history
        if (remembered != null && remembered.state == state) {
            if (!remembered.sensitive || sameRememberedEntity(observation.session, remembered.entity, observation.entity())) return remembered.result
        }

        val alternatives = alternatives(decoded?.raw ?: component)
        var result = false
        var sensitive = false
        var winningEntity: BlockEntity? = null
        for (alternative in alternatives) {
            if (alternative == null) continue
            val blocks = alternative["blocks"]
            if (blocks != null && (blocks !is Codecs.IdSet || !matchesBlocks(observation.session, blocks, state))) continue
            val properties = alternative["state"]
            if (properties != null && !matchesState(properties, state)) continue
            val nbt = alternative["nbt"]
            if (nbt != null) {
                val entity = observation.entity() ?: continue
                val saved = BlockEntitySave.save(observation.session, entity)
                val expected = if (nbt is String) Snbt.read(nbt) else nbt
                if (!partialNbt(expected, saved)) continue
                result = true
                sensitive = true
                winningEntity = entity
                break
            }
            result = true
            break
        }
        if (decoded != null) decoded.history = ObservationRecord(state, result, sensitive, winningEntity)
        return result
    }

    private fun alternatives(value: Any?): List<Map<*, *>?> = when (value) {
        is List<*> -> value.map { it as? Map<*, *> }
        is Map<*, *> -> listOf(value)
        else -> emptyList()
    }

    private fun sameRememberedEntity(session: PlaySession, a: BlockEntity?, b: BlockEntity?): Boolean {
        if (a == null || b == null) return a == null && b == null
        return exactNbt(strippedSave(session, a), strippedSave(session, b))
    }

    private fun strippedSave(session: PlaySession, entity: BlockEntity): Map<String, Any> =
        BlockEntitySave.save(session, entity).filterKeys { it != "x" && it != "y" && it != "z" }

    private fun matchesBlocks(session: PlaySession, blocks: Codecs.IdSet, state: BlockState): Boolean {
        if (blocks.tag != null) {
            return session.tags.isIn(MinecraftTagTypes.BLOCK, ResourceLocation.of(blocks.tag.removePrefix("#")), state.block)
        }
        val id = session.registries.block.getId(state.block)
        return blocks.ids?.contains(id) == true
    }

    private fun matchesState(value: Any?, state: BlockState): Boolean {
        val entries: List<Map<*, *>> = when (value) {
            is List<*> -> value.mapNotNull { it as? Map<*, *> }
            is Map<*, *> -> listOf(value)
            else -> return false
        }
        for (entry in entries) {
            val name = entry["name"] as? String ?: return false
            val actual = state.properties.entries.firstOrNull { it.key.name == name }?.value ?: return false
            val explicitExact = entry["exact"] as? Boolean
            val min = entry["min"] as? String
            val max = entry["max"] as? String
            val text = entry["value"] as? String
            val exact = explicitExact == true || (explicitExact == null && min == null && max == null && text != null)
            if (exact) {
                val parsed = parseProperty(state, name, text ?: return false) ?: return false
                if (!propertyEquals(state, name, parsed, actual)) return false
            } else {
                if (explicitExact == null && min == null && max == null) return false
                if (!matchRange(state, name, actual, min, max)) return false
            }
        }
        return true
    }

    private data class Parsed(val value: Any, val rank: Long)

    private fun property(state: BlockState, name: String): BlockProperty<*>? =
        state.properties.keys.firstOrNull { it.name == name }

    private fun propertyEquals(state: BlockState, name: String, parsed: Parsed, actual: Any): Boolean {
        val prop = property(state, name) ?: return false
        val actualRank = rank(state, prop, actual) ?: return false
        return parsed.rank == actualRank
    }

    private fun matchRange(state: BlockState, name: String, actual: Any, min: String?, max: String?): Boolean {
        val prop = property(state, name) ?: return false
        val actualRank = rank(state, prop, actual) ?: return false
        val minParsed = min?.let { parseProperty(state, name, it) } ?: if (min != null) return false else null
        val maxParsed = max?.let { parseProperty(state, name, it) } ?: if (max != null) return false else null
        if (minParsed != null && maxParsed != null && minParsed.rank > maxParsed.rank) return false
        if (minParsed != null && actualRank < minParsed.rank) return false
        if (maxParsed != null && actualRank > maxParsed.rank) return false
        return true
    }

    private fun domain(state: BlockState, prop: BlockProperty<*>): Pair<List<Any>, List<String>>? {
        val manager = state.block.states as? PropertyStateManager ?: return null
        val values = manager.properties[prop]?.toList() ?: return null
        val names = values.map { manager.name(prop, it) }
        return values to names
    }

    private fun rank(state: BlockState, prop: BlockProperty<*>, value: Any): Long? {
        val (values, names) = domain(state, prop) ?: return null
        if (value is Boolean) return if (value) 1L else 0L
        if (value is Int) return value.toLong()
        if (value is Directions || value is VerticalDirections) {
            val idx = values.indexOf(value)
            if (idx < 0) return null
            val allowed = names.toSet()
            val order = DIRECTION_ORDER.filter { it in allowed }
            val rank = order.indexOf(names[idx])
            return if (rank < 0) null else rank.toLong()
        }
        val idx = values.indexOf(value)
        return if (idx < 0) null else idx.toLong()
    }

    private fun parseProperty(state: BlockState, name: String, text: String): Parsed? {
        val prop = property(state, name) ?: return null
        val (values, names) = domain(state, prop) ?: return null
        if (prop is BooleanProperty || values.all { it is Boolean }) {
            return when (text) {
                "false" -> Parsed(false, 0)
                "true" -> Parsed(true, 1)
                else -> null
            }
        }
        if (prop is IntProperty || values.all { it is Int }) {
            val number = parseInt(text) ?: return null
            if (!values.contains(number)) return null
            return Parsed(number, number.toLong())
        }
        val idx = names.indexOf(text)
        if (idx < 0) return null
        val value = values[idx]
        val rank = rank(state, prop, value) ?: return null
        return Parsed(value, rank)
    }

    /** Strict integer parse of a block state property value. */
    fun parseInt(text: String): Int? {
        if (text.isEmpty()) return null
        var index = 0
        var negative = false
        val first = text[0]
        if (first == '+' || first == '-') {
            negative = first == '-'
            index++
            if (index >= text.length) return null
        }
        var value = 0L
        while (index < text.length) {
            val char = text[index++]
            val digit = Character.digit(char, 10)
            if (digit < 0) return null
            if (value > (2147483648L - digit) / 10L) return null
            value = value * 10 + digit
        }
        val signed = if (negative) -value else value
        if (signed < Int.MIN_VALUE.toLong() || signed > Int.MAX_VALUE.toLong()) return null
        return signed.toInt()
    }

    /** Parses an exact property value string against the block schema. */
    fun parseExact(state: BlockState, name: String, text: String): Any? {
        val parsed = parseProperty(state, name, text) ?: return null
        return parsed.value
    }

    /** Applies `minecraft:block_state` entries to [state]. */
    fun applyStateOverrides(state: BlockState, entries: Any?): BlockState {
        val list = entries as? List<*> ?: return state
        val values = LinkedHashMap<String, Any?>()
        for (entry in list) {
            val map = entry as? Map<*, *> ?: continue
            val name = map["name"] as? String ?: continue
            values[name] = map["value"]
        }
        var result = state
        for ((name, raw) in values) {
            val text = raw as? String ?: continue
            val property = property(state, name) ?: continue
            val parsed = parseProperty(state, name, text) ?: continue
            result = result.withProperties(property to parsed.value)
        }
        return result
    }

    /** Parses a namespaced identifier with the command argument rules, returning null when invalid. */
    fun normalizeIdentifier(value: String?): String? {
        if (value == null) return null
        return try {
            ResourceLocationUtil.identifier(value).toString()
        } catch (error: IllegalArgumentException) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Invalid resource location '$value': $error" }
            null
        }
    }

    /** Partial NBT matching: requested keys required recursively and unordered list matching. */
    fun partialNbt(expected: Any?, actual: Any?): Boolean {
        if (expected is Map<*, *>) {
            if (actual !is Map<*, *>) return false
            for ((key, value) in expected) {
                if (!actual.containsKey(key)) return false
                if (!partialNbt(value, actual[key])) return false
            }
            return true
        }
        if (expected is List<*>) {
            if (actual !is List<*>) return false
            if (expected.isEmpty()) return actual.isEmpty()
            if (actual.size < expected.size) return false
            for (element in expected) if (actual.none { partialNbt(element, it) }) return false
            return true
        }
        if (expected is ByteArray) return actual is ByteArray && expected.contentEquals(actual)
        if (expected is IntArray) return actual is IntArray && expected.contentEquals(actual)
        if (expected is LongArray) return actual is LongArray && expected.contentEquals(actual)
        if (expected is Float) return actual is Float && java.lang.Float.compare(expected, actual) == 0
        if (expected is Double) return actual is Double && java.lang.Double.compare(expected, actual) == 0
        if (expected is Byte) return actual is Byte && expected == actual
        if (expected is Short) return actual is Short && expected == actual
        if (expected is Int) return actual is Int && expected == actual
        if (expected is Long) return actual is Long && expected == actual
        if (expected is Boolean) return actual is Boolean && expected == actual
        if (expected is String) return actual is String && expected == actual
        return expected == actual
    }

    /** Exact typed equality for remembered block entity data. */
    fun exactNbt(a: Any?, b: Any?): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        if (a is Map<*, *> && b is Map<*, *>) {
            if (a.size != b.size) return false
            for ((key, value) in a) {
                if (!b.containsKey(key)) return false
                if (!exactNbt(value, b[key])) return false
            }
            return true
        }
        if (a is List<*> && b is List<*>) {
            if (a.size != b.size) return false
            for (index in a.indices) if (!exactNbt(a[index], b[index])) return false
            return true
        }
        if (a is ByteArray && b is ByteArray) return a.contentEquals(b)
        if (a is IntArray && b is IntArray) return a.contentEquals(b)
        if (a is LongArray && b is LongArray) return a.contentEquals(b)
        if (a is Float && b is Float) return java.lang.Float.compare(a, b) == 0
        if (a is Double && b is Double) return java.lang.Double.compare(a, b) == 0
        if (a::class != b::class) return false
        return a == b
    }

    /** Identity-aware component value comparison for stack equality. */
    fun sameComponentValue(a: Any?, b: Any?): Boolean = sameComponentValue(a, b, null, null)

    private fun sameComponentValue(a: Any?, b: Any?, markedA: DecodedPredicates?, markedB: DecodedPredicates?): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        val rawA = (a as? DecodedPredicates)?.raw ?: a
        val rawB = (b as? DecodedPredicates)?.raw ?: b
        val marksA = a as? DecodedPredicates ?: markedA
        val marksB = b as? DecodedPredicates ?: markedB
        if (rawA !== a || rawB !== b) return sameComponentValue(rawA, rawB, marksA, marksB)
        if (marksA?.isMarked(a) == true || marksB?.isMarked(b) == true) return false
        if (a is Map<*, *> && b is Map<*, *>) {
            // Potion effects ignore their nested hidden effect in component equality (protocol/item-components, Component patch).
            val effect = a["amplifier"] != null && a["duration"] != null && b["amplifier"] != null && b["duration"] != null
            val aKeys = a.keys.filter { !(effect && it == "hidden_effect") }
            val bKeys = b.keys.filter { !(effect && it == "hidden_effect") }
            if (aKeys.size != bKeys.size || !aKeys.toSet().containsAll(bKeys)) return false
            for (key in aKeys) if (!sameComponentValue(a[key], b[key], marksA, marksB)) return false
            return true
        }
        if (a is List<*> && b is List<*>) {
            if (a.size != b.size) return false
            for (index in a.indices) if (!sameComponentValue(a[index], b[index], marksA, marksB)) return false
            return true
        }
        if (a is ByteArray && b is ByteArray) return a.contentEquals(b)
        if (a is IntArray && b is IntArray) return a.contentEquals(b)
        if (a is LongArray && b is LongArray) return a.contentEquals(b)
        if (a is Float && b is Float) return a.toRawBits() == b.toRawBits() || (a.isNaN() && b.isNaN())
        if (a is Double && b is Double) return a.toRawBits() == b.toRawBits() || (a.isNaN() && b.isNaN())
        if (a is Codecs.IdSet && b is Codecs.IdSet) return sameIdSet(a, b)
        if (a::class != b::class) return false
        return a == b
    }

    private fun sameIdSet(a: Codecs.IdSet, b: Codecs.IdSet): Boolean {
        if (a.tag != null || b.tag != null) return a.tag == b.tag
        val ai = a.ids ?: return b.ids == null
        val bi = b.ids ?: return false
        return ai.contentEquals(bi)
    }

    fun sameBlockPredicateValue(a: Any?, b: Any?): Boolean =
        sameBlockPredicateValue(a, b, a as? DecodedPredicates, b as? DecodedPredicates)

    private fun sameBlockPredicateValue(a: Any?, b: Any?, markedA: DecodedPredicates?, markedB: DecodedPredicates?): Boolean {
        val rawA = (a as? DecodedPredicates)?.raw ?: a
        val rawB = (b as? DecodedPredicates)?.raw ?: b
        val marksA = a as? DecodedPredicates ?: markedA
        val marksB = b as? DecodedPredicates ?: markedB
        if (rawA === rawB) return true
        if (rawA == null || rawB == null) return false
        if (marksA?.isMarked(rawA) == true || marksB?.isMarked(rawB) == true) return false
        if (rawA is List<*> && rawB is List<*>) {
            if (rawA.size != rawB.size) return false
            for (index in rawA.indices) if (!sameBlockAlternative(rawA[index], rawB[index], marksA, marksB)) return false
            return true
        }
        if (rawA is Map<*, *> && rawB is Map<*, *>) return sameBlockAlternative(rawA, rawB, marksA, marksB)
        return sameComponentValue(rawA, rawB, marksA, marksB)
    }

    private fun sameBlockAlternative(a: Any?, b: Any?, markedA: DecodedPredicates?, markedB: DecodedPredicates?): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        if (markedA?.isMarked(a) == true || markedB?.isMarked(b) == true) return false
        if (a is Map<*, *> && b is Map<*, *>) {
            if (a.keys.size != b.keys.size || !a.keys.toSet().containsAll(b.keys)) return false
            for (key in a.keys) {
                val av = a[key]
                val bv = b[key]
                if (key == "predicates" && av is List<*> && bv is List<*>) {
                    if (!samePartialPredicates(av, bv, markedA, markedB)) return false
                } else if (!sameComponentValue(av, bv, markedA, markedB)) {
                    return false
                }
            }
            return true
        }
        return sameComponentValue(a, b, markedA, markedB)
    }

    private fun samePartialPredicates(a: List<*>, b: List<*>, markedA: DecodedPredicates?, markedB: DecodedPredicates?): Boolean {
        if (a === b) return true
        if (markedA?.isMarked(a) == true || markedB?.isMarked(b) == true) return false
        if (a.size != b.size) return false
        fun key(entry: Any?): Pair<Boolean, Int>? {
            val map = entry as? Map<*, *> ?: return null
            return Pair(map["direct"] as? Boolean ?: return null, (map["type"] as? Number)?.toInt() ?: return null)
        }
        val groupedA = a.map { key(it) to it }.sortedWith(compareBy({ it.first?.first ?: false }, { it.first?.second ?: -1 }))
        val groupedB = b.map { key(it) to it }.sortedWith(compareBy({ it.first?.first ?: false }, { it.first?.second ?: -1 }))
        for (index in groupedA.indices) {
            if (groupedA[index].first != groupedB[index].first) return false
            if (!sameBlockAlternative(groupedA[index].second, groupedB[index].second, markedA, markedB)) return false
        }
        return true
    }

    fun sameComponents(a: ItemComponents, b: ItemComponents): Boolean {
        if (a.removed != b.removed) return false
        if (a.added.keys != b.added.keys) return false
        for ((type, value) in a.added) {
            val other = b.added[type]
            if (type == InteractionComponents.CAN_BREAK || type == InteractionComponents.CAN_PLACE_ON) {
                val rawA = (value as? DecodedPredicates)?.raw ?: value
                val rawB = (other as? DecodedPredicates)?.raw ?: other
                if (!sameBlockPredicateValue(rawA, rawB, value as? DecodedPredicates, other as? DecodedPredicates)) return false
            } else if (!sameComponentValue(value, other)) {
                return false
            }
        }
        return true
    }

    fun sameStack(a: ItemStack?, b: ItemStack?): Boolean {
        if (a == null || b == null) return a == b
        if (a.item != b.item) return false
        return sameComponents(a.components, b.components)
    }

    /** A hash consistent with [sameComponents], excluding history and comparing predicate alternatives canonically. */
    fun hashComponent(type: ResourceLocation, value: Any?): Int {
        val raw = (value as? DecodedPredicates)?.raw ?: value
        return if (type == InteractionComponents.CAN_BREAK || type == InteractionComponents.CAN_PLACE_ON) {
            hashBlockPredicateValue(raw)
        } else {
            hashComponentValue(raw)
        }
    }

    private fun hashBlockPredicateValue(value: Any?): Int = when (value) {
        is List<*> -> value.fold(1) { hash, entry -> 31 * hash + hashBlockAlternative(entry) }
        is Map<*, *> -> hashBlockAlternative(value)
        else -> hashComponentValue(value)
    }

    private fun hashBlockAlternative(value: Any?): Int {
        if (value is Map<*, *>) {
            var hash = 0
            for ((key, child) in value) {
                val childHash = if (key == "predicates" && child is List<*>) {
                    child.sortedWith(compareBy({
                        val map = it as? Map<*, *>
                        map?.get("direct") as? Boolean ?: false
                    }, {
                        val map = it as? Map<*, *>
                        (map?.get("type") as? Number)?.toInt() ?: -1
                    })).fold(1) { acc, entry -> 31 * acc + hashBlockAlternative(entry) }
                } else {
                    hashComponentValue(child)
                }
                hash += key.hashCode() xor childHash
            }
            return hash
        }
        if (value is List<*>) return value.fold(1) { hash, entry -> 31 * hash + hashBlockAlternative(entry) }
        return hashComponentValue(value)
    }

    private fun hashComponentValue(value: Any?): Int = when (value) {
        null -> 0
        is DecodedPredicates -> hashComponentValue(value.raw)
        is Map<*, *> -> {
            // Must match sameComponentValue: potion effects ignore hidden_effect in component equality.
            val effect = value["amplifier"] != null && value["duration"] != null
            var hash = 0
            for ((key, child) in value) {
                if (effect && key == "hidden_effect") continue
                hash += key.hashCode() xor hashComponentValue(child)
            }
            hash
        }

        is List<*> -> value.fold(1) { hash, entry -> 31 * hash + hashComponentValue(entry) }
        is ByteArray -> value.contentHashCode()
        is IntArray -> value.contentHashCode()
        is LongArray -> value.contentHashCode()
        else -> value.hashCode()
    }
}
