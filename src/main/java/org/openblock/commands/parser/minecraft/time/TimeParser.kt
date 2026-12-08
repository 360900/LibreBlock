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

package org.openblock.commands.parser.minecraft.time

import org.openblock.commands.parser.ArgumentParser
import org.openblock.commands.parser.brigadier._float.FloatParser
import org.openblock.commands.parser.brigadier._float.FloatParser.Companion.readFloat
import org.openblock.commands.parser.factory.ArgumentParserFactory
import org.openblock.commands.suggestion.Suggestion
import org.openblock.commands.util.CommandReader
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.openblock.protocol.protocol.ProtocolVersions.V_23W03A
import org.openblock.protocol.protocol.buffers.play.PlayInByteBuffer
import kotlin.time.Duration

// TODO: respect minimum
class TimeParser(val minimum: Duration = Duration.ZERO) : ArgumentParser<Duration> {
    override val examples: List<Any> = listOf(2400, "3d", "10s")

    override fun parse(reader: CommandReader): Duration {
        reader.readResult { reader.readTime() }.let { return it.result }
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
        val pointer = reader.pointer
        reader.readFloat() ?: TODO()
        val peek = reader.peekNext() ?: TODO()
        try {
            TimeUnit.fromUnit(peek)
        } catch (error: IllegalArgumentException) {
            throw InvalidTimeUnitError(reader, reader.pointer, peek)
        }
        return emptyList()
    }


    companion object : ArgumentParserFactory<TimeParser> {
        override val identifier = minecraft("time")

        override fun read(buffer: PlayInByteBuffer): TimeParser {
            if (buffer.versionId < V_23W03A) {
                return TimeParser()
            }
            return TimeParser(buffer.readInt().ticks.duration)
        }
    }
}
