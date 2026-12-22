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

import org.libreblock.commands.arguments.BrigadierReader
import org.libreblock.commands.arguments.CommandParseContext
import org.libreblock.commands.arguments.CommandRegistryView
import org.libreblock.commands.arguments.CommandSyntaxError
import org.libreblock.commands.arguments.CoordinateReader
import org.libreblock.commands.arguments.EntitySelectorParser
import org.libreblock.commands.arguments.NbtPathParser
import org.libreblock.data.builtin.EntityTypeTable
import org.libreblock.data.registries.identified.ResourceLocation
import java.util.*

/** Command syntax checks run while decoding selector, score and nbt text components; each requires the whole string to be consumed. */
object TextSyntax {
    private val IDENTIFIER = Regex("(?:([a-z0-9_.-]*):)?([a-z0-9_./-]*)")

    private val SELECTOR_CONTEXT = CommandParseContext.restricted(
        registries = object : CommandRegistryView {
            override fun hasLookupRegistry(registry: ResourceLocation) = registry == CommandRegistryView.ENTITY_TYPE_REGISTRY
            override fun elementIds(registry: ResourceLocation) =
                if (registry == CommandRegistryView.ENTITY_TYPE_REGISTRY) EntityTypeTable.entries else emptyList()
        },
    )

    fun isIdentifier(text: String): Boolean {
        val match = IDENTIFIER.matchEntire(text) ?: return false
        return match.groupValues[1] != ".."
    }

    fun isSelector(text: String): Boolean {
        if (text.startsWith("@")) {
            val reader = BrigadierReader(text)
            try {
                EntitySelectorParser(reader, allowSelectors = true, context = SELECTOR_CONTEXT).parse()
            } catch (_: Exception) {
                return false
            }
            return reader.cursor == text.length
        }
        val end = readString(text, 0) ?: return false
        if (end != text.length) return false
        val name = if (text.startsWith("\"") || text.startsWith("'")) text.substring(1, text.length - 1) else text
        return name.isUUID() || name.length in 1..16
    }

    fun isBlockPosition(text: String): Boolean {
        val reader = BrigadierReader(text)
        return try {
            CoordinateReader.read3D(reader, integer = true, autoCenter = false)
            reader.cursor == text.length
        } catch (_: CommandSyntaxError) {
            false
        }
    }

    fun isNbtPath(text: String): Boolean {
        val reader = BrigadierReader(text)
        return try {
            NbtPathParser.parse(reader)
            reader.cursor == text.length
        } catch (_: CommandSyntaxError) {
            false
        }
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
