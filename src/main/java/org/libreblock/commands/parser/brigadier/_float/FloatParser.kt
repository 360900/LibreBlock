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

package org.libreblock.commands.parser.brigadier._float

import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.commands.parser.brigadier.BrigadierParser
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.commands.util.StringReader
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.KUtil.toResourceLocation

class FloatParser(
    val min: Float = -Float.MAX_VALUE,
    val max: Float = Float.MAX_VALUE,
) : BrigadierParser<Float> {
    override val examples: List<Float> = listOf(1.0f, -1.0f, 1000.0f)

    override fun parse(reader: CommandReader): Float {
        val result = reader.readResult { reader.readFloat() }
        val float = result.result ?: throw FloatParseError(reader, result)
        if (float !in min..max) {
            throw FloatOutOfRangeError(reader, result, min, max)
        }

        return float
    }

    override fun getSuggestions(reader: CommandReader): List<Suggestion> {
        parse(reader)
        return emptyList()
    }


    companion object : ArgumentParserFactory<FloatParser> {
        override val identifier = "brigadier:float".toResourceLocation()
        val DEFAULT = FloatParser()

        override fun read(buffer: PlayInByteBuffer): FloatParser {
            val flags = buffer.readUnsignedByte()
            val min = if (flags.isBitMask(0x01)) buffer.readFloat() else -Float.MAX_VALUE
            val max = if (flags.isBitMask(0x02)) buffer.readFloat() else Float.MAX_VALUE
            return FloatParser(min = min, max = max)
        }

        fun StringReader.readFloat(): Float? {
            return readNumeric()?.toFloatOrNull()
        }

        fun StringReader.readRequiredFloat(): Float {
            readResult { readFloat() }.let { return it.result ?: throw FloatParseError(this, it) }
        }
    }
}
