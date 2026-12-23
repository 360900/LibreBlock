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

package org.libreblock.util.nbt

/** SNBT text of NBT values, as used by item component data forms and custom data. */
object Snbt {

    fun write(value: Any?): String = StringBuilder().also { write(it, value) }.toString()

    private fun write(out: StringBuilder, value: Any?) {
        when (value) {
            is Map<*, *> -> {
                out.append('{')
                val keys = value.keys.map { it.toString() }.sorted()
                keys.forEachIndexed { index, key ->
                    if (index > 0) out.append(',')
                    writeKey(out, key)
                    out.append(':')
                    write(out, value[key])
                }
                out.append('}')
            }

            is ByteArray -> {
                out.append("[B;")
                value.forEachIndexed { index, byte ->
                    if (index > 0) out.append(',')
                    out.append(byte).append('B')
                }
                out.append(']')
            }

            is IntArray -> {
                out.append("[I;")
                value.forEachIndexed { index, int ->
                    if (index > 0) out.append(',')
                    out.append(int)
                }
                out.append(']')
            }

            is LongArray -> {
                out.append("[L;")
                value.forEachIndexed { index, long ->
                    if (index > 0) out.append(',')
                    out.append(long).append('L')
                }
                out.append(']')
            }

            is Collection<*> -> {
                out.append('[')
                value.forEachIndexed { index, element ->
                    if (index > 0) out.append(',')
                    write(out, element)
                }
                out.append(']')
            }

            is Byte -> out.append(value).append('b')
            is Short -> out.append(value).append('s')
            is Int -> out.append(value)
            is Long -> out.append(value).append('L')
            is Float -> out.append(floatText(value)).append('f')
            is Double -> out.append(doubleText(value)).append('d')
            is CharSequence -> writeString(out, value.toString())
            else -> throw IllegalArgumentException("Unsupported NBT value $value")
        }
    }

    private fun writeKey(out: StringBuilder, key: String) {
        val bare = key.isNotEmpty() && !key.equals("true", true) && !key.equals("false", true) &&
            key[0].let { it in 'A'..'Z' || it in 'a'..'z' || it == '.' || it == '_' } &&
            key.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' || it == '+' || it == '-' }
        if (bare) out.append(key) else writeString(out, key)
    }

    internal fun writeString(out: StringBuilder, text: String) {
        val double = text.indexOf('"')
        val single = text.indexOf('\'')
        val delimiter = if (double >= 0 && (single < 0 || double < single)) '\'' else '"'
        out.append(delimiter)
        for (char in text) {
            when {
                char == '\\' -> out.append("\\\\")
                char == delimiter -> out.append('\\').append(char)
                char == '\b' -> out.append("\\b")
                char == '\t' -> out.append("\\t")
                char == '\n' -> out.append("\\n")
                char == '\u000C' -> out.append("\\f")
                char == '\r' -> out.append("\\r")
                char < '\u0020' -> out.append("\\x").append(char.code.toString(16).uppercase().padStart(2, '0'))
                else -> out.append(char)
            }
        }
        out.append(delimiter)
    }

    /** Shortest round-tripping decimal text; the runtime's float and double text, with zero as 0.0. */
    fun floatText(value: Float): String = if (value == 0.0f) "0.0" else value.toString()

    fun doubleText(value: Double): String = if (value == 0.0) "0.0" else value.toString()

    fun read(text: String): Any? {
        val reader = Reader(text)
        val value = reader.value()
        reader.skipWhitespace()
        check(reader.end()) { "Trailing SNBT text" }
        return value
    }

    /** The value starting at [start] and the index after it, or null when no valid value starts there. */
    fun readPrefix(text: String, start: Int): Pair<Any, Int>? = try {
        val reader = Reader(text).apply { index = start }
        reader.value() to reader.index
    } catch (error: RuntimeException) {
        null
    }

    /** Reads one SNBT compound starting at [start] and returns the index after it. */
    fun readCompound(text: String, start: Int): Int {
        val reader = Reader(text)
        reader.index = start
        check(reader.value() is Map<*, *>) { "Expected SNBT compound" }
        return reader.index
    }

    private class Reader(val text: String) {
        var index = 0

        fun end() = index >= text.length
        fun skipWhitespace() {
            while (!end() && text[index].isWhitespace()) index++
        }

        fun value(): Any {
            skipWhitespace()
            check(!end()) { "Unexpected end of SNBT" }
            return when (text[index]) {
                '{' -> compound()
                '[' -> list()
                '"', '\'' -> string()
                else -> scalar()
            }
        }

        private fun compound(): Map<String, Any> {
            expect('{')
            val out = linkedMapOf<String, Any>()
            skipWhitespace()
            if (peek('}')) {
                index++
                return out
            }
            while (true) {
                skipWhitespace()
                val key = if (text[index] == '"' || text[index] == '\'') string() else bare().toString()
                skipWhitespace()
                expect(':')
                out[key] = value()
                skipWhitespace()
                if (peek(',')) {
                    index++
                    continue
                }
                expect('}')
                return out
            }
        }

        private fun list(): Any {
            expect('[')
            skipWhitespace()
            if (!end() && (text[index] == 'B' || text[index] == 'I' || text[index] == 'L') && index + 1 < text.length && text[index + 1] == ';') {
                val kind = text[index]
                index += 2
                val elements = mutableListOf<Any>()
                skipWhitespace()
                if (peek(']')) {
                    index++
                } else {
                    while (true) {
                        elements += value()
                        skipWhitespace()
                        if (peek(',')) {
                            index++
                            continue
                        }
                        expect(']')
                        break
                    }
                }
                return when (kind) {
                    'B' -> ByteArray(elements.size) { (elements[it] as Number).toByte() }
                    'I' -> IntArray(elements.size) { (elements[it] as Number).toInt() }
                    else -> LongArray(elements.size) { (elements[it] as Number).toLong() }
                }
            }
            val out = mutableListOf<Any>()
            if (peek(']')) {
                index++
                return out
            }
            while (true) {
                out += value()
                skipWhitespace()
                if (peek(',')) {
                    index++
                    continue
                }
                expect(']')
                return out
            }
        }

        private fun string(): String {
            val delimiter = text[index++]
            val out = StringBuilder()
            while (true) {
                check(!end()) { "Unterminated SNBT string" }
                val char = text[index++]
                if (char == delimiter) return out.toString()
                if (char != '\\') {
                    out.append(char)
                    continue
                }
                check(!end()) { "Unterminated SNBT escape" }
                when (val escape = text[index++]) {
                    'b' -> out.append('\b')
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    'f' -> out.append('\u000C')
                    'r' -> out.append('\r')
                    'x' -> {
                        out.append(text.substring(index, index + 2).toInt(16).toChar())
                        index += 2
                    }

                    else -> out.append(escape)
                }
            }
        }

        private fun bare(): CharSequence {
            val start = index
            while (!end() && text[index] !in ",:]}" && !text[index].isWhitespace()) index++
            return text.substring(start, index)
        }

        private fun scalar(): Any {
            val token = bare().toString()
            check(token.isNotEmpty()) { "Empty SNBT scalar" }
            return when {
                token.equals("true", true) -> 1.toByte()
                token.equals("false", true) -> 0.toByte()
                token.equals("nan", true) -> Float.NaN
                token.startsWith("0x") || token.startsWith("-0x") -> parseNumber(token, 16)
                token.endsWith("b", true) -> token.dropLast(1).toByteOrNull() ?: parseNumber(token.dropLast(1), 10).toInt().toByte()
                token.endsWith("s", true) -> token.dropLast(1).toShortOrNull() ?: parseNumber(token.dropLast(1), 10).toInt().toShort()
                token.endsWith("l", true) -> token.dropLast(1).toLongOrNull() ?: parseNumber(token.dropLast(1), 10).toLong()
                token.endsWith("f", true) -> token.dropLast(1).toFloatOrNull() ?: parseNumber(token.dropLast(1), 10).toFloat()
                token.endsWith("d", true) -> token.dropLast(1).toDoubleOrNull() ?: parseNumber(token.dropLast(1), 10).toDouble()
                token == "NaN" -> Double.NaN
                token == "Infinity" -> Double.POSITIVE_INFINITY
                token == "-Infinity" -> Double.NEGATIVE_INFINITY
                else -> token.toIntOrNull() ?: token.toLongOrNull() ?: token.toDoubleOrNull() ?: token
            }
        }

        private fun parseNumber(token: String, radix: Int): Double {
            val negative = token.startsWith("-")
            val digits = token.removePrefix("-").removePrefix("0x").removePrefix("0X")
            val value = digits.toLong(radix)
            return if (negative) -value.toDouble() else value.toDouble()
        }

        private fun peek(char: Char) = !end() && text[index] == char
        private fun expect(char: Char) {
            skipWhitespace()
            check(!end() && text[index] == char) { "Expected '$char' in SNBT" }
            index++
        }
    }
}
