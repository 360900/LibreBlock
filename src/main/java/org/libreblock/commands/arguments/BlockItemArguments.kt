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

import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.container.stack.DefaultComponentReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.util.nbt.Snbt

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
                    val id = IdentifierReader.read(reader)
                    if (!context.registries.hasTagInParseGetters(CommandRegistryView.BLOCK_REGISTRY, id)) {
                        CommandSyntaxError.resetAndThrow(reader, argStart, "arguments.block.tag.unknown", id.toString())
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

        /** Reads a string; an unfinished quote is completed where the reader stopped. */
        private fun readString(suggest: (SuggestionCollector) -> SuggestionResult.Local): String = try {
            reader.readString()
        } catch (error: CommandSyntaxError) {
            val stopped = reader.cursor
            suggester = { suggest(it.createOffset(stopped)) }
            throw error
        }

        private fun readConcreteProperties() {
            reader.skip()
            reader.skipWhitespace()
            val afterOpen = reader.cursor
            suggester = { suggestConcretePropertyNames(it.createOffset(afterOpen), allowClose = true) }
            while (reader.canRead() && reader.peek() != ']') {
                reader.skipWhitespace()
                val keyStart = reader.cursor
                val suggestKey = { b: SuggestionCollector -> suggestConcretePropertyNames(b, allowClose = parsedProps.isEmpty()) }
                suggester = { suggestKey(it.createOffset(keyStart)) }
                val key = readString(suggestKey)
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
                val suggestValue = { b: SuggestionCollector -> b.suggestValues(allowedValues).build() }
                suggester = { suggestValue(it.createOffset(valStart)) }
                val value = readString(suggestValue)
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
            reader.skipWhitespace()
            val afterOpen = reader.cursor
            suggester = { suggestTagPropertyNames(it.createOffset(afterOpen), allowClose = true) }
            while (reader.canRead() && reader.peek() != ']') {
                reader.skipWhitespace()
                val keyStart = reader.cursor
                val suggestKey = { b: SuggestionCollector -> suggestTagPropertyNames(b, allowClose = parsedProps.isEmpty()) }
                suggester = { suggestKey(it.createOffset(keyStart)) }
                val key = readString(suggestKey)
                if (key in parsedProps) {
                    CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.block.property.duplicate", key, "minecraft:")
                }
                reader.skipWhitespace()
                if (!reader.canRead() || reader.peek() != '=') {
                    CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.block.property.novalue", key, "minecraft:")
                }
                reader.skip()
                reader.skipWhitespace()
                val valStart = reader.cursor
                suggester = { suggestTagPropertyValues(it.createOffset(valStart), key) }
                val value = readString { suggestTagPropertyValues(it, key) }
                parsedProps[key] = value
                reader.skipWhitespace()
                if (!reader.canRead()) {
                    CommandSyntaxError.resetAndThrow(reader, valStart, "argument.block.property.unclosed")
                }
                val afterVal = reader.cursor
                suggester = { suggestTagPropertyValues(it.createOffset(afterVal), key) }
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

        private fun suggestTagPropertyValues(builder: SuggestionCollector, key: String): SuggestionResult.Local {
            val values = LinkedHashSet<String>()
            var hasUnused = false
            for (b in tagBlocks()) {
                val props = context.registries.blockProperties(b) ?: continue
                props[key]?.let { values.addAll(it) }
                if (props.keys.any { it !in parsedProps }) hasUnused = true
            }
            builder.suggestValues(values)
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
            suggester = { suggestComponentStart(it.createOffset(afterOpen)) }
            while (reader.canRead() && reader.peek() != ']') {
                reader.skipWhitespace()
                val entryStart = reader.cursor
                if (reader.peekOrNull() == '!') {
                    reader.skip()
                    val typeStart = reader.cursor
                    suggester = { suggestRemovedType(it.createOffset(typeStart)) }
                    val compId = readNonTransientComponentId(typeStart)
                    checkNotRepeated(compId, ::suggestRemovedType)
                    removed += compId
                } else {
                    suggester = { suggestComponentStart(it.createOffset(entryStart)) }
                    val compId = readNonTransientComponentId(entryStart)
                    checkNotRepeated(compId, ::suggestComponentStart)
                    reader.skipWhitespace()
                    val eqPos = reader.cursor
                    suggester = { b ->
                        val ob = b.createOffset(eqPos)
                        if (ob.remaining.isEmpty()) ob.suggest("=")
                        ob.build()
                    }
                    reader.expect('=')
                    val valStart = reader.cursor
                    suggester = { SuggestionResult.EMPTY }
                    val value = SnbtGrammar.parseValue(reader)
                    validateComponentValue(compId, value, valStart)
                    added[compId] = value
                }
                reader.skipWhitespace()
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
                        reader.skipWhitespace()
                        val afterComma = reader.cursor
                        suggester = { suggestComponentStart(it.createOffset(afterComma)) }
                        if (!reader.canRead()) {
                            throw CommandSyntaxError.at(reader, "arguments.item.component.expected")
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
            if (!reader.canRead()) throw CommandSyntaxError.at(reader, "arguments.item.component.expected")
            val id = IdentifierReader.read(reader)
            val valid = context.registries.nonTransientComponentTypes()
            val known = if (context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY)) {
                id in valid
            } else {
                id.path.isNotEmpty() && id.toString() !in CommandRegistryView.TRANSIENT_COMPONENTS
            }
            if (!known) {
                CommandSyntaxError.resetAndThrow(reader, start, "arguments.item.component.unknown", id.toString())
            }
            return id
        }

        private fun checkNotRepeated(id: ResourceLocation, suggest: (SuggestionCollector) -> SuggestionResult.Local) {
            if (!seen.add(id)) {
                val afterType = reader.cursor
                suggester = { suggest(it.createOffset(afterType)) }
                throw CommandSyntaxError.withoutPosition("arguments.item.component.repeated", id.toString())
            }
        }

        private fun validateComponentValue(id: ResourceLocation, value: Any, valueStart: Int) {
            val err = ComponentReferences.component(context.registries, id, value) ?: ItemComponentSnbtValidator.validate(id, value)
            if (err != null) {
                CommandSyntaxError.resetAndThrow(reader, valueStart, "arguments.item.component.malformed", id.toString(), err)
            }
        }

        fun fillSuggestions(builder: SuggestionCollector): SuggestionResult.Local = suggester(builder)

        private fun suggestComponentStart(builder: SuggestionCollector): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            builder.suggest("!")
            for (id in context.registries.nonTransientComponentTypes()) {
                if (SuggestionMatcher.matchesIdentifier(id, typed)) {
                    builder.suggest("${id}=")
                }
            }
            return builder.build()
        }

        private fun suggestRemovedType(builder: SuggestionCollector): SuggestionResult.Local {
            val typed = builder.remainingLowercase
            for (id in context.registries.nonTransientComponentTypes()) {
                if (SuggestionMatcher.matchesIdentifier(id, typed)) {
                    builder.suggest(id.toString())
                }
            }
            return builder.build()
        }
    }
}

/** What a decoder says about [value]; the runtime's own errors (a failed cast, a missing entry) name classes, so they only say that the value is invalid. */
internal fun decodeMessage(error: Exception, value: Any?): String = when (error) {
    is ClassCastException, is NullPointerException, is IndexOutOfBoundsException, is NoSuchElementException, is NumberFormatException -> null
    else -> error.message
} ?: "Invalid value: $value"

/** Validates a component value in SNBT data form through the shared data-form readers. */
object ItemComponentSnbtValidator {
    private val COUNT = minecraft("count")

    internal fun ensureAssets() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
    }

    private fun validateDecoded(id: ResourceLocation, value: Any) {
        ensureAssets()
        val reader = DefaultComponentReader(null, keepNames = true, aliases = true)
        val decoded = try {
            ComponentDataFormReader.read(id, value, reader)
        } catch (_: ComponentDataFormReader.UnsupportedComponent) {
            return
        }
        ComponentDataForm.of(id, decoded, null)
    }

    /** The error text of [value] read as the partial predicate data form of predicate type [id], null when it reads. */
    fun validatePredicate(id: ResourceLocation, value: Any): String? = try {
        if (id == COUNT) {
            DataFormCodec.itemPredicate(mapOf("count" to value), null, aliases = true)
        } else {
            ensureAssets()
            DataFormCodec.partialPredicate(id.toString(), value, null, aliases = true)
        }
        null
    } catch (error: Exception) {
        decodeMessage(error, value)
    }

    fun validate(id: ResourceLocation, value: Any): String? = try {
        when {
            id == COUNT -> {
                if (value !is Number) throw IllegalArgumentException("Not a number")
            }
            else -> TextComponentDecoder.strict { validateDecoded(id, value) }
        }
        null
    } catch (error: Exception) {
        decodeMessage(error, value)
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
        if (parseInternal(state, context) != null && state.furthestErrorPos < reader.cursor) return SuggestionResult.EMPTY
        return state.collectSuggestions(builder)
    }

    private fun parseInternal(state: GrammarState, context: CommandParseContext): ParsedItemPredicate? {
        val reader = state.reader
        val target = parseTarget(state, context) ?: return null
        val saved = reader.cursor
        val conditions = if (state.terminalChar('[') != null) {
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
                reader.skipWhitespace()
                val idStart = reader.cursor
                val id = try {
                    IdentifierReader.readNonEmpty(reader)
                } catch (e: CommandSyntaxError) {
                    state.recordError(idStart, e, { context.registries.elementIds(CommandRegistryView.ITEM_REGISTRY) }) { listOf("#", "*") }
                    return@choice null
                }
                if (!context.registries.hasElementInParseGetters(CommandRegistryView.ITEM_REGISTRY, id)) {
                    val error = CommandSyntaxError.at(reader, "argument.item.id.invalid", id.toString())
                    state.recordError(idStart, error, { context.registries.elementIds(CommandRegistryView.ITEM_REGISTRY) }) { listOf("#", "*") }
                    reader.cursor = idStart
                    return@choice null
                }
                ItemPredicateTarget.Element(id)
            },
            {
                state.terminalChar('#') ?: return@choice null
                state.cut()
                reader.skipWhitespace()
                val tagStart = reader.cursor
                val id = try {
                    IdentifierReader.readNonEmpty(reader)
                } catch (e: CommandSyntaxError) {
                    state.recordError(tagStart, e, identifiers = { context.registries.tagIds(CommandRegistryView.ITEM_REGISTRY) })
                    return@choice null
                }
                if (!context.registries.hasTagInParseGetters(CommandRegistryView.ITEM_REGISTRY, id)) {
                    val error = CommandSyntaxError.at(reader, "arguments.item.tag.unknown", id.toString())
                    state.recordError(tagStart, error, identifiers = { context.registries.tagIds(CommandRegistryView.ITEM_REGISTRY) })
                    reader.cursor = tagStart
                    return@choice null
                }
                ItemPredicateTarget.Tag(id)
            },
            {
                state.terminalChar('*') ?: return@choice null
                ItemPredicateTarget.AnyItem
            },
        )
    }

    private fun parseConditions(state: GrammarState, context: CommandParseContext): List<List<ItemPredicateAlternative>>? {
        val reader = state.reader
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
                if (state.terminalChar(',') != null) {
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
            if (state.terminalChar('|') != null) {
                continue
            }
            break
        }
        return alts
    }

    private fun parseAlternative(state: GrammarState, context: CommandParseContext): ItemPredicateAlternative? = state.choice(
        { parseTest(state, context)?.let { ItemPredicateAlternative(false, it) } },
        { state.terminalChar('!')?.let { parseTest(state, context) }?.let { ItemPredicateAlternative(true, it) } },
    )

    private fun testNames(context: CommandParseContext): Collection<ResourceLocation> {
        val out = LinkedHashSet<ResourceLocation>()
        out += COUNT_ID
        out += context.registries.dataComponentPredicateTypes()
        out += context.registries.nonTransientComponentTypes()
        return out
    }

    private fun parseTest(state: GrammarState, context: CommandParseContext): ItemPredicateTest? {
        val reader = state.reader
        reader.skipWhitespace()
        val nameStart = reader.cursor
        val id = try {
            IdentifierReader.readNonEmpty(reader)
        } catch (e: CommandSyntaxError) {
            state.recordError(nameStart, e, identifiers = { testNames(context) })
            return null
        }

        val nameEnd = reader.cursor
        val isCount = id == COUNT_ID
        val hasPredReg = context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY)
        val isPred = hasPredReg && id in context.registries.dataComponentPredicateTypes()
        val hasCompReg = context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY)
        val isAnyComp = if (hasCompReg) id in context.registries.allComponentTypes() else id.path.isNotEmpty()
        val validComponent = isValidComponentForExactOrPresence(id, context)
        if (!validComponent && !isCount && !isPred && !isAnyComp) {
            val error = CommandSyntaxError.at(reader.input, nameEnd, "arguments.item.component.unknown", id.toString())
            state.recordError(nameStart, error, identifiers = { testNames(context) })
            return null
        }
        return state.choice(
            {
                if (!validComponent) return@choice null
                state.terminalChar('=') ?: return@choice null
                state.cut()
                val valStart = reader.cursor
                val value = try {
                    SnbtGrammar.parseValue(reader)
                } catch (e: CommandSyntaxError) {
                    state.recordError(e.position.takeIf { it >= 0 } ?: valStart, e)
                    return@choice null
                }
                val err = ComponentReferences.component(context.registries, id, value) ?: ItemComponentSnbtValidator.validate(id, value)
                if (err != null) {
                    state.recordError(valStart, CommandSyntaxError.at(reader, "arguments.item.component.malformed", id.toString(), err))
                    return@choice null
                }
                ItemPredicateTest.ComponentMatch(id, value)
            },
            {
                state.terminalChar('~') ?: return@choice null
                state.cut()
                val valStart = reader.cursor
                val value = try {
                    SnbtGrammar.parseValue(reader)
                } catch (e: CommandSyntaxError) {
                    state.recordError(e.position.takeIf { it >= 0 } ?: valStart, e)
                    return@choice null
                }
                if (!isCount && !isPred) {
                    if (value !is Map<*, *>) {
                        val error = CommandSyntaxError.at(reader, "arguments.item.predicate.malformed", id.toString(), "Not a map: ${Snbt.write(value)}")
                        state.recordError(valStart, error)
                        return@choice null
                    }
                }
                val err = (if (isCount || isPred) ItemComponentSnbtValidator.validatePredicate(id, value) else null)
                    ?: ComponentReferences.predicate(context.registries, id, value)
                err?.let {
                    state.recordError(valStart, CommandSyntaxError.at(reader, "arguments.item.predicate.malformed", id.toString(), it))
                    return@choice null
                }
                ItemPredicateTest.SubPredicate(id, value)
            },
            { if (validComponent) ItemPredicateTest.Presence(id) else null },
        )
    }

    private fun isValidComponentForExactOrPresence(id: ResourceLocation, context: CommandParseContext): Boolean {
        if (id == COUNT_ID) return true
        if (context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY)) {
            return id in context.registries.nonTransientComponentTypes()
        }
        return id.path.isNotEmpty() && id.toString() !in CommandRegistryView.TRANSIENT_COMPONENTS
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
