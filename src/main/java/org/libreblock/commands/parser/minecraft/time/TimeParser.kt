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

package org.libreblock.commands.parser.minecraft.time

import org.libreblock.commands.parser.ArgumentParser
import org.libreblock.commands.parser.brigadier._float.FloatParser
import org.libreblock.commands.parser.brigadier._float.FloatParser.Companion.readFloat
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import kotlin.time.Duration

class TimeParser(val minimum: Duration = Duration.ZERO) : ArgumentParser<Duration> {
    override val examples: List<Any> = listOf(2400, "3d", "10s")

    override fun parse(reader: CommandReader): Duration {
        val result = reader.readResult { reader.readTime() }
        val time = result.result
        if (time < minimum) {
            throw TimeOutOfRangeError(reader, result, minimum)
        }
        return time
    }

    fun CommandReader.readTime(): Duration {
        val time = FloatParser.DEFAULT.parse(this)

        val unit: TimeUnit
        val peek = peekNext()
        try {
            unit = TimeUnit.fromUnit(peek)
            readNext()
        } catch (error: IllegalArgumentException) {
            throw InvalidTimeUnitError(this, this.pointer, peek)
        }
        return unit.convert(time)
    }

    override fun getSuggestions(reader: CommandReader): List<Suggestion> {
        if (reader.readFloat() == null) {
            return emptyList()
        }
        val pointer = reader.pointer
        val peek = reader.peekNext() ?: return TimeUnit.UNITS.map { Suggestion(pointer, it) }
        if (peek == ' '.code) {
            return emptyList()
        }
        val input = String(Character.toChars(peek))
        return TimeUnit.UNITS.filter { it.startsWith(input) }.map { Suggestion(pointer, it) }
    }


    companion object : ArgumentParserFactory<TimeParser> {
        override val identifier = minecraft("time")

        override fun read(buffer: PlayInByteBuffer): TimeParser {
            val flags = buffer.readUnsignedByte()
            val minimum = if (flags and 0x01 != 0) buffer.readInt().ticks.duration else Duration.ZERO
            if (flags and 0x02 != 0) buffer.readInt()
            return TimeParser(minimum)
        }
    }
}
