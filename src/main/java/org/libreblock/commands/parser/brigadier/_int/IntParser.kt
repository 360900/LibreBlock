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

package org.libreblock.commands.parser.brigadier._int

import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.commands.parser.brigadier.BrigadierParser
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.commands.util.StringReader
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.KUtil.toResourceLocation

class IntParser(
    val min: Int = Int.MIN_VALUE,
    val max: Int = Int.MAX_VALUE,
) : BrigadierParser<Int> {
    override val examples: List<Int> = listOf(1, -1, 1000)

    override fun parse(reader: CommandReader): Int {
        val result = reader.readResult { reader.readInt() }
        val int = result.result ?: throw IntParseError(reader, result)
        if (int !in min..max) {
            throw IntOutOfRangeError(reader, result, min, max)
        }

        return int
    }

    override fun getSuggestions(reader: CommandReader): List<Suggestion> {
        parse(reader)
        return emptyList()
    }

    companion object : ArgumentParserFactory<IntParser> {
        override val identifier = "brigadier:integer".toResourceLocation()
        val DEFAULT = IntParser()

        override fun read(buffer: PlayInByteBuffer): IntParser {
            val flags = buffer.readUnsignedByte()
            val min = if (flags.isBitMask(0x01)) buffer.readInt() else Int.MIN_VALUE
            val max = if (flags.isBitMask(0x02)) buffer.readInt() else Int.MAX_VALUE
            return IntParser(min = min, max = max)
        }

        fun StringReader.readInt(): Int? {
            return readNumeric(decimal = false)?.toIntOrNull()
        }

        fun StringReader.readRequiredInt(): Int {
            readResult { readInt() }.let { return it.result ?: throw IntParseError(this, it) }
        }
    }
}
