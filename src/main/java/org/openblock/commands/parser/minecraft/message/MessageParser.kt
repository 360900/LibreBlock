/*
 * OpenBlock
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

package org.openblock.commands.parser.minecraft.message

import org.openblock.commands.parser.ArgumentParser
import org.openblock.commands.parser.SignedParser
import org.openblock.commands.parser.brigadier.string.StringParser
import org.openblock.commands.parser.factory.ArgumentParserFactory
import org.openblock.commands.suggestion.Suggestion
import org.openblock.commands.util.CommandReader
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.protocol.protocol.buffers.play.PlayInByteBuffer

object MessageParser : ArgumentParser<String>, ArgumentParserFactory<MessageParser>, SignedParser {
    override val identifier = minecraft("message")
    override val examples: List<Any> = listOf("hi there!")
    private val parser = StringParser(StringParser.StringModes.GREEDY)

    override fun parse(reader: CommandReader): String {
        if (!reader.canPeek()) {
            return ""
        }
        return parser.parse(reader)
    }

    override fun getSuggestions(reader: CommandReader): List<Suggestion> {
        return emptyList()
    }

    override fun read(buffer: PlayInByteBuffer) = this
}
