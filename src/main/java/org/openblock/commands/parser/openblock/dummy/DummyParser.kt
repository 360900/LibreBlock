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

package org.openblock.commands.parser.openblock.dummy

import org.openblock.commands.parser.ArgumentParser
import org.openblock.commands.parser.factory.ArgumentParserFactory
import org.openblock.commands.suggestion.Suggestion
import org.openblock.commands.util.CommandReader
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.protocol.protocol.buffers.play.PlayInByteBuffer

object DummyParser : ArgumentParser<Any>, ArgumentParserFactory<DummyParser> {
    override val identifier = openblock("dummy")
    override val examples: List<Any> = listOf("?")

    override fun parse(reader: CommandReader): String {
        return reader.readRest() ?: ""
    }

    override fun getSuggestions(reader: CommandReader): List<Suggestion> {
        return emptyList()
    }

    override fun read(buffer: PlayInByteBuffer) = this
}
