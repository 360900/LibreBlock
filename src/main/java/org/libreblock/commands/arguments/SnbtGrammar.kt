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

import java.util.UUID

/** Rules 65 to 74: 26.4 SNBT grammar built on the packrat grammar engine. */
object SnbtGrammar {
    private const val RULE_VALUE = 1
    private const val RULE_FLOAT = 2
    private const val RULE_INTEGER = 3
    private const val RULE_QUOTED = 4
    private const val RULE_COMPOUND = 5
    private const val RULE_LIST_OR_ARRAY = 6
    private const val RULE_UNQUOTED_OR_BUILTIN = 7

    private val UNQUOTED_SUGGESTIONS = listOf("false", "true", "bool", "uuid")

    fun parseValue(reader: BrigadierReader): Any {
        val state = GrammarState(reader)
        val result = parseValue(state)
        if (result != null) return result
        throw state.firstError() ?: CommandSyntaxError.at(reader, "snbt.parser.expected_value")
    }

    fun parseFull(text: String): Any {
        val reader = BrigadierReader(text)
        val value = parseValue(reader)
        reader.skipWhitespace()
        if (reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.nbt.trailing")
        }
        return value
    }

    /** Rule 74: one SNBT value; if not a compound, argument.nbt.expected.compound at position after it. */
    @Suppress("UNCHECKED_CAST")
    fun parseCompound(reader: BrigadierReader): Map<String, Any> {
        val value = parseValue(reader)
        if (value is Map<*, *>) return value as Map<String, Any>
        throw CommandSyntaxError.at(reader, "argument.nbt.expected.compound")
    }

    fun suggest(builder: SuggestionCollector): SuggestionResult.Local {
        val reader = BrigadierReader(builder.input, builder.start)
        val state = GrammarState(reader)
        parseValue(state)
        return state.collectSuggestions(builder)
    }

    private fun parseValue(state: GrammarState): Any? = state.memoize(RULE_VALUE) {
        val reader = state.reader
        reader.skipWhitespace()
        if (!reader.canRead()) {
            state.recordError(reader.cursor, "snbt.parser.expected_value")
            return@memoize null
        }
        val next = reader.peek()
        when {
            next == '"' || next == '\'' -> {
                state.cut()
                parseQuotedString(state)
            }

            next == '{' -> {
                state.cut()
                parseCompound(state)
            }

            next == '[' -> {
                state.cut()
                parseListOrArray(state)
            }

            next == '+' || next == '-' || next == '.' || next in '0'..'9' -> {
                state.choice(
                    { parseFloat(state) },
                    { parseInteger(state, defaultType = IntType.INT) },
                    { parseUnquotedOrBuiltin(state) },
                )
            }

            else -> parseUnquotedOrBuiltin(state)
        }
    }


    private enum class IntType { BYTE, SHORT, INT, LONG }
    private enum class Signedness { SIGNED, UNSIGNED }

    private data class ParsedIntLiteral(
        val negative: Boolean,
        val base: Int,
        val digits: String,
        val signedness: Signedness?,
        val type: IntType?,
    )

    private fun parseInteger(state: GrammarState, defaultType: IntType): Number? {
        val parsed = parseIntegerLiteral(state) ?: return null
        return convertInteger(state, parsed, defaultType)
    }

    private fun parseIntegerLiteral(state: GrammarState): ParsedIntLiteral? {
        val reader = state.reader
        val start = reader.cursor

        val signChar = state.optional {
            state.choice(
                { state.terminalChar('+') },
                { state.terminalChar('-') },
            )
        }
        val negative = signChar == '-'

        reader.skipWhitespace()
        var base = 10
        var digits: String? = null
        var leadingZeroError = false

        if (reader.canRead() && reader.peek() == '0') {
            val zeroPos = reader.cursor
            reader.skip()
            val afterZero = reader.cursor
            reader.skipWhitespace()
            val next = reader.peekOrNull()
            when {
                next == 'x' || next == 'X' -> {
                    reader.skip()
                    state.cut()
                    base = 16
                    digits = readDigitRun(state, 16)
                    if (digits == null) {
                        reader.cursor = start
                        return null
                    }
                }

                next == 'b' || next == 'B' -> {
                    val savedAfterZero = afterZero
                    reader.skip()
                    reader.skipWhitespace()
                    val peekBin = reader.peekOrNull()
                    if (peekBin != null && (peekBin == '0' || peekBin == '1' || peekBin == '_')) {
                        state.cut()
                        base = 2
                        digits = readDigitRun(state, 2)
                        if (digits == null) {
                            reader.cursor = start
                            return null
                        }
                    } else {
                        reader.cursor = savedAfterZero
                        base = 10
                        digits = "0"
                    }
                }

                next != null && (next in '0'..'9' || next == '_') -> {
                    val run = readDigitRun(state, 10)
                    if (run != null) {
                        leadingZeroError = true
                    } else {
                        reader.cursor = start
                        return null
                    }
                }

                else -> {
                    reader.cursor = afterZero
                    base = 10
                    digits = "0"
                }
            }
            if (leadingZeroError) {
                state.recordError(reader.cursor, "snbt.parser.leading_zero_not_allowed")
                reader.cursor = start
                return null
            }
        } else {
            digits = readDigitRun(state, 10)
            if (digits == null) {
                reader.cursor = start
                return null
            }
        }

        val suffix = state.optional {
            state.choice(
                {
                    val signPos = reader.cursor
                    val signC = state.choice(
                        { state.terminalChar('u', 'U') },
                        { state.terminalChar('s', 'S') },
                    ) ?: return@choice null
                    val hasTypeNext = state.lookahead { readIntTypeChar(state) }
                    if (!hasTypeNext) {
                        reader.cursor = signPos
                        return@choice null
                    }
                    val typeC = readIntTypeChar(state) ?: return@choice null
                    val s = if (signC == 'u' || signC == 'U') Signedness.UNSIGNED else Signedness.SIGNED
                    s to typeC
                },
                {
                    val typeC = readIntTypeChar(state) ?: return@choice null
                    null to typeC
                },
            )
        }

        return ParsedIntLiteral(negative, base, digits!!, suffix?.first, suffix?.second)
    }

    private fun readIntTypeChar(state: GrammarState): IntType? {
        val c = state.choice(
            { state.terminalChar('b', 'B') },
            { state.terminalChar('s', 'S') },
            { state.terminalChar('i', 'I') },
            { state.terminalChar('l', 'L') },
        ) ?: return null
        return when (c.lowercaseChar()) {
            'b' -> IntType.BYTE
            's' -> IntType.SHORT
            'i' -> IntType.INT
            else -> IntType.LONG
        }
    }

    private fun readDigitRun(state: GrammarState, base: Int): String? {
        val reader = state.reader
        reader.skipWhitespace()
        val start = reader.cursor
        while (reader.canRead() && isDigitOrUnderscore(reader.peek(), base)) {
            reader.skip()
        }
        val raw = reader.input.substring(start, reader.cursor)
        if (raw.isEmpty()) {
            val key = when (base) {
                2 -> "snbt.parser.expected_binary_numeral"
                16 -> "snbt.parser.expected_hex_numeral"
                else -> "snbt.parser.expected_decimal_numeral"
            }
            state.recordError(start, key)
            return null
        }
        if (raw.first() == '_' || raw.last() == '_') {
            state.recordError(start, "snbt.parser.underscore_not_allowed")
            reader.cursor = start
            return null
        }
        return raw.replace("_", "")
    }

    private fun isDigitOrUnderscore(c: Char, base: Int): Boolean = when (base) {
        2 -> c == '0' || c == '1' || c == '_'
        16 -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' || c == '_'
        else -> c in '0'..'9' || c == '_'
    }

    private fun convertInteger(state: GrammarState, lit: ParsedIntLiteral, defaultType: IntType): Number? {
        val effectiveSigned = lit.signedness ?: if (lit.base == 10) Signedness.SIGNED else Signedness.UNSIGNED
        val effectiveType = lit.type ?: defaultType
        if (effectiveSigned == Signedness.UNSIGNED && lit.negative) {
            state.recordError(state.reader.cursor, "snbt.parser.expected_non_negative_number")
            return null
        }
        val cleaned = if (lit.negative) "-${lit.digits}" else lit.digits
        return try {
            when (effectiveSigned) {
                Signedness.SIGNED -> when (effectiveType) {
                    IntType.BYTE -> java.lang.Byte.parseByte(cleaned, lit.base)
                    IntType.SHORT -> java.lang.Short.parseShort(cleaned, lit.base)
                    IntType.INT -> java.lang.Integer.parseInt(cleaned, lit.base)
                    IntType.LONG -> java.lang.Long.parseLong(cleaned, lit.base)
                }

                Signedness.UNSIGNED -> when (effectiveType) {
                    IntType.BYTE -> {
                        val v = java.lang.Integer.parseUnsignedInt(lit.digits, lit.base)
                        if (v < 0 || v > 255) throw NumberFormatException("Value out of range for unsigned byte: ${lit.digits}")
                        v.toByte()
                    }

                    IntType.SHORT -> {
                        val v = java.lang.Integer.parseUnsignedInt(lit.digits, lit.base)
                        if (v < 0 || v > 65535) throw NumberFormatException("Value out of range for unsigned short: ${lit.digits}")
                        v.toShort()
                    }

                    IntType.INT -> java.lang.Integer.parseUnsignedInt(lit.digits, lit.base)
                    IntType.LONG -> java.lang.Long.parseUnsignedLong(lit.digits, lit.base)
                }
            }
        } catch (e: NumberFormatException) {
            state.recordError(state.reader.cursor, "snbt.parser.number_parse_failure", e.message ?: cleaned)
            null
        }
    }


    private fun parseFloat(state: GrammarState): Number? = state.memoize(RULE_FLOAT) {
        val reader = state.reader
        val start = reader.cursor
        val sign = state.optional {
            state.choice(
                { state.terminalChar('+') },
                { state.terminalChar('-') },
            )
        }

        val parsed = state.choice(
            {
                val whole = readDigitRun(state, 10) ?: return@choice null
                state.terminalChar('.') ?: return@choice null
                val frac = state.optional { readDigitRun(state, 10) }
                val exp = state.optional { readExponent(state) }
                val suf = state.optional { readFloatSuffix(state) }
                FloatParts(sign, whole, frac ?: "", exp, suf)
            },
            {
                state.terminalChar('.') ?: return@choice null
                val frac = readDigitRun(state, 10) ?: return@choice null
                val exp = state.optional { readExponent(state) }
                val suf = state.optional { readFloatSuffix(state) }
                FloatParts(sign, "", frac, exp, suf)
            },
            {
                val whole = readDigitRun(state, 10) ?: return@choice null
                val exp = readExponent(state) ?: return@choice null
                val suf = state.optional { readFloatSuffix(state) }
                FloatParts(sign, whole, null, exp, suf)
            },
            {
                val whole = readDigitRun(state, 10) ?: return@choice null
                val exp = state.optional { readExponent(state) }
                val suf = readFloatSuffix(state) ?: return@choice null
                FloatParts(sign, whole, null, exp, suf)
            },
        ) ?: run {
            reader.cursor = start
            return@memoize null
        }

        val numStr = buildString {
            if (parsed.sign != null) append(parsed.sign)
            append(parsed.whole)
            if (parsed.frac != null) {
                append('.')
                append(parsed.frac)
            }
            if (parsed.exp != null) {
                append('e')
                append(parsed.exp)
            }
        }
        val isFloat = parsed.suffix == 'f' || parsed.suffix == 'F'
        if (isFloat) {
            val f = try {
                numStr.toFloat()
            } catch (e: NumberFormatException) {
                state.recordError(reader.cursor, "snbt.parser.number_parse_failure", e.message ?: numStr)
                reader.cursor = start
                return@memoize null
            }
            if (!f.isFinite()) {
                state.recordError(reader.cursor, "snbt.parser.infinity_not_allowed")
                reader.cursor = start
                return@memoize null
            }
            f
        } else {
            val d = try {
                numStr.toDouble()
            } catch (e: NumberFormatException) {
                state.recordError(reader.cursor, "snbt.parser.number_parse_failure", e.message ?: numStr)
                reader.cursor = start
                return@memoize null
            }
            if (!d.isFinite()) {
                state.recordError(reader.cursor, "snbt.parser.infinity_not_allowed")
                reader.cursor = start
                return@memoize null
            }
            d
        }
    }

    private data class FloatParts(
        val sign: Char?,
        val whole: String,
        val frac: String?,
        val exp: String?,
        val suffix: Char?,
    )

    private fun readExponent(state: GrammarState): String? {
        val start = state.reader.cursor
        state.terminalChar('e', 'E') ?: return null
        val expSign = state.optional {
            state.choice(
                { state.terminalChar('+') },
                { state.terminalChar('-') },
            )
        }
        val digits = readDigitRun(state, 10) ?: run {
            state.reader.cursor = start
            return null
        }
        return if (expSign != null) "$expSign$digits" else digits
    }

    private fun readFloatSuffix(state: GrammarState): Char? = state.choice(
        { state.terminalChar('f', 'F') },
        { state.terminalChar('d', 'D') },
    )


    private fun parseQuotedString(state: GrammarState): String? = state.memoize(RULE_QUOTED) {
        val reader = state.reader
        reader.skipWhitespace()
        val start = reader.cursor
        if (!reader.canRead()) return@memoize null
        val quote = reader.peek()
        if (quote != '"' && quote != '\'') return@memoize null
        reader.skip()

        val out = StringBuilder()
        while (true) {
            if (!reader.canRead()) {
                state.recordError(reader.cursor, "snbt.parser.invalid_string_contents")
                reader.cursor = start
                return@memoize null
            }
            val c = reader.peek()
            when (c) {
                quote -> {
                    reader.skip()
                    return@memoize out.toString()
                }

                '\\' -> {
                    reader.skip()
                    val escaped = readEscape(state) ?: run {
                        reader.cursor = start
                        return@memoize null
                    }
                    out.append(escaped)
                }

                else -> {
                    val chunkStart = reader.cursor
                    while (reader.canRead()) {
                        val ch = reader.peek()
                        if (ch == '"' || ch == '\'' || ch == '\\') break
                        reader.skip()
                    }
                    if (reader.cursor == chunkStart) {
                        out.append(reader.read())
                    } else {
                        out.append(reader.input, chunkStart, reader.cursor)
                    }
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        null
    }

    private fun readEscape(state: GrammarState): String? {
        val reader = state.reader
        val esc = state.terminalChar('b', 's', 't', 'n', 'f', 'r', '\\', '\'', '"', 'x', 'u', 'U', 'N')
            ?: return null
        return when (esc) {
            'b' -> "\b"
            's' -> " "
            't' -> "\t"
            'n' -> "\n"
            'f' -> "\u000C"
            'r' -> "\r"
            '\\' -> "\\"
            '\'' -> "'"
            '"' -> "\""
            'x' -> readHexEscape(state, 2)
            'u' -> readHexEscape(state, 4)
            'U' -> readHexEscape(state, 8)
            'N' -> readUnicodeNameEscape(state)
            else -> null
        }
    }

    private fun readHexEscape(state: GrammarState, count: Int): String? {
        val reader = state.reader
        val start = reader.cursor
        if (!reader.canRead(count)) {
            state.recordError(start, "snbt.parser.expected_hex_escape", count.toString())
            return null
        }
        val hex = reader.input.substring(start, start + count)
        for (ch in hex) {
            if (ch !in '0'..'9' && ch !in 'a'..'f' && ch !in 'A'..'F') {
                state.recordError(start, "snbt.parser.expected_hex_escape", count.toString())
                return null
            }
        }
        reader.skip(count)
        val cp = hex.toInt(16)
        if (!Character.isValidCodePoint(cp)) {
            val formatted = "U+" + cp.toString(16).uppercase().padStart(8, '0')
            state.recordError(reader.cursor, "snbt.parser.invalid_codepoint", formatted)
            return null
        }
        return String(Character.toChars(cp))
    }

    private fun readUnicodeNameEscape(state: GrammarState): String? {
        val reader = state.reader
        state.terminalChar('{') ?: return null
        val nameStart = reader.cursor
        while (reader.canRead()) {
            val c = reader.peek()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == ' ') {
                reader.skip()
            } else {
                break
            }
        }
        val name = reader.input.substring(nameStart, reader.cursor)
        state.terminalChar('}') ?: return null
        if (name.isEmpty()) {
            state.recordError(reader.cursor, "snbt.parser.invalid_character_name")
            return null
        }
        return try {
            val cp = Character.codePointOf(name)
            String(Character.toChars(cp))
        } catch (_: IllegalArgumentException) {
            state.recordError(reader.cursor, "snbt.parser.invalid_character_name")
            null
        }
    }


    private fun parseUnquotedOrBuiltin(state: GrammarState): Any? = state.memoize(RULE_UNQUOTED_OR_BUILTIN) {
        val reader = state.reader
        reader.skipWhitespace()
        val start = reader.cursor
        while (reader.canRead() && BrigadierReader.isAllowedInUnquotedString(reader.peek())) {
            reader.skip()
        }
        val raw = reader.input.substring(start, reader.cursor)
        if (raw.isEmpty()) {
            state.recordError(start, "snbt.parser.expected_unquoted_string") { UNQUOTED_SUGGESTIONS }
            return@memoize null
        }

        val callArgs = state.optional {
            state.terminalChar('(') ?: return@optional null
            val args = mutableListOf<Any>()
            reader.skipWhitespace()
            if (reader.peekOrNull() != ')') {
                while (true) {
                    val arg = parseValue(state) ?: return@optional null
                    args += arg
                    reader.skipWhitespace()
                    if (reader.peekOrNull() == ',') {
                        reader.skip()
                        reader.skipWhitespace()
                        if (reader.peekOrNull() == ')') break
                    } else {
                        break
                    }
                }
            }
            state.terminalChar(')') ?: return@optional null
            args
        }

        val first = raw[0]
        if (first == '+' || first == '-' || first == '.' || first in '0'..'9') {
            state.recordError(reader.cursor, "snbt.parser.invalid_unquoted_start")
            reader.cursor = start
            return@memoize null
        }

        if (callArgs != null) {
            return@memoize evaluateBuiltin(state, raw, callArgs, start)
        }

        when {
            raw.equals("true", ignoreCase = true) -> 1.toByte()
            raw.equals("false", ignoreCase = true) -> 0.toByte()
            else -> raw
        }
    }

    private fun evaluateBuiltin(state: GrammarState, name: String, args: List<Any>, start: Int): Any? {
        val reader = state.reader
        return when {
            name == "bool" && args.size == 1 -> {
                val arg = args[0]
                when (arg) {
                    is Boolean -> if (arg) 1.toByte() else 0.toByte()
                    is Number -> if (arg.toDouble() != 0.0) 1.toByte() else 0.toByte()
                    else -> {
                        state.recordError(reader.cursor, "snbt.parser.expected_number_or_boolean")
                        reader.cursor = start
                        null
                    }
                }
            }

            name == "uuid" && args.size == 1 -> {
                val arg = args[0] as? String
                if (arg == null) {
                    state.recordError(reader.cursor, "snbt.parser.expected_string_uuid")
                    reader.cursor = start
                    return null
                }
                val uuid = try {
                    UUID.fromString(arg)
                } catch (_: IllegalArgumentException) {
                    state.recordError(reader.cursor, "snbt.parser.expected_string_uuid")
                    reader.cursor = start
                    return null
                }
                val msb = uuid.mostSignificantBits
                val lsb = uuid.leastSignificantBits
                intArrayOf((msb ushr 32).toInt(), msb.toInt(), (lsb ushr 32).toInt(), lsb.toInt())
            }

            else -> {
                state.recordError(reader.cursor, "snbt.parser.no_such_operation", "$name/${args.size}")
                reader.cursor = start
                null
            }
        }
    }


    private fun parseCompound(state: GrammarState): Map<String, Any>? = state.memoize(RULE_COMPOUND) {
        val reader = state.reader
        val start = reader.cursor
        state.terminalChar('{') ?: return@memoize null
        val map = linkedMapOf<String, Any>()

        reader.skipWhitespace()
        if (reader.peekOrNull() != '}') {
            while (true) {
                val key = parseCompoundKey(state) ?: run {
                    reader.cursor = start
                    return@memoize null
                }
                state.terminalChar(':') ?: run {
                    reader.cursor = start
                    return@memoize null
                }
                val value = parseValue(state) ?: run {
                    reader.cursor = start
                    return@memoize null
                }
                if (key.isEmpty()) {
                    state.recordError(reader.cursor, "snbt.parser.empty_key")
                    reader.cursor = start
                    return@memoize null
                }
                map[key] = value
                reader.skipWhitespace()
                if (reader.peekOrNull() == ',') {
                    reader.skip()
                    reader.skipWhitespace()
                    if (reader.peekOrNull() == '}') break
                } else {
                    break
                }
            }
        }
        state.terminalChar('}') ?: run {
            reader.cursor = start
            return@memoize null
        }
        map
    }

    private fun parseCompoundKey(state: GrammarState): String? {
        val reader = state.reader
        reader.skipWhitespace()
        if (!reader.canRead()) return null
        val c = reader.peek()
        if (c == '"' || c == '\'') {
            return parseQuotedString(state)
        }
        val start = reader.cursor
        while (reader.canRead() && BrigadierReader.isAllowedInUnquotedString(reader.peek())) {
            reader.skip()
        }
        val raw = reader.input.substring(start, reader.cursor)
        if (raw.isEmpty()) {
            state.recordError(start, "snbt.parser.expected_unquoted_string")
            return null
        }
        return raw
    }


    private fun parseListOrArray(state: GrammarState): Any? = state.memoize(RULE_LIST_OR_ARRAY) {
        val reader = state.reader
        val start = reader.cursor
        state.terminalChar('[') ?: return@memoize null

        val afterOpen = reader.cursor
        val arrayKind = state.optional {
            val k = state.choice(
                { state.terminalChar('B') },
                { state.terminalChar('I') },
                { state.terminalChar('L') },
            ) ?: return@optional null
            state.terminalChar(';') ?: return@optional null
            k
        }

        if (arrayKind != null) {
            return@memoize parseTypedArrayBody(state, arrayKind, start)
        }
        reader.cursor = afterOpen

        val list = mutableListOf<Any>()
        reader.skipWhitespace()
        if (reader.peekOrNull() != ']') {
            while (true) {
                val elem = parseValue(state) ?: run {
                    reader.cursor = start
                    return@memoize null
                }
                list += elem
                reader.skipWhitespace()
                if (reader.peekOrNull() == ',') {
                    reader.skip()
                    reader.skipWhitespace()
                    if (reader.peekOrNull() == ']') break
                } else {
                    break
                }
            }
        }
        state.terminalChar(']') ?: run {
            reader.cursor = start
            return@memoize null
        }
        list
    }

    private fun parseTypedArrayBody(state: GrammarState, kind: Char, start: Int): Any? {
        val reader = state.reader
        val defaultType = when (kind) {
            'B' -> IntType.BYTE
            'I' -> IntType.INT
            else -> IntType.LONG
        }
        val elements = mutableListOf<Number>()
        reader.skipWhitespace()
        if (reader.peekOrNull() != ']') {
            while (true) {
                val lit = parseIntegerLiteral(state) ?: run {
                    reader.cursor = start
                    return null
                }
                val validType = when (kind) {
                    'B' -> lit.type == null || lit.type == IntType.BYTE
                    'I' -> lit.type == null || lit.type == IntType.BYTE || lit.type == IntType.SHORT || lit.type == IntType.INT
                    else -> lit.type == null || lit.type == IntType.BYTE || lit.type == IntType.SHORT || lit.type == IntType.INT || lit.type == IntType.LONG
                }
                if (!validType) {
                    state.recordError(reader.cursor, "snbt.parser.invalid_array_element_type")
                    reader.cursor = start
                    return null
                }
                val number = convertInteger(state, lit, defaultType) ?: run {
                    reader.cursor = start
                    return null
                }
                elements += number
                reader.skipWhitespace()
                if (reader.peekOrNull() == ',') {
                    reader.skip()
                    reader.skipWhitespace()
                    if (reader.peekOrNull() == ']') break
                } else {
                    break
                }
            }
        }
        state.terminalChar(']') ?: run {
            reader.cursor = start
            return null
        }
        return when (kind) {
            'B' -> ByteArray(elements.size) { elements[it].toByte() }
            'I' -> IntArray(elements.size) { elements[it].toInt() }
            else -> LongArray(elements.size) { elements[it].toLong() }
        }
    }
}

/** Rule 76: NBT path parser. */
sealed interface NbtPathNode {
    data class CompoundChild(val name: String) : NbtPathNode
    data class MatchObject(val name: String, val pattern: Map<String, Any>) : NbtPathNode
    data object AllElements : NbtPathNode
    data class MatchElement(val pattern: Map<String, Any>) : NbtPathNode
    data class IndexedElement(val index: Int) : NbtPathNode
    data class MatchRootObject(val pattern: Map<String, Any>) : NbtPathNode
}

object NbtPathParser {
    fun parse(reader: BrigadierReader): List<NbtPathNode> {
        val nodes = mutableListOf<NbtPathNode>()
        var isFirst = true
        while (reader.canRead() && reader.peek() != ' ') {
            val node = parseNode(reader, isFirst)
            nodes += node
            isFirst = false
            if (reader.canRead()) {
                val next = reader.peek()
                if (next != ' ' && next != '[' && next != '{') {
                    reader.expect('.')
                }
            }
        }
        return nodes
    }

    private fun parseNode(reader: BrigadierReader, first: Boolean): NbtPathNode {
        return when (reader.peek()) {
            '{' -> {
                if (!first) {
                    throw CommandSyntaxError.at(reader, "arguments.nbtpath.node.invalid")
                }
                val compound = SnbtGrammar.parseCompound(reader)
                NbtPathNode.MatchRootObject(compound)
            }

            '[' -> {
                reader.skip()
                val next = reader.peek()
                when (next) {
                    '{' -> {
                        val compound = SnbtGrammar.parseCompound(reader)
                        reader.expect(']')
                        NbtPathNode.MatchElement(compound)
                    }

                    ']' -> {
                        reader.skip()
                        NbtPathNode.AllElements
                    }

                    else -> {
                        val idx = reader.readInt()
                        reader.expect(']')
                        NbtPathNode.IndexedElement(idx)
                    }
                }
            }

            '"', '\'' -> {
                val name = reader.readString()
                readObjectNode(reader, name)
            }

            else -> {
                val name = readUnquotedName(reader)
                readObjectNode(reader, name)
            }
        }
    }

    private fun readObjectNode(reader: BrigadierReader, name: String): NbtPathNode {
        if (name.isEmpty()) {
            throw CommandSyntaxError.at(reader, "arguments.nbtpath.node.invalid")
        }
        if (reader.canRead() && reader.peek() == '{') {
            val compound = SnbtGrammar.parseCompound(reader)
            return NbtPathNode.MatchObject(name, compound)
        }
        return NbtPathNode.CompoundChild(name)
    }

    private fun readUnquotedName(reader: BrigadierReader): String {
        val start = reader.cursor
        while (reader.canRead() && isAllowedInUnquotedName(reader.peek())) {
            reader.skip()
        }
        return reader.input.substring(start, reader.cursor)
    }

    private fun isAllowedInUnquotedName(c: Char): Boolean =
        c != ' ' && c != '"' && c != '\'' && c != '[' && c != ']' && c != '.' && c != '{' && c != '}'
}
