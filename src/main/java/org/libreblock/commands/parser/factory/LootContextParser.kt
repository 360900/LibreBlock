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
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

/** Argument types whose only wire property is a loot context set, which this client does not use yet. */
object LootContextParser : ArgumentParser<String>, ArgumentParserFactory<LootContextParser> {
    override val identifier = libreblock("loot_context")
    override val examples: List<Any?> = emptyList()

    override fun parse(reader: CommandReader): String = reader.readString() ?: ""
    override fun getSuggestions(reader: CommandReader): Collection<Suggestion> = emptyList()

    override fun read(buffer: PlayInByteBuffer): LootContextParser {
        check(buffer.readVarInt() in 0..MAX_CONTEXT) { "Loot context set id outside 0..$MAX_CONTEXT" }
        return this
    }

    private const val MAX_CONTEXT = 31
}
