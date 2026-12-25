/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.options

/** The message is for the log and never quotes the options. */
class OptionsSyntaxException(message: String) : RuntimeException(message)

/** Small JSON reader and writer for option values; lenient mode also takes unquoted and single quoted strings. */
class OptionsJson private constructor(private val text: String, private val lenient: Boolean) {
    private var index = 0
    private var depth = 0

    private fun fail(message: String): Nothing = throw OptionsSyntaxException("$message at $index")

    private fun skip() {
        while (index < text.length && text[index].isWhitespace()) index++
    }

    private fun value(): Any? {
        skip()
        if (index >= text.length) fail("Unexpected end")
        return when (val char = text[index]) {
            '{' -> nested(::obj)
            '[' -> nested(::array)
            '"' -> string('"')
            '\'' -> if (lenient) string('\'') else fail("Unexpected '")
            else -> if (char == '-' || char.isDigit()) number() else literal()
        }
    }

    /** A damaged file must not overflow the stack. */
    private fun <T> nested(read: () -> T): T {
        if (++depth > MAX_DEPTH) fail("Nested too deeply")
        return read().also { depth-- }
    }

    private fun obj(): Map<String, Any?> {
        index++
        val map = LinkedHashMap<String, Any?>()
        skip()
        if (text.getOrNull(index) == '}') return map.also { index++ }
        while (true) {
            val key = value() as? String ?: fail("Expected key")
            skip()
            if (text.getOrNull(index) != ':') fail("Expected ':'")
            index++
            map[key] = value()
            skip()
            when (text.getOrNull(index)) {
                ',' -> index++
                '}' -> return map.also { index++ }
                else -> fail("Expected ',' or '}'")
            }
        }
    }

    private fun array(): List<Any?> {
        index++
        val list = ArrayList<Any?>()
        skip()
        if (text.getOrNull(index) == ']') return list.also { index++ }
        while (true) {
            list += value()
            skip()
            when (text.getOrNull(index)) {
                ',' -> index++
                ']' -> return list.also { index++ }
                else -> fail("Expected ',' or ']'")
            }
        }
    }

    private fun string(quote: Char): String {
        index++
        val builder = StringBuilder()
        while (true) {
            if (index >= text.length) fail("Unterminated string")
            val char = text[index++]
            when (char) {
                quote -> return builder.toString()
                '\\' -> {
                    if (index >= text.length) fail("Unterminated escape")
                    when (val escaped = text[index++]) {
                        'n' -> builder.append('\n')
                        't' -> builder.append('\t')
                        'r' -> builder.append('\r')
                        'b' -> builder.append('\b')
                        'f' -> builder.append('\u000C')
                        'u' -> {
                            if (index + 4 > text.length) fail("Bad unicode escape")
                            builder.append(text.substring(index, index + 4).toIntOrNull(16)?.toChar() ?: fail("Bad unicode escape"))
                            index += 4
                        }
                        else -> builder.append(escaped)
                    }
                }
                else -> builder.append(char)
            }
        }
    }

    private fun number(): Any {
        val start = index
        if (text[index] == '-') index++
        while (index < text.length && (text[index].isDigit() || text[index] in ".eE+-")) index++
        val token = text.substring(start, index)
        if (token.none { it in ".eE" }) token.toLongOrNull()?.let { return it }
        return token.toDoubleOrNull() ?: if (lenient) token else fail("Bad number")
    }

    private fun literal(): Any? {
        val start = index
        while (index < text.length && !text[index].isWhitespace() && text[index] !in "{}[]:,;=#/\\") index++
        val token = text.substring(start, index)
        if (token.isEmpty()) fail("Unexpected character")
        return when (token) {
            "true" -> true
            "false" -> false
            "null" -> null
            else -> if (lenient) token else fail("Unexpected text")
        }
    }

    private fun document(): Any? {
        val value = value()
        skip()
        if (index < text.length) fail("Trailing data")
        return value
    }

    companion object {
        private const val MAX_DEPTH = 512

        fun lenient(text: String) = OptionsJson(text, true).document()
        fun strict(text: String) = OptionsJson(text, false).document()

        fun quote(value: String) = buildString {
            append('"')
            for (char in value) when {
                char == '"' -> append("\\\"")
                char == '\\' -> append("\\\\")
                char == '\n' -> append("\\n")
                char == '\r' -> append("\\r")
                char == '\t' -> append("\\t")
                char < ' ' -> append("\\u%04x".format(char.code))
                else -> append(char)
            }
            append('"')
        }

        fun write(value: Any?): String = when (value) {
            null -> "null"
            is String -> quote(value)
            is Boolean, is Int, is Long, is Double, is Float -> value.toString()
            is List<*> -> value.joinToString(",", "[", "]") { write(it) }
            is Map<*, *> -> value.entries.joinToString(",", "{", "}") { quote(it.key.toString()) + ":" + write(it.value) }
            else -> throw IllegalArgumentException("Can not write $value")
        }
    }
}
