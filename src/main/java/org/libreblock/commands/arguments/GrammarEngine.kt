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

import org.libreblock.data.registries.identified.ResourceLocation

/** Rule 64: Packrat memoized PEG grammar engine with cuts, lookahead, and furthest-position errors. */
class GrammarState(
    val reader: BrigadierReader,
) {
    data class ErrorEntry(
        val position: Int,
        val error: CommandSyntaxError,
        val identifiers: () -> Collection<ResourceLocation> = { emptyList() },
        val suggestions: () -> List<String> = { emptyList() },
    )

    private data class MemoEntry(val value: Any?, val endCursor: Int)

    private val memo = HashMap<Long, MemoEntry>()
    private var silentDepth = 0
    private var cutTriggered = false

    var furthestErrorPos: Int = -1
        private set
    private val furthestErrors = mutableListOf<ErrorEntry>()

    val isSilent: Boolean get() = silentDepth > 0

    fun recordError(
        position: Int,
        key: String,
        vararg args: Any,
        identifiers: () -> Collection<ResourceLocation> = { emptyList() },
        suggestions: () -> List<String> = { emptyList() },
    ) {
        if (silentDepth > 0) return
        recordError(position, CommandSyntaxError.at(reader.input, position, key, *args), identifiers, suggestions)
    }

    fun recordError(
        position: Int,
        error: CommandSyntaxError,
        identifiers: () -> Collection<ResourceLocation> = { emptyList() },
        suggestions: () -> List<String> = { emptyList() },
    ) {
        if (silentDepth > 0) return
        if (position > furthestErrorPos) {
            furthestErrorPos = position
            furthestErrors.clear()
        }
        if (position == furthestErrorPos) {
            furthestErrors += ErrorEntry(position, error, identifiers, suggestions)
        }
    }

    fun cut() {
        cutTriggered = true
    }

    fun <T> choice(vararg alternatives: () -> T?): T? {
        val savedCut = cutTriggered
        val start = reader.cursor
        for (alt in alternatives) {
            cutTriggered = false
            reader.cursor = start
            val result = alt()
            if (result != null) {
                cutTriggered = savedCut
                return result
            }
            if (cutTriggered) {
                cutTriggered = savedCut
                reader.cursor = start
                return null
            }
        }
        cutTriggered = savedCut
        reader.cursor = start
        return null
    }

    fun <T> lookahead(block: () -> T?): Boolean {
        val start = reader.cursor
        val savedCut = cutTriggered
        silentDepth++
        val ok = try {
            block() != null
        } finally {
            silentDepth--
            reader.cursor = start
            cutTriggered = savedCut
        }
        return ok
    }

    fun <T> optional(block: () -> T?): T? {
        val start = reader.cursor
        val savedCut = cutTriggered
        cutTriggered = false
        val result = block()
        if (result == null) {
            reader.cursor = start
        }
        cutTriggered = savedCut
        return result
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> memoize(ruleId: Int, block: () -> T?): T? {
        val start = reader.cursor
        val key = (start.toLong() shl 32) or (ruleId.toLong() and 0xFFFFFFFFL)
        val cached = memo[key]
        if (cached != null) {
            if (cached.value === FAILED_SENTINEL) return null
            reader.cursor = cached.endCursor
            return cached.value as T
        }
        val result = block()
        if (result == null) {
            memo[key] = MemoEntry(FAILED_SENTINEL, start)
            reader.cursor = start
            return null
        }
        memo[key] = MemoEntry(result, reader.cursor)
        return result
    }

    fun terminalChar(vararg allowed: Char): Char? {
        reader.skipWhitespace()
        if (reader.canRead()) {
            val c = reader.peek()
            if (c in allowed) {
                reader.skip()
                return c
            }
        }
        val label = allowed.joinToString("|")
        val sug = allowed.map { it.toString() }
        recordError(reader.cursor, "argument.literal.incorrect", label) { sug }
        return null
    }

    fun terminalCharNoWs(vararg allowed: Char): Char? {
        if (reader.canRead()) {
            val c = reader.peek()
            if (c in allowed) {
                reader.skip()
                return c
            }
        }
        val label = allowed.joinToString("|")
        val sug = allowed.map { it.toString() }
        recordError(reader.cursor, "argument.literal.incorrect", label) { sug }
        return null
    }

    fun terminalWord(vararg allowed: String): String? {
        reader.skipWhitespace()
        val pos = reader.cursor
        for (word in allowed) {
            if (reader.canRead(word.length) && reader.input.regionMatches(pos, word, 0, word.length)) {
                reader.skip(word.length)
                return word
            }
        }
        val label = allowed.joinToString("|")
        val sug = allowed.toList()
        recordError(pos, "argument.literal.incorrect", label) { sug }
        return null
    }

    fun firstError(): CommandSyntaxError? = furthestErrors.firstOrNull()?.error

    fun collectSuggestions(builder: SuggestionCollector): SuggestionResult.Local {
        if (furthestErrors.isEmpty() || furthestErrorPos < 0) return SuggestionResult.EMPTY
        val offsetBuilder = builder.createOffset(furthestErrorPos)
        val typed = offsetBuilder.remainingLowercase
        for (entry in furthestErrors) {
            for (cand in entry.suggestions()) {
                if (SuggestionMatcher.matchesSubStr(typed, cand.lowercase())) {
                    offsetBuilder.suggest(cand)
                }
            }
            for (id in entry.identifiers()) {
                if (SuggestionMatcher.matchesIdentifier(id, typed)) {
                    offsetBuilder.suggest(id.toString())
                }
            }
        }
        return offsetBuilder.build()
    }

    companion object {
        private val FAILED_SENTINEL = Any()
    }
}
