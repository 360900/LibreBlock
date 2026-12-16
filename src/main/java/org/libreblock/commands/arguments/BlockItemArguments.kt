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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** Rule 77: block_state (3) and block_predicate (2). */
data class ParsedBlock(
    val id: ResourceLocation,
    val isTag: Boolean,
    val properties: Map<String, String>,
    val nbt: Map<String, Any>?,
)

class BlockArgumentType(
    val allowTags: Boolean,
) : CommandArgumentType<ParsedBlock> {

    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedBlock {
        val parser = BlockParser(reader, allowTags, context)
        return parser.parse()
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult {
        val reader = BrigadierReader(builder.input, builder.start)
        val parser = BlockParser(reader, allowTags, context)
        try {
            parser.parse()
        } catch (_: CommandSyntaxError) {
        }
        return parser.fillSuggestions(builder)
    }

    private class BlockParser(
        val reader: BrigadierReader,
        val allowTags: Boolean,
        val context: CommandParseContext,
    ) {
        private val argStart = reader.cursor
        private var isTag = false
        private var blockId: ResourceLocation = minecraft("")
        private var knownProps: Map<String, List<String>> = emptyMap()
        private val parsedProps = linkedMapOf<String, String>()
        private var parsedNbt: Map<String, Any>? = null
        private var suggester: (SuggestionCollector) -> SuggestionResult.Local = { suggestId(it.createOffset(argStart)) }

        fun parse(): ParsedBlock {
            try {
                if (reader.canRead() && reader.peek() == '#') {
                    if (!allowTags) {
                        throw CommandSyntaxError.at(reader, "argument.block.tag.disallowed")
                    }
                    isTag = true
                    reader.skip()
                    val tagStart = reader.cursor
                    val id = IdentifierReader.read(reader)
                    if (!context.registries.hasTagInParseGetters(CommandRegistryView.BLOCK_REGISTRY, id)) {
                        CommandSyntaxError.resetAndThrow(reader, tagStart, "arguments.block.tag.unknown", id.toString())
                    }
                    blockId = id
                } else {
                    val idStart = reader.cursor
                    val id = IdentifierReader.read(reader)
                    if (!context.registries.hasElementInParseGetters(CommandRegistryView.BLOCK_REGISTRY, id)) {
                        CommandSyntaxError.resetAndThrow(reader, idStart, "argument.block.id.invalid", id.toString())
                    }
                    blockId = id
                    knownProps = context.registries.blockProperties(id) ?: emptyMap()
                }

                val afterId = reader.cursor
                suggester = { suggestAfterId(it.createOffset(afterId)) }

                if (reader.canRead() && reader.peek() == '[') {
                    if (isTag) readTagProperties() else readConcreteProperties()
                }
                if (reader.canRead() && reader.peek() == '{') {
                    parsedNbt = SnbtGrammar.parseCompound(reader)
                    suggester = { SuggestionResult.EMPTY }
                }
                return ParsedBlock(blockId, isTag, parsedProps.toMap(), parsedNbt)
            } catch (e: CommandSyntaxError) {
                reader.cursor = argStart
                throw e
            }
        }

        private fun readConcreteProperties() {
            reader.skip()
            val afterOpen = reader.cursor
            suggester = { suggestConcretePropertyNames(it.createOffset(afterOpen), allowClose = true) }
            reader.skipWhitespace()
            while (reader.canRead() && reader.peek() != ']') {
                reader.skipWhitespace()
                val keyStart = reader.cursor
                suggester = { suggestConcretePropertyNames(it.createOffset(keyStart), allowClose = parsedProps.isEmpty()) }
                val key = reader.readString()
                val allowedValues = knownProps[key]
                    ?: CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.block.property.unknown", blockId.toString(), key)
                if (key in parsedProps) {
                    CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.block.property.duplicate", key, blockId.toString())
                }
                reader.skipWhitespace()
                val eqPos = reader.cursor
                suggester = { suggestStructural(it.createOffset(eqPos), "=") }
                if (!reader.canRead() || reader.peek() != '=') {
                    throw CommandSyntaxError.at(reader, "argument.block.property.novalue", key, blockId.toString())
                }
                reader.skip()
                reader.skipWhitespace()
                val valStart = reader.cursor
                suggester = { suggestPropertyValues(it.createOffset(valStart), allowedValues) }
                val value = reader.readString()
                if (value !in allowedValues) {
                    CommandSyntaxError.resetAndThrow(reader, valStart, "argument.block.property.invalid", blockId.toString(), value, key)
                }
                parsedProps[key] = value
                reader.skipWhitespace()
                val afterVal = reader.cursor
                suggester = { suggestNextConcreteProp(it.createOffset(afterVal)) }
                if (!reader.canRead()) break
                when (reader.peek()) {
                    ',' -> {
                        reader.skip()
                        val afterComma = reader.cursor
                        suggester = { suggestConcretePropertyNames(it.createOffset(afterComma), allowClose = false) }
                    }

                    ']' -> break
                    else -> throw CommandSyntaxError.at(reader, "argument.block.property.unclosed")
                }
            }
            if (reader.canRead() && reader.peek() == ']') {
                reader.skip()
                val afterClose = reader.cursor
                suggester = { suggestAfterProps(it.createOffset(afterClose)) }
            } else {
                throw CommandSyntaxError.at(reader, "argument.block.property.unclosed")
            }
        }

        private fun readTagProperties() {
            reader.skip()
            val afterOpen = reader.cursor
            suggester = { suggestTagPropertyNames(it.createOffset(afterOpen), allowClose = true) }
            reader.skipWhitespace()
            while (reader.canRead() && reader.peek() != ']') {
                reader.skipWhitespace()
                val keyStart = reader.cursor
                suggester = { suggestTagPropertyNames(it.createOffset(keyStart), allowClose = parsedProps.isEmpty()) }
                val key = reader.readString()
                if (key in parsedProps) {
                    CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.block.property.duplicate", key, "minecraft:")
                }
                reader.skipWhitespace()
                val eqPos = reader.cursor
                suggester = { suggestStructural(it.createOffset(eqPos), "=") }
                if (!reader.canRead() || reader.peek() != '=') {
                    CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.block.property.novalue", key, "minecraft:")
                }
                reader.skip()
                reader.skipWhitespace()
                val valStart = reader.cursor
                suggester = { suggestTagPropertyValues(it.createOffset(valStart), key) }
                val value = reader.readString()
                parsedProps[key] = value
                reader.skipWhitespace()
                val afterVal = reader.cursor
                suggester = { suggestNextTagProp(it.createOffset(afterVal)) }
                if (!reader.canRead()) {
                    CommandSyntaxError.resetAndThrow(reader, valStart, "argument.block.property.unclosed")
                }
                when (reader.peek()) {
                    ',' -> {
                        reader.skip()
                        val afterComma = reader.cursor
                        suggester = { suggestTagPropertyNames(it.createOffset(afterComma), allowClose = false) }
                    }

                    ']' -> break
                    else -> throw CommandSyntaxError.at(reader, "argument.block.property.unclosed")
                }
            }
            if (reader.canRead() && reader.peek() == ']') {
                reader.skip()
                val afterClose = reader.cursor
                suggester = { suggestAfterProps(it.createOffset(afterClose)) }
            } else {
                throw CommandSyntaxError.at(reader, "argument.block.property.unclosed")
            }
        }

        fun fillSuggestions(builder: SuggestionCollector): SuggestionResult.Local = suggester(builder)

        private fun suggestId(builder: SuggestionCollector): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            if (allowTags) {
                SuggestionMatcher.filterPrefixedIdentifiers(
                    context.registries.tagIds(CommandRegistryView.BLOCK_REGISTRY),
                    typed,
                    "#",
                ) { _, text -> builder.suggest(text) }
            }
            SuggestionMatcher.suggestIdentifiers(context.registries.elementIds(CommandRegistryView.BLOCK_REGISTRY), builder)
            return builder.build()
        }

        private fun suggestAfterId(builder: SuggestionCollector): SuggestionResult.Local {
            if (builder.remaining.isEmpty()) {
                val hasProps = if (isTag) {
                    tagBlocks().any { !context.registries.blockProperties(it).isNullOrEmpty() }
                } else {
                    knownProps.isNotEmpty()
                }
                val hasBe = if (isTag) {
                    tagBlocks().any { context.registries.blockHasBlockEntity(it) }
                } else {
                    context.registries.blockHasBlockEntity(blockId)
                }
                if (hasProps) builder.suggest("[")
                if (hasBe) builder.suggest("{")
            }
            return builder.build()
        }

        private fun suggestAfterProps(builder: SuggestionCollector): SuggestionResult.Local {
            if (builder.remaining.isEmpty()) {
                val hasBe = if (isTag) {
                    tagBlocks().any { context.registries.blockHasBlockEntity(it) }
                } else {
                    context.registries.blockHasBlockEntity(blockId)
                }
                if (hasBe) builder.suggest("{")
            }
            return builder.build()
        }

        private fun suggestConcretePropertyNames(builder: SuggestionCollector, allowClose: Boolean): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            if (allowClose && typed.isEmpty()) builder.suggest("]")
            for (key in knownProps.keys) {
                if (key !in parsedProps && key.lowercase().startsWith(typed)) {
                    builder.suggest("$key=")
                }
            }
            return builder.build()
        }

        private fun suggestTagPropertyNames(builder: SuggestionCollector, allowClose: Boolean): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            if (allowClose && typed.isEmpty()) builder.suggest("]")
            val keys = LinkedHashSet<String>()
            for (b in tagBlocks()) {
                context.registries.blockProperties(b)?.keys?.let { keys.addAll(it) }
            }
            for (key in keys) {
                if (key !in parsedProps && key.lowercase().startsWith(typed)) {
                    builder.suggest("$key=")
                }
            }
            return builder.build()
        }

        private fun suggestPropertyValues(builder: SuggestionCollector, values: List<String>): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            for (v in values) {
                if (v.lowercase().startsWith(typed)) builder.suggest(v)
            }
            return builder.build()
        }

        private fun suggestTagPropertyValues(builder: SuggestionCollector, key: String): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            val values = LinkedHashSet<String>()
            var hasUnused = false
            for (b in tagBlocks()) {
                val props = context.registries.blockProperties(b) ?: continue
                props[key]?.let { values.addAll(it) }
                if (props.keys.any { it != key && it !in parsedProps }) hasUnused = true
            }
            for (v in values) {
                if (v.lowercase().startsWith(typed)) builder.suggest(v)
            }
            if (hasUnused) builder.suggest(",")
            builder.suggest("]")
            return builder.build()
        }

        private fun suggestNextConcreteProp(builder: SuggestionCollector): SuggestionResult.Local {
            if (builder.remaining.isEmpty()) {
                if (knownProps.keys.any { it !in parsedProps }) builder.suggest(",")
                builder.suggest("]")
            }
            return builder.build()
        }

        private fun suggestNextTagProp(builder: SuggestionCollector): SuggestionResult.Local {
            if (builder.remaining.isEmpty()) {
                val hasUnused = tagBlocks().any { b ->
                    context.registries.blockProperties(b)?.keys?.any { it !in parsedProps } == true
                }
                if (hasUnused) builder.suggest(",")
                builder.suggest("]")
            }
            return builder.build()
        }

        private fun suggestStructural(builder: SuggestionCollector, char: String): SuggestionResult.Local {
            if (builder.remaining.isEmpty()) builder.suggest(char)
            return builder.build()
        }

        private fun tagBlocks(): Collection<ResourceLocation> =
            context.registries.blockTagBlocks(blockId) ?: emptyList()
    }
}

/** Rule 78: item_stack (28). */
data class ParsedItemStack(
    val itemId: ResourceLocation,
    val addedComponents: Map<ResourceLocation, Any>,
    val removedComponents: Set<ResourceLocation>,
)

object ItemStackArgumentType : CommandArgumentType<ParsedItemStack> {

    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedItemStack =
        Parser(reader, context).parse()

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult {
        val reader = BrigadierReader(builder.input, builder.start)
        val parser = Parser(reader, context)
        try {
            parser.parse()
        } catch (_: CommandSyntaxError) {
        }
        return parser.fillSuggestions(builder)
    }

    private class Parser(
        val reader: BrigadierReader,
        val context: CommandParseContext,
    ) {
        private val argStart = reader.cursor
        private val added = linkedMapOf<ResourceLocation, Any>()
        private val removed = linkedSetOf<ResourceLocation>()
        private val seen = mutableSetOf<ResourceLocation>()
        private var suggester: (SuggestionCollector) -> SuggestionResult.Local = {
            SuggestionMatcher.suggestIdentifiers(context.registries.elementIds(CommandRegistryView.ITEM_REGISTRY), it.createOffset(argStart))
        }

        fun parse(): ParsedItemStack {
            val idStart = reader.cursor
            val itemId = IdentifierReader.read(reader)
            if (!context.registries.hasElementInParseGetters(CommandRegistryView.ITEM_REGISTRY, itemId)) {
                CommandSyntaxError.resetAndThrow(reader, idStart, "argument.item.id.invalid", itemId.toString())
            }
            val afterId = reader.cursor
            suggester = { b ->
                val ob = b.createOffset(afterId)
                if (ob.remaining.isEmpty()) ob.suggest("[")
                ob.build()
            }
            if (reader.canRead() && reader.peek() == '[') {
                parseComponents()
            }
            return ParsedItemStack(itemId, added.toMap(), removed.toSet())
        }

        private fun parseComponents() {
            reader.skip()
            val afterOpen = reader.cursor
            suggester = { suggestComponentStart(it.createOffset(afterOpen), allowClose = true) }
            if (reader.canRead() && reader.peek() == ']') {
                throw CommandSyntaxError.at(reader, "arguments.item.component.expected")
            }
            while (reader.canRead()) {
                val entryStart = reader.cursor
                if (reader.peek() == '!') {
                    reader.skip()
                    val typeStart = reader.cursor
                    suggester = { suggestRemovedType(it.createOffset(typeStart)) }
                    val compId = readNonTransientComponentId(typeStart)
                    checkNotRepeated(compId)
                    removed += compId
                } else {
                    suggester = { suggestComponentStart(it.createOffset(entryStart), allowClose = false) }
                    val compId = readNonTransientComponentId(entryStart)
                    checkNotRepeated(compId)
                    val eqPos = reader.cursor
                    suggester = { b ->
                        val ob = b.createOffset(eqPos)
                        if (ob.remaining.isEmpty()) ob.suggest("=")
                        ob.build()
                    }
                    reader.expect('=')
                    val valStart = reader.cursor
                    suggester = { SnbtGrammar.suggest(it.createOffset(valStart)) }
                    val value = SnbtGrammar.parseValue(reader)
                    validateComponentValue(compId, value, valStart)
                    added[compId] = value
                }
                val afterEntry = reader.cursor
                suggester = { b ->
                    val ob = b.createOffset(afterEntry)
                    if (ob.remaining.isEmpty()) {
                        ob.suggest(",")
                        ob.suggest("]")
                    }
                    ob.build()
                }
                if (!reader.canRead()) break
                when (reader.peek()) {
                    ',' -> {
                        reader.skip()
                        val afterComma = reader.cursor
                        suggester = { suggestComponentStart(it.createOffset(afterComma), allowClose = true) }
                        if (!reader.canRead()) {
                            throw CommandSyntaxError.at(reader, "arguments.item.component.expected")
                        }
                        if (reader.peek() == ']') {
                            break
                        }
                    }

                    ']' -> break
                    else -> throw CommandSyntaxError.at(reader, "parsing.expected", "]")
                }
            }
            reader.expect(']')
            suggester = { SuggestionResult.EMPTY }
        }

        private fun readNonTransientComponentId(start: Int): ResourceLocation {
            val id = IdentifierReader.read(reader)
            val valid = context.registries.nonTransientComponentTypes()
            if (context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY)) {
                if (id !in valid) {
                    CommandSyntaxError.resetAndThrow(reader, start, "arguments.item.component.unknown", id.toString())
                }
            } else if (id.toString() in CommandRegistryView.TRANSIENT_COMPONENTS) {
                CommandSyntaxError.resetAndThrow(reader, start, "arguments.item.component.unknown", id.toString())
            }
            return id
        }

        private fun checkNotRepeated(id: ResourceLocation) {
            if (!seen.add(id)) {
                throw CommandSyntaxError.withoutPosition("arguments.item.component.repeated", id.toString())
            }
        }

        private fun validateComponentValue(id: ResourceLocation, value: Any, valueStart: Int) {
            val err = ItemComponentSnbtValidator.validate(id, value) ?: ComponentReferences.component(context.registries, id, value)
            if (err != null) {
                CommandSyntaxError.resetAndThrow(reader, valueStart, "arguments.item.component.malformed", id.toString(), err)
            }
        }

        fun fillSuggestions(builder: SuggestionCollector): SuggestionResult.Local = suggester(builder)

        private fun suggestComponentStart(builder: SuggestionCollector, allowClose: Boolean): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            if (typed.isEmpty()) {
                builder.suggest("!")
                if (allowClose) builder.suggest("]")
            }
            for (id in context.registries.nonTransientComponentTypes()) {
                if (id !in seen && SuggestionMatcher.matchesIdentifier(id, typed)) {
                    builder.suggest("${id}=")
                }
            }
            return builder.build()
        }

        private fun suggestRemovedType(builder: SuggestionCollector): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            for (id in context.registries.nonTransientComponentTypes()) {
                if (id !in seen && SuggestionMatcher.matchesIdentifier(id, typed)) {
                    builder.suggest(id.toString())
                }
            }
            return builder.build()
        }
    }
}

/** Basic SNBT structure validation for known item component types (rule 78/79). */
object ItemComponentSnbtValidator {
    fun validate(id: ResourceLocation, value: Any): String? = when (id.toString()) {
        "minecraft:max_stack_size" -> {
            val n = (value as? Number)?.toInt() ?: return "Not a number: $value"
            if (n !in 1..99) "Value must be within range [1;99]: $n" else null
        }

        "minecraft:max_damage" -> {
            val n = (value as? Number)?.toInt() ?: return "Not a number: $value"
            if (n < 1) "Value must be positive: $n" else null
        }

        "minecraft:enchantable" -> {
            val n = ((value as? Map<*, *>)?.get("value") as? Number)?.toInt() ?: return "Missing value: $value"
            if (n < 1) "Value must be positive: $n" else null
        }

        "minecraft:damage", "minecraft:repair_cost" -> {
            val n = (value as? Number)?.toInt() ?: return "Not a number: $value"
            if (n < 0) "Value must be non-negative: $n" else null
        }

        "minecraft:ominous_bottle_amplifier" -> {
            val n = (value as? Number)?.toInt() ?: return "Not a number: $value"
            if (n !in 0..4) "Value must be within range [0;4]: $n" else null
        }

        "minecraft:custom_name", "minecraft:item_name" -> {
            if (value !is String && value !is Map<*, *> && value !is List<*>) "Invalid text component: $value" else null
        }

        "minecraft:lore" -> {
            val lines = value as? List<*> ?: return "Not a list: $value"
            if (lines.size > 256) return "List too large: ${lines.size}"
            for (line in lines) if (line !is String && line !is Map<*, *> && line !is List<*>) return "Invalid text component: $line"
            null
        }

        "minecraft:enchantments", "minecraft:stored_enchantments" -> {
            val map = value as? Map<*, *> ?: return "Not a map: $value"
            for ((key, raw) in map) {
                if (key !is String) return "Invalid enchantment id: $key"
                if (raw is Float || raw is Double) return "Not an integer: $raw"
                val level = (raw as? Number)?.toInt() ?: return "Not a number: $raw"
                if (level !in 1..255) return "Value must be within range [1;255]: $level"
            }
            null
        }

        "minecraft:dyed_color" -> when (value) {
            is Int -> null
            is List<*> -> if (value.size == 3 && value.all { it is Number }) null else "Not an int or a list of three floats: $value"
            else -> "Not an int or a list of three floats: $value"
        }

        "minecraft:rarity" -> if (value !in listOf("common", "uncommon", "rare", "epic")) "Unknown rarity: $value" else null

        "minecraft:custom_data" -> {
            if (value !is Map<*, *> && value !is String) "Not a compound or SNBT string: $value" else null
        }

        "minecraft:unbreakable", "minecraft:glider", "minecraft:intangible_projectile", "minecraft:waxed" -> {
            if (value !is Map<*, *>) "Not a map: $value" else null
        }

        else -> null
    }
}

/** Rule 79: item_predicate (25), using the packrat grammar engine (rule 64). */
data class ParsedItemPredicate(
    val target: ItemPredicateTarget,
    val conditions: List<List<ItemPredicateAlternative>>,
)

sealed interface ItemPredicateTarget {
    data class Element(val id: ResourceLocation) : ItemPredicateTarget
    data class Tag(val id: ResourceLocation) : ItemPredicateTarget
    data object AnyItem : ItemPredicateTarget
}

data class ItemPredicateAlternative(
    val negated: Boolean,
    val test: ItemPredicateTest,
)

sealed interface ItemPredicateTest {
    data class ComponentMatch(val id: ResourceLocation, val value: Any) : ItemPredicateTest
    data class SubPredicate(val id: ResourceLocation, val value: Any) : ItemPredicateTest
    data class Presence(val id: ResourceLocation) : ItemPredicateTest
}

object ItemPredicateArgumentType : CommandArgumentType<ParsedItemPredicate> {
    private val COUNT_ID = minecraft("count")

    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedItemPredicate {
        val state = GrammarState(reader)
        val result = parseInternal(state, context)
        if (result != null) return result
        throw state.firstError() ?: CommandSyntaxError.at(reader, "argument.item.id.invalid", "")
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult {
        val reader = BrigadierReader(builder.input, builder.start)
        val state = GrammarState(reader)
        parseInternal(state, context)
        return state.collectSuggestions(builder)
    }

    private fun parseInternal(state: GrammarState, context: CommandParseContext): ParsedItemPredicate? {
        val reader = state.reader
        val target = parseTarget(state, context) ?: return null
        val saved = reader.cursor
        reader.skipWhitespace()
        val conditions = if (reader.peekOrNull() == '[') {
            parseConditions(state, context) ?: return null
        } else {
            reader.cursor = saved
            emptyList()
        }
        return ParsedItemPredicate(target, conditions)
    }

    private fun parseTarget(state: GrammarState, context: CommandParseContext): ItemPredicateTarget? {
        val reader = state.reader
        return state.choice(
            {
                state.terminalChar('*') ?: return@choice null
                ItemPredicateTarget.AnyItem
            },
            {
                state.terminalChar('#') ?: return@choice null
                state.cut()
                val tagStart = reader.cursor
                val id = try {
                    IdentifierReader.readNonEmpty(reader)
                } catch (e: CommandSyntaxError) {
                    state.recordError(tagStart, e) {
                        context.registries.tagIds(CommandRegistryView.ITEM_REGISTRY).map { it.toString() }
                    }
                    return@choice null
                }
                if (!context.registries.hasTagInParseGetters(CommandRegistryView.ITEM_REGISTRY, id)) {
                    state.recordError(tagStart, "arguments.item.tag.unknown", id.toString()) {
                        context.registries.tagIds(CommandRegistryView.ITEM_REGISTRY).map { it.toString() }
                    }
                    reader.cursor = tagStart
                    return@choice null
                }
                ItemPredicateTarget.Tag(id)
            },
            {
                val idStart = reader.cursor
                val id = try {
                    IdentifierReader.readNonEmpty(reader)
                } catch (e: CommandSyntaxError) {
                    state.recordError(idStart, e) {
                        val list = mutableListOf("#", "*")
                        context.registries.elementIds(CommandRegistryView.ITEM_REGISTRY).mapTo(list) { it.toString() }
                        list
                    }
                    return@choice null
                }
                if (!context.registries.hasElementInParseGetters(CommandRegistryView.ITEM_REGISTRY, id)) {
                    state.recordError(idStart, "argument.item.id.invalid", id.toString()) {
                        val list = mutableListOf("#", "*")
                        context.registries.elementIds(CommandRegistryView.ITEM_REGISTRY).mapTo(list) { it.toString() }
                        list
                    }
                    reader.cursor = idStart
                    return@choice null
                }
                ItemPredicateTarget.Element(id)
            },
        )
    }

    private fun parseConditions(state: GrammarState, context: CommandParseContext): List<List<ItemPredicateAlternative>>? {
        val reader = state.reader
        state.terminalChar('[') ?: return null
        state.cut()
        val conditions = mutableListOf<List<ItemPredicateAlternative>>()
        val conditionsStart = reader.cursor
        reader.skipWhitespace()
        if (reader.peekOrNull() != ']') {
            while (true) {
                val alts = parseDisjunction(state, context)
                if (alts == null) {
                    if (conditions.isEmpty()) {
                        reader.cursor = conditionsStart
                        state.terminalChar(']')
                    }
                    return null
                }
                conditions += alts
                reader.skipWhitespace()
                if (reader.peekOrNull() == ',') {
                    reader.skip()
                    continue
                }
                break
            }
        }
        state.terminalChar(']') ?: return null
        return conditions
    }

    private fun parseDisjunction(state: GrammarState, context: CommandParseContext): List<ItemPredicateAlternative>? {
        val reader = state.reader
        val alts = mutableListOf<ItemPredicateAlternative>()
        while (true) {
            val alt = parseAlternative(state, context) ?: return null
            alts += alt
            reader.skipWhitespace()
            if (reader.peekOrNull() == '|') {
                reader.skip()
                continue
            }
            break
        }
        return alts
    }

    private fun parseAlternative(state: GrammarState, context: CommandParseContext): ItemPredicateAlternative? {
        val negated = state.optional { state.terminalChar('!') } != null
        val test = parseTest(state, context) ?: return null
        return ItemPredicateAlternative(negated, test)
    }

    private fun testNameSuggestions(context: CommandParseContext): List<String> {
        val out = LinkedHashSet<String>()
        out += COUNT_ID.toString()
        context.registries.dataComponentPredicateTypes().mapTo(out) { it.toString() }
        context.registries.nonTransientComponentTypes().mapTo(out) { it.toString() }
        return out.toList()
    }

    private fun parseTest(state: GrammarState, context: CommandParseContext): ItemPredicateTest? {
        val reader = state.reader
        reader.skipWhitespace()
        val nameStart = reader.cursor
        val id = try {
            IdentifierReader.readNonEmpty(reader)
        } catch (e: CommandSyntaxError) {
            state.recordError(nameStart, e) { testNameSuggestions(context) }
            return null
        }

        reader.skipWhitespace()
        val op = reader.peekOrNull()
        return when (op) {
            '=' -> {
                reader.skip()
                state.cut()
                if (!isValidComponentForExactOrPresence(id, context)) {
                    state.recordError(nameStart, "arguments.item.component.unknown", id.toString())
                    return null
                }
                val valStart = reader.cursor
                val value = try {
                    SnbtGrammar.parseValue(reader)
                } catch (e: CommandSyntaxError) {
                    state.recordError(e.position.takeIf { it >= 0 } ?: valStart, e)
                    return null
                }
                val err = ItemComponentSnbtValidator.validate(id, value) ?: ComponentReferences.component(context.registries, id, value)
                if (err != null) {
                    state.recordError(valStart, "arguments.item.component.malformed", id.toString(), err)
                    return null
                }
                ItemPredicateTest.ComponentMatch(id, value)
            }

            '~' -> {
                reader.skip()
                state.cut()
                val isCount = id == COUNT_ID
                val hasPredReg = context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY)
                val isPred = hasPredReg && id in context.registries.dataComponentPredicateTypes()
                val hasCompReg = context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY)
                val isAnyComp = !hasCompReg || id in context.registries.allComponentTypes()
                if (!isCount && !isPred && !isAnyComp) {
                    state.recordError(nameStart, "arguments.item.predicate.unknown", id.toString())
                    return null
                }
                val valStart = reader.cursor
                val value = try {
                    SnbtGrammar.parseValue(reader)
                } catch (e: CommandSyntaxError) {
                    state.recordError(e.position.takeIf { it >= 0 } ?: valStart, e)
                    return null
                }
                if (!isCount && !isPred) {
                    if (value !is Map<*, *> || value.isNotEmpty()) {
                        state.recordError(valStart, "arguments.item.predicate.malformed", id.toString(), "Expected empty compound")
                        return null
                    }
                }
                ComponentReferences.predicate(context.registries, id, value)?.let {
                    state.recordError(valStart, "arguments.item.predicate.malformed", id.toString(), it)
                    return null
                }
                ItemPredicateTest.SubPredicate(id, value)
            }

            else -> {
                if (!isValidComponentForExactOrPresence(id, context)) {
                    state.recordError(nameStart, "arguments.item.component.unknown", id.toString())
                    return null
                }
                ItemPredicateTest.Presence(id)
            }
        }
    }

    private fun isValidComponentForExactOrPresence(id: ResourceLocation, context: CommandParseContext): Boolean {
        if (id == COUNT_ID) return true
        if (context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY)) {
            return id in context.registries.nonTransientComponentTypes()
        }
        return id.toString() !in CommandRegistryView.TRANSIENT_COMPONENTS
    }
}

/** Rule 80: function (17). */
data class ParsedFunction(val id: ResourceLocation, val isTag: Boolean)

object FunctionArgumentType : CommandArgumentType<ParsedFunction> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedFunction {
        return if (reader.canRead() && reader.peek() == '#') {
            reader.skip()
            ParsedFunction(IdentifierReader.read(reader), isTag = true)
        } else {
            ParsedFunction(IdentifierReader.read(reader), isTag = false)
        }
    }
}

/** Rule 81: particle (40). */
data class ParsedParticle(val type: ResourceLocation, val options: Map<String, Any>)

object ParticleArgumentType : CommandArgumentType<ParsedParticle> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedParticle {
        val id = IdentifierReader.read(reader)
        if (!context.registries.hasElementInParseGetters(CommandRegistryView.PARTICLE_TYPE_REGISTRY, id)) {
            throw CommandSyntaxError.at(reader, "particle.notFound", id.toString())
        }
        val options = if (reader.canRead() && reader.peek() == '{') {
            SnbtGrammar.parseCompound(reader)
        } else {
            emptyMap()
        }
        try {
            return ParsedParticle(id, ParticleOptions.decode(id, options, context.registries))
        } catch (error: ParticleOptions.Invalid) {
            throw CommandSyntaxError.withoutPosition("particle.invalidOptions", error.message ?: "")
        }
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestRegistry(
            CommandRegistryView.PARTICLE_TYPE_REGISTRY,
            RegistrySuggestionKind.ELEMENTS,
            context,
            builder,
        )
}
