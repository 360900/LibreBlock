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

import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import java.util.Locale
import java.util.UUID

/** Rules 52 to 63: Entity selector parser and suggestion provider. */
data class ParsedEntitySelector(
    val maxResults: Int,
    val includesEntities: Boolean,
    val isSelf: Boolean,
    val selectorType: Char?,
    val playerName: String? = null,
    val entityUuid: UUID? = null,
)

class EntitySelectorParser(
    val reader: BrigadierReader,
    val allowSelectors: Boolean,
    val context: CommandParseContext,
) {
    enum class InvertibleState { NONE, SINGLE, MULTIPLE }

    private var maxResults: Int = 1
    private var includesEntities: Boolean = false
    private var isSelf: Boolean = false
    private var selectorType: Char? = null
    private var playerName: String? = null
    private var entityUuid: UUID? = null
    private var startPosition: Int = reader.cursor

    private var hasDistance = false
    private var hasLevel = false
    private var hasX = false
    private var hasY = false
    private var hasZ = false
    private var hasDx = false
    private var hasDy = false
    private var hasDz = false
    private var hasXRot = false
    private var hasYRot = false
    private var hasLimit = false
    private var hasSort = false
    private var hasScores = false
    private var hasAdvancements = false

    private var nameState = InvertibleState.NONE
    private var gamemodeState = InvertibleState.NONE
    private var teamState = InvertibleState.NONE
    private var typeState = InvertibleState.NONE
    private val seenTypeTags = mutableSetOf<ResourceLocation>()

    private var suggestionsProvider: (SuggestionCollector, (SuggestionCollector) -> Unit) -> SuggestionResult.Local =
        { builder, nameSuggester -> suggestNameOrSelector(builder, nameSuggester) }

    fun parse(): ParsedEntitySelector {
        startPosition = reader.cursor
        suggestionsProvider = { b, names -> suggestNameOrSelector(b, names) }
        if (reader.canRead() && reader.peek() == '@') {
            if (!allowSelectors) {
                throw CommandSyntaxError.at(reader, "argument.entity.selector.not_allowed")
            }
            parseSelector()
        } else {
            parseNameOrUuid()
        }
        return ParsedEntitySelector(
            maxResults = maxResults,
            includesEntities = includesEntities,
            isSelf = isSelf,
            selectorType = selectorType,
            playerName = playerName,
            entityUuid = entityUuid,
        )
    }

    private fun parseSelector() {
        val atPos = reader.cursor
        suggestionsProvider = { b, _ -> suggestSelector(b.createOffset(atPos)) }
        reader.skip()
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.entity.selector.missing")
        }
        val typeStart = reader.cursor
        val type = reader.read()
        when (type) {
            'a' -> {
                maxResults = Int.MAX_VALUE
                includesEntities = false
                isSelf = false
            }

            'e' -> {
                maxResults = Int.MAX_VALUE
                includesEntities = true
                isSelf = false
            }

            'n' -> {
                maxResults = 1
                includesEntities = true
                isSelf = false
            }

            'p', 'r' -> {
                maxResults = 1
                includesEntities = false
                isSelf = false
            }

            's' -> {
                maxResults = 1
                includesEntities = true
                isSelf = true
            }

            else -> CommandSyntaxError.resetAndThrow(reader, typeStart, "argument.entity.selector.unknown", "@$type")
        }
        selectorType = type
        val afterTypePos = reader.cursor
        suggestionsProvider = { b, _ -> suggestOpenOptions(b.createOffset(afterTypePos)) }
        if (reader.canRead() && reader.peek() == '[') {
            reader.skip()
            parseOptions()
        }
    }

    private fun parseNameOrUuid() {
        if (reader.canRead()) {
            suggestionsProvider = { b, names -> suggestNameOnly(b.createOffset(startPosition), names) }
        }
        val raw = reader.readString()
        val parsedUuid = try {
            UUID.fromString(raw)
        } catch (_: IllegalArgumentException) {
            null
        }
        if (parsedUuid != null) {
            entityUuid = parsedUuid
            includesEntities = true
            maxResults = 1
            return
        }
        if (raw.isEmpty() || raw.length > MAX_PLAYER_NAME_LENGTH) {
            CommandSyntaxError.resetAndThrow(reader, startPosition, "argument.entity.invalid")
        }
        playerName = raw
        includesEntities = false
        maxResults = 1
    }

    private fun parseOptions() {
        val afterOpenPos = reader.cursor
        suggestionsProvider = { b, _ -> suggestOptionNames(b.createOffset(afterOpenPos)) }
        reader.skipWhitespace()
        while (reader.canRead() && reader.peek() != ']') {
            reader.skipWhitespace()
            val keyStart = reader.cursor
            suggestionsProvider = { b, _ -> suggestOptionNames(b.createOffset(keyStart)) }
            val key = reader.readString()
            checkOptionApplicable(key, keyStart)
            reader.skipWhitespace()
            if (!reader.canRead() || reader.peek() != '=') {
                CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.entity.options.valueless", key)
            }
            reader.skip()
            reader.skipWhitespace()
            val valueStart = reader.cursor
            suggestionsProvider = { b, _ -> suggestOptionValue(key, b.createOffset(valueStart)) }
            parseOptionValue(key, valueStart)
            reader.skipWhitespace()
            val afterValuePos = reader.cursor
            suggestionsProvider = { b, _ -> suggestNextOptionOrClose(b.createOffset(afterValuePos)) }
            if (!reader.canRead()) break
            when (reader.peek()) {
                ',' -> {
                    reader.skip()
                    val afterCommaPos = reader.cursor
                    suggestionsProvider = { b, _ -> suggestOptionNames(b.createOffset(afterCommaPos)) }
                }

                ']' -> break
                else -> throw CommandSyntaxError.at(reader, "argument.entity.options.unterminated")
            }
        }
        if (reader.canRead() && reader.peek() == ']') {
            reader.skip()
            suggestionsProvider = { _, _ -> SuggestionResult.EMPTY }
        } else {
            throw CommandSyntaxError.at(reader, "argument.entity.options.unterminated")
        }
    }

    private fun isOptionApplicable(key: String): Boolean = when (key) {
        "distance" -> !hasDistance
        "level" -> !hasLevel
        "x" -> !hasX
        "y" -> !hasY
        "z" -> !hasZ
        "dx" -> !hasDx
        "dy" -> !hasDy
        "dz" -> !hasDz
        "x_rotation" -> !hasXRot
        "y_rotation" -> !hasYRot
        "limit" -> !isSelf && !hasLimit
        "sort" -> !isSelf && !hasSort
        "scores" -> !hasScores
        "advancements" -> !hasAdvancements
        "name" -> nameState != InvertibleState.SINGLE
        "gamemode" -> gamemodeState != InvertibleState.SINGLE
        "team" -> teamState != InvertibleState.SINGLE
        "type" -> typeState != InvertibleState.SINGLE
        "tag", "nbt", "predicate" -> true
        else -> false
    }

    private fun checkOptionApplicable(key: String, keyStart: Int) {
        if (key !in ALL_OPTIONS) {
            CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.entity.options.unknown", key)
        }
        if (!isOptionApplicable(key)) {
            CommandSyntaxError.resetAndThrow(reader, keyStart, "argument.entity.options.inapplicable", key)
        }
    }

    private fun shouldInvertValue(): Boolean {
        reader.skipWhitespace()
        if (reader.canRead() && reader.peek() == '!') {
            reader.skip()
            reader.skipWhitespace()
            return true
        }
        return false
    }

    private fun updateInvertibleState(
        current: InvertibleState,
        isMultipleForm: Boolean,
        optionName: String,
        valueStart: Int,
    ): InvertibleState {
        return if (!isMultipleForm) {
            if (current != InvertibleState.NONE) {
                CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.inapplicable", optionName)
            }
            InvertibleState.SINGLE
        } else {
            if (current == InvertibleState.SINGLE) {
                CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.inapplicable", optionName)
            }
            InvertibleState.MULTIPLE
        }
    }

    private fun parseOptionValue(key: String, valueStart: Int) {
        when (key) {
            "name" -> {
                val inverted = shouldInvertValue()
                reader.readString()
                nameState = updateInvertibleState(nameState, inverted, "name", valueStart)
            }

            "distance" -> {
                val range = RangeReader.readDoubleRange(reader)
                if ((range.min != null && range.min < 0.0) || (range.max != null && range.max < 0.0)) {
                    CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.distance.negative")
                }
                hasDistance = true
            }

            "level" -> {
                val range = RangeReader.readIntRange(reader)
                if ((range.min != null && range.min < 0) || (range.max != null && range.max < 0)) {
                    CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.level.negative")
                }
                hasLevel = true
                includesEntities = false
            }

            "x" -> {
                reader.readDouble()
                hasX = true
            }

            "y" -> {
                reader.readDouble()
                hasY = true
            }

            "z" -> {
                reader.readDouble()
                hasZ = true
            }

            "dx" -> {
                reader.readDouble()
                hasDx = true
            }

            "dy" -> {
                reader.readDouble()
                hasDy = true
            }

            "dz" -> {
                reader.readDouble()
                hasDz = true
            }

            "x_rotation" -> {
                RangeReader.readFloatRange(reader, checkSwapped = false)
                hasXRot = true
            }

            "y_rotation" -> {
                RangeReader.readFloatRange(reader, checkSwapped = false)
                hasYRot = true
            }

            "limit" -> {
                val limit = reader.readInt()
                if (limit < 1) {
                    CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.limit.toosmall")
                }
                maxResults = limit
                hasLimit = true
            }

            "sort" -> {
                val word = reader.readUnquotedString()
                if (word !in SORT_MODES) {
                    CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.sort.irreversible", word)
                }
                hasSort = true
            }

            "gamemode" -> {
                val inverted = shouldInvertValue()
                val state = updateInvertibleState(gamemodeState, inverted, "gamemode", valueStart)
                val word = reader.readUnquotedString()
                if (word !in GAMEMODES) {
                    CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.mode.invalid", word)
                }
                gamemodeState = state
                includesEntities = false
            }

            "team" -> {
                val inverted = shouldInvertValue()
                reader.readUnquotedString()
                teamState = updateInvertibleState(teamState, inverted, "team", valueStart)
            }

            "type" -> {
                val inverted = shouldInvertValue()
                if (reader.canRead() && reader.peek() == '#') {
                    reader.skip()
                    reader.skipWhitespace()
                    val tagId = IdentifierReader.read(reader)
                    if (typeState == InvertibleState.SINGLE || tagId in seenTypeTags) {
                        CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.inapplicable", "type")
                    }
                    seenTypeTags += tagId
                    typeState = InvertibleState.MULTIPLE
                } else {
                    val id = IdentifierReader.read(reader)
                    val state = updateInvertibleState(typeState, inverted, "type", valueStart)
                    if (!context.registries.entityTypeExists(id)) {
                        CommandSyntaxError.resetAndThrow(reader, valueStart, "argument.entity.options.type.invalid", id.toString())
                    }
                    typeState = state
                    if (!inverted && id == PLAYER_ENTITY_TYPE) {
                        includesEntities = false
                    }
                }
            }

            "tag" -> {
                shouldInvertValue()
                reader.readUnquotedString()
            }

            "nbt" -> {
                shouldInvertValue()
                SnbtGrammar.parseCompound(reader)
            }

            "scores" -> {
                reader.expect('{')
                reader.skipWhitespace()
                while (reader.canRead() && reader.peek() != '}') {
                    reader.skipWhitespace()
                    reader.readUnquotedString()
                    reader.skipWhitespace()
                    reader.expect('=')
                    reader.skipWhitespace()
                    RangeReader.readIntRange(reader)
                    reader.skipWhitespace()
                    if (reader.canRead() && reader.peek() == ',') {
                        reader.skip()
                    }
                }
                reader.expect('}')
                hasScores = true
            }

            "advancements" -> {
                reader.expect('{')
                reader.skipWhitespace()
                var count = 0
                while (reader.canRead() && reader.peek() != '}') {
                    reader.skipWhitespace()
                    IdentifierReader.read(reader)
                    reader.skipWhitespace()
                    reader.expect('=')
                    reader.skipWhitespace()
                    if (reader.canRead() && reader.peek() == '{') {
                        reader.skip()
                        reader.skipWhitespace()
                        while (reader.canRead() && reader.peek() != '}') {
                            reader.skipWhitespace()
                            reader.readUnquotedString()
                            reader.skipWhitespace()
                            reader.expect('=')
                            reader.skipWhitespace()
                            reader.readBoolean()
                            reader.skipWhitespace()
                            if (reader.canRead() && reader.peek() == ',') {
                                reader.skip()
                            }
                        }
                        reader.expect('}')
                    } else {
                        reader.readBoolean()
                    }
                    count++
                    reader.skipWhitespace()
                    if (reader.canRead() && reader.peek() == ',') {
                        reader.skip()
                    }
                }
                reader.expect('}')
                if (count > 0) {
                    includesEntities = false
                }
                hasAdvancements = true
            }

            "predicate" -> {
                shouldInvertValue()
                IdentifierReader.read(reader)
            }
        }
    }


    fun fillSuggestions(
        builder: SuggestionCollector,
        nameSuggester: (SuggestionCollector) -> Unit,
    ): SuggestionResult.Local = suggestionsProvider(builder, nameSuggester)

    private fun suggestNameOrSelector(
        builder: SuggestionCollector,
        nameSuggester: (SuggestionCollector) -> Unit,
    ): SuggestionResult.Local {
        val offsetBuilder = builder.createOffset(startPosition)
        nameSuggester(offsetBuilder)
        if (allowSelectors) {
            fillSelectorSuggestions(offsetBuilder)
        }
        return offsetBuilder.build()
    }

    private fun suggestNameOnly(
        builder: SuggestionCollector,
        nameSuggester: (SuggestionCollector) -> Unit,
    ): SuggestionResult.Local {
        nameSuggester(builder)
        return builder.build()
    }

    private fun tooltipComponent(key: String): ChatComponent = context.translate(key) ?: LanguageUtil.getFallbackTranslation(minecraft(key), null, false)

    private fun suggestSelector(builder: SuggestionCollector): SuggestionResult.Local {
        fillSelectorSuggestions(builder)
        return builder.build()
    }

    private fun fillSelectorSuggestions(builder: SuggestionCollector) {
        val typed = builder.remainingLowercase
        for ((sel, tooltipKey) in SELECTOR_SUGGESTIONS) {
            if (SuggestionMatcher.matchesSubStr(typed, sel)) {
                builder.suggest(sel, tooltipComponent(tooltipKey))
            }
        }
    }

    private fun suggestOpenOptions(builder: SuggestionCollector): SuggestionResult.Local {
        if (builder.remaining.isEmpty()) {
            builder.suggest("[")
        }
        return builder.build()
    }

    private fun suggestOptionNames(builder: SuggestionCollector): SuggestionResult.Local {
        val typed = builder.remainingLowercase
        for (opt in ALL_OPTIONS) {
            if (!isOptionApplicable(opt)) continue
            if (opt.startsWith(typed)) {
                builder.suggest("$opt=", tooltipComponent("argument.entity.options.$opt.description"))
            }
        }
        return builder.build()
    }

    private fun suggestNextOptionOrClose(builder: SuggestionCollector): SuggestionResult.Local {
        if (builder.remaining.isEmpty()) {
            builder.suggest(",")
            builder.suggest("]")
        }
        return builder.build()
    }

    private fun suggestOptionValue(key: String, builder: SuggestionCollector): SuggestionResult.Local {
        return when (key) {
            "sort" -> SuggestionMatcher.suggestStrings(SORT_MODES, builder)
            "gamemode" -> suggestGamemode(builder)
            "type" -> suggestType(builder)
            else -> SuggestionResult.EMPTY
        }
    }

    /** Rule 61: gamemode value suggestions. */
    private fun suggestGamemode(builder: SuggestionCollector): SuggestionResult.Local {
        var typed = builder.remainingLowercase
        val allowPositive: Boolean
        val allowNegated: Boolean
        when {
            typed.startsWith("!") -> {
                typed = typed.substring(1)
                allowPositive = false
                allowNegated = gamemodeState != InvertibleState.SINGLE
            }

            typed.isNotEmpty() -> {
                allowPositive = gamemodeState == InvertibleState.NONE
                allowNegated = false
            }

            else -> {
                allowPositive = gamemodeState == InvertibleState.NONE
                allowNegated = gamemodeState != InvertibleState.SINGLE
            }
        }
        for (mode in GAMEMODES) {
            if (!mode.startsWith(typed)) continue
            if (allowNegated) builder.suggest("!$mode")
            if (allowPositive) builder.suggest(mode)
        }
        return builder.build()
    }

    /** Rule 62: type value suggestions. */
    private fun suggestType(builder: SuggestionCollector): SuggestionResult.Local {
        val typed = builder.remainingLowercase
        val allowPositive = typeState == InvertibleState.NONE
        val allowNegated = typeState != InvertibleState.SINGLE
        val entityTypes = context.registries.fullElementIds(CommandRegistryView.ENTITY_TYPE_REGISTRY)

        if (allowNegated) {
            SuggestionMatcher.filterPrefixedIdentifiers(entityTypes, typed, "!") { _, text ->
                builder.suggest(text)
            }
        }
        if (allowPositive) {
            SuggestionMatcher.suggestIdentifiers(entityTypes, builder)
        }
        if (allowNegated) {
            val unusedTags = context.registries.tagIds(CommandRegistryView.ENTITY_TYPE_REGISTRY)
                .filter { it !in seenTypeTags }
            SuggestionMatcher.filterPrefixedIdentifiers(unusedTags, typed, "#") { _, text ->
                builder.suggest(text)
            }
            SuggestionMatcher.filterPrefixedIdentifiers(unusedTags, typed, "!#") { _, text ->
                builder.suggest(text)
            }
        }
        return builder.build()
    }

    companion object {
        const val MAX_PLAYER_NAME_LENGTH = 16
        val PLAYER_ENTITY_TYPE = minecraft("player")

        val SORT_MODES = listOf("nearest", "furthest", "random", "arbitrary")
        val GAMEMODES = listOf("survival", "creative", "adventure", "spectator")

        val ALL_OPTIONS = listOf(
            "name", "distance", "level", "x", "y", "z", "dx", "dy", "dz",
            "x_rotation", "y_rotation", "limit", "sort", "gamemode", "team",
            "type", "tag", "nbt", "scores", "advancements", "predicate",
        )

        val SELECTOR_SUGGESTIONS = listOf(
            "@p" to "argument.entity.selector.nearestPlayer",
            "@a" to "argument.entity.selector.allPlayers",
            "@r" to "argument.entity.selector.randomPlayer",
            "@s" to "argument.entity.selector.self",
            "@e" to "argument.entity.selector.allEntities",
            "@n" to "argument.entity.selector.nearestEntity",
        )
    }
}
