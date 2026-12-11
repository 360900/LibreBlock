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
package org.libreblock.data.text

import org.libreblock.commands.parser.minecraft.target.TargetParser
import org.libreblock.commands.util.CommandReader
import org.libreblock.util.nbt.Snbt
import java.util.*

/** Command syntax checks run while decoding selector, score and nbt text components; each requires the whole string to be consumed. */
object TextSyntax {
    private val IDENTIFIER = Regex("(?:([a-z0-9_.-]*):)?([a-z0-9_./-]*)")

    fun isIdentifier(text: String): Boolean {
        val match = IDENTIFIER.matchEntire(text) ?: return false
        return match.groupValues[1] != ".."
    }

    fun isSelector(text: String): Boolean {
        if (text.startsWith("@")) {
            val reader = CommandReader(text)
            try {
                TargetParser().parse(reader)
            } catch (error: Exception) {
                return false
            }
            return reader.pointer == text.length
        }
        val end = readString(text, 0) ?: return false
        if (end != text.length) return false
        val name = if (text.startsWith("\"") || text.startsWith("'")) text.substring(1, text.length - 1) else text
        return name.isUUID() || name.length in 1..16
    }

    fun isBlockPosition(text: String): Boolean {
        var index = 0
        val local = text.startsWith("^")
        for (axis in 0 until 3) {
            if (axis > 0) {
                if (index >= text.length || text[index] != ' ') return false
                index++
            }
            if (index >= text.length) return false
            when {
                text[index] == '^' -> if (!local) return false else index++
                local -> return false
                text[index] == '~' -> index++
            }
            val start = index
            while (index < text.length && text[index] != ' ') index++
            if (index == start) continue
            val number = text.substring(start, index)
            val relative = start > 0 && (text[start - 1] == '~' || text[start - 1] == '^')
            if (if (relative) number.toDoubleOrNull() == null else number.toIntOrNull() == null) return false
        }
        return index == text.length
    }

    fun isNbtPath(text: String): Boolean {
        var index = 0
        var first = true
        while (index < text.length && text[index] != ' ') {
            when (text[index]) {
                '{' -> {
                    if (!first) return false
                    index = compound(text, index) ?: return false
                }

                '[' -> {
                    index++
                    if (index >= text.length) return false
                    when {
                        text[index] == ']' -> Unit
                        text[index] == '{' -> index = compound(text, index) ?: return false
                        else -> {
                            val start = index
                            while (index < text.length && text[index] != ']') index++
                            if (text.substring(start, index).trim().toIntOrNull() == null) return false
                        }
                    }
                    if (index >= text.length || text[index] != ']') return false
                    index++
                }

                else -> {
                    val start = index
                    index = if (text[index] == '"' || text[index] == '\'') readQuoted(text, index) ?: return false else unquotedName(text, index)
                    if (index == start || (index - start == 2 && text[start] in "\"'")) return false
                    if (index < text.length && text[index] == '{') index = compound(text, index) ?: return false
                }
            }
            first = false
            if (index >= text.length || text[index] == ' ' || text[index] == '[' || text[index] == '{') continue
            if (text[index] != '.') return false
            index++
        }
        return index == text.length
    }

    private fun unquotedName(text: String, start: Int): Int {
        var index = start
        while (index < text.length && text[index] !in " \"'[].{}") index++
        return index
    }

    private fun compound(text: String, start: Int): Int? = try {
        Snbt.readCompound(text, start)
    } catch (error: Exception) {
        null
    }

    private fun readString(text: String, start: Int): Int? {
        if (start < text.length && (text[start] == '"' || text[start] == '\'')) return readQuoted(text, start)
        var index = start
        while (index < text.length && text[index].isUnquoted()) index++
        return index
    }

    private fun readQuoted(text: String, start: Int): Int? {
        val quote = text[start]
        var index = start + 1
        while (index < text.length) {
            when (text[index]) {
                '\\' -> {
                    if (index + 1 >= text.length || (text[index + 1] != quote && text[index + 1] != '\\')) return null
                    index += 2
                }

                quote -> return index + 1
                else -> index++
            }
        }
        return null
    }

    private fun Char.isUnquoted() = this in '0'..'9' || this in 'A'..'Z' || this in 'a'..'z' || this == '_' || this == '-' || this == '.' || this == '+'

    private fun String.isUUID() = try {
        UUID.fromString(this); true
    } catch (error: IllegalArgumentException) {
        false
    }
}
