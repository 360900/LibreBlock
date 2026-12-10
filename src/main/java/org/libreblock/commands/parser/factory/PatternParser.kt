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

package org.libreblock.commands.parser.factory

import org.libreblock.commands.parser.ArgumentParser
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import java.util.regex.Pattern

class PatternParser(
    private val pattern: Pattern,
) : ArgumentParser<String> {
    override val examples: List<Any?> = emptyList()

    override fun parse(reader: CommandReader): String {
        val value = reader.readUnquotedString() ?: throw IllegalArgumentException("Expected a command pattern input")
        if (!pattern.matcher(value).matches()) throw IllegalArgumentException("Input does not match the command pattern")
        return value
    }

    override fun getSuggestions(reader: CommandReader): Collection<Suggestion> = emptyList()

    companion object : ArgumentParserFactory<PatternParser> {
        override val identifier = minecraft("pattern")

        override fun read(buffer: PlayInByteBuffer): PatternParser {
            val pattern = try {
                Pattern.compile(buffer.readString())
            } catch (error: Exception) {
                throw IllegalArgumentException("Invalid command pattern", error)
            }
            buffer.readOptional { buffer.readNbtChatComponent() } // display error
            return PatternParser(pattern)
        }
    }
}
