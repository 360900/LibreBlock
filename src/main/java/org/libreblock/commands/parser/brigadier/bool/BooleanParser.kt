/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.parser.brigadier.bool

import org.libreblock.commands.errors.suggestion.NoSuggestionError
import org.libreblock.commands.parser.brigadier.BrigadierParser
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.suggestion.util.SuggestionUtil
import org.libreblock.commands.util.CommandReader
import org.libreblock.commands.util.StringReader
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.KUtil.toResourceLocation

object BooleanParser : BrigadierParser<Boolean>, ArgumentParserFactory<BooleanParser> {
    override val identifier = "brigadier:bool".toResourceLocation()
    override val examples: List<Boolean> = listOf(true, false)

    override fun parse(reader: CommandReader): Boolean {
        return reader.readRequiredBoolean()
    }

    fun StringReader.readBoolean(): Boolean? {
        return when (readUnquotedString()) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }


    fun CommandReader.readRequiredBoolean(): Boolean {
        readResult { readBoolean() }.let { return it.result ?: throw BooleanParseError(this, it) }
    }

    override fun getSuggestions(reader: CommandReader): List<Suggestion> {
        val text = reader.readResult { reader.readUnquotedString() }
        return SuggestionUtil.suggest(examples, text.start, text.result, true) ?: throw NoSuggestionError(reader, text)
    }

    override fun read(buffer: PlayInByteBuffer) = this
}
