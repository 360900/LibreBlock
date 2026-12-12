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

import org.libreblock.commands.arguments.BrigadierReader
import org.libreblock.commands.arguments.CommandSyntaxError
import org.libreblock.commands.arguments.SnbtGrammar
import org.libreblock.commands.errors.parser.ParserError
import org.libreblock.commands.parser.ArgumentParser
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.commands.util.ReadResult
import org.libreblock.commands.util.StringReader
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

/**
 * Inline-or-reference argument types with a loot context set property (command/arguments rule 50): an identifier, else an SNBT value read with the grammar of rules 64 to 72.
 * [slots] adds the slot range pre-check of slot_source.
 */
class LootContextParser(private val slots: Boolean = false) : ArgumentParser<Any> {
    override val examples: List<Any?> = emptyList()

    override fun parse(reader: CommandReader): Any {
        if (slots) {
            val start = reader.pointer
            reader.readUntil(' '.code)?.takeIf { it in SLOT_RANGES }?.let { return it }
            reader.pointer = start
        }
        reader.readResourceLocation()?.let { return it }
        val start = reader.pointer
        val snbt = BrigadierReader(reader.string, start)
        try {
            return SnbtGrammar.parseValue(snbt).also { reader.pointer = snbt.cursor }
        } catch (error: CommandSyntaxError) {
            throw InvalidInlineValueError(reader, ReadResult(start, start, "", null))
        }
    }

    override fun getSuggestions(reader: CommandReader): Collection<Suggestion> = emptyList()

    class Factory(override val identifier: ResourceLocation, private val slots: Boolean = false) : ArgumentParserFactory<LootContextParser> {
        override fun read(buffer: PlayInByteBuffer): LootContextParser {
            check(buffer.readVarInt() in 0..MAX_CONTEXT) { "Loot context set id outside 0..$MAX_CONTEXT" }
            return LootContextParser(slots)
        }
    }

    class InvalidInlineValueError(reader: StringReader, result: ReadResult<*>) : ParserError(reader, result)

    companion object {
        private const val MAX_CONTEXT = 31

        private fun range(name: String, count: Int) = (0 until count).map { "$name.$it" } + "$name.*"

        /** Slot names of command/arguments, Data and identifiers, with the ".*" form of each range. */
        val SLOT_RANGES: Set<String> = buildSet {
            add("contents")
            addAll(range("container", 54))
            addAll(range("hotbar", 9))
            addAll(range("inventory", 27))
            addAll(range("enderchest", 27))
            addAll(range("mob.inventory", 8))
            addAll(range("horse", 15))
            addAll(listOf("weapon", "weapon.mainhand", "weapon.offhand", "weapon.*"))
            addAll(listOf("armor.feet", "armor.legs", "armor.chest", "armor.head", "armor.body", "armor.*"))
            addAll(listOf("saddle", "horse.chest", "player.cursor"))
            addAll(range("player.crafting", 4))
        }
    }
}
