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

class BrigadierReader(
    val input: String,
    var cursor: Int = 0,
) {
    val totalLength: Int get() = input.length
    val remainingLength: Int get() = input.length - cursor
    val remaining: String get() = input.substring(cursor)
    val read: String get() = input.substring(0, cursor)

    fun copy(): BrigadierReader = BrigadierReader(input, cursor)

    fun canRead(length: Int = 1): Boolean = cursor + length <= input.length

    fun peek(offset: Int = 0): Char = input[cursor + offset]

    fun peekOrNull(offset: Int = 0): Char? = if (cursor + offset < input.length) input[cursor + offset] else null

    fun read(): Char = input[cursor++]

    fun skip(count: Int = 1) {
        cursor += count
    }

    fun skipWhitespace() {
        while (canRead() && Character.isWhitespace(peek())) {
            skip()
        }
    }

    fun expect(char: Char) {
        if (!canRead() || peek() != char) {
            throw CommandSyntaxError.at(this, "parsing.expected", char.toString())
        }
        skip()
    }

    fun readUnquotedString(): String {
        val start = cursor
        while (canRead() && isAllowedInUnquotedString(peek())) {
            skip()
        }
        return input.substring(start, cursor)
    }

    fun readQuotedString(): String {
        if (!canRead()) return ""
        val next = peek()
        if (!isQuotedStringStart(next)) {
            throw CommandSyntaxError.at(this, "parsing.quote.expected.start")
        }
        skip()
        return readStringUntil(next)
    }

    fun readStringUntil(terminator: Char): String {
        val result = StringBuilder()
        var escaped = false
        while (canRead()) {
            val c = read()
            if (escaped) {
                if (c == terminator || c == '\\') {
                    result.append(c)
                    escaped = false
                } else {
                    cursor -= 1
                    throw CommandSyntaxError.at(this, "parsing.quote.escape", c.toString())
                }
            } else if (c == '\\') {
                escaped = true
            } else if (c == terminator) {
                return result.toString()
            } else {
                result.append(c)
            }
        }
        throw CommandSyntaxError.at(this, "parsing.quote.expected.end")
    }

    fun readString(): String {
        if (!canRead()) return ""
        val next = peek()
        if (isQuotedStringStart(next)) {
            skip()
            return readStringUntil(next)
        }
        return readUnquotedString()
    }

    fun readInt(): Int {
        val start = cursor
        while (canRead() && isAllowedNumber(peek())) {
            skip()
        }
        val text = input.substring(start, cursor)
        if (text.isEmpty()) {
            throw CommandSyntaxError.at(this, "parsing.int.expected")
        }
        return try {
            text.toInt()
        } catch (_: NumberFormatException) {
            CommandSyntaxError.resetAndThrow(this, start, "parsing.int.invalid", text)
        }
    }

    fun readLong(): Long {
        val start = cursor
        while (canRead() && isAllowedNumber(peek())) {
            skip()
        }
        val text = input.substring(start, cursor)
        if (text.isEmpty()) {
            throw CommandSyntaxError.at(this, "parsing.long.expected")
        }
        return try {
            text.toLong()
        } catch (_: NumberFormatException) {
            CommandSyntaxError.resetAndThrow(this, start, "parsing.long.invalid", text)
        }
    }

    fun readFloat(): Float {
        val start = cursor
        while (canRead() && isAllowedNumber(peek())) {
            skip()
        }
        val text = input.substring(start, cursor)
        if (text.isEmpty()) {
            throw CommandSyntaxError.at(this, "parsing.float.expected")
        }
        return try {
            text.toFloat()
        } catch (_: NumberFormatException) {
            CommandSyntaxError.resetAndThrow(this, start, "parsing.float.invalid", text)
        }
    }

    fun readDouble(): Double {
        val start = cursor
        while (canRead() && isAllowedNumber(peek())) {
            skip()
        }
        val text = input.substring(start, cursor)
        if (text.isEmpty()) {
            throw CommandSyntaxError.at(this, "parsing.double.expected")
        }
        return try {
            text.toDouble()
        } catch (_: NumberFormatException) {
            CommandSyntaxError.resetAndThrow(this, start, "parsing.double.invalid", text)
        }
    }

    fun readBoolean(): Boolean {
        val start = cursor
        val value = readString()
        if (value.isEmpty()) {
            throw CommandSyntaxError.at(this, "parsing.bool.expected")
        }
        return when (value) {
            "true" -> true
            "false" -> false
            else -> CommandSyntaxError.resetAndThrow(this, start, "parsing.bool.invalid", value)
        }
    }

    fun readUntilSpace(): String {
        val start = cursor
        while (canRead() && peek() != ' ') {
            skip()
        }
        return input.substring(start, cursor)
    }

    companion object {
        fun isAllowedNumber(c: Char): Boolean = c in '0'..'9' || c == '.' || c == '-'

        fun isQuotedStringStart(c: Char): Boolean = c == '"' || c == '\''

        fun isAllowedInUnquotedString(c: Char): Boolean =
            c in '0'..'9' || c in 'A'..'Z' || c in 'a'..'z' || c == '_' || c == '-' || c == '.' || c == '+'
    }
}
