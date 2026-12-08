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

package org.libreblock.commands.parser.brigadier._long

import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.commands.parser.brigadier.BrigadierParser
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.commands.util.StringReader
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.KUtil.toResourceLocation

class LongParser(
    val min: Long = Long.MIN_VALUE,
    val max: Long = Long.MAX_VALUE,
) : BrigadierParser<Long> {
    override val examples: List<Long> = listOf(1L, -1L, 1000L)

    override fun parse(reader: CommandReader): Long {
        val result = reader.readResult { reader.readLong() }
        val long = result.result ?: throw LongParseError(reader, result)
        if (long !in min..max) {
            throw LongOutOfRangeError(reader, result, min, max)
        }

        return long
    }

    override fun getSuggestions(reader: CommandReader): List<Suggestion> {
        parse(reader)
        return emptyList()
    }


    companion object : ArgumentParserFactory<LongParser> {
        override val identifier = "brigadier:long".toResourceLocation()
        val DEFAULT = LongParser()

        override fun read(buffer: PlayInByteBuffer): LongParser {
            val flags = buffer.readUnsignedByte()
            val min = if (flags.isBitMask(0x01)) buffer.readLong() else Long.MIN_VALUE
            val max = if (flags.isBitMask(0x02)) buffer.readLong() else Long.MAX_VALUE
            return LongParser(min = min, max = max)
        }

        fun StringReader.readLong(): Long? {
            return readNumeric(decimal = false)?.toLongOrNull()
        }

        fun StringReader.readRequiredLong(): Long {
            readResult { readLong() }.let { return it.result ?: throw LongParseError(this, it) }
        }
    }
}
