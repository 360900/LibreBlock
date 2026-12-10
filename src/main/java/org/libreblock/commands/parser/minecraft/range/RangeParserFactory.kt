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

package org.libreblock.commands.parser.minecraft.range

import org.libreblock.commands.parser.ArgumentParser
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.parser.minecraft.range._float.FloatRangeParser
import org.libreblock.commands.parser.minecraft.range._int.IntRangeParser
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer


object RangeParserFactory : ArgumentParserFactory<ArgumentParser<*>> {
    override val identifier = libreblock("range")

    override fun read(buffer: PlayInByteBuffer): ArgumentParser<*> {
        val decimals = buffer.readBoolean()
        return if (decimals) {
            FloatRangeParser.read(buffer)
        } else {
            IntRangeParser.read(buffer)
        }
    }


    fun <T> CommandReader.readRange(reader: CommandReader.() -> T?): Pair<T?, T?>? {
        if (!canPeek()) {
            return null
        }
        val start = pointer + peekWhitespaces()
        if (peekNext(start) == '.'.code && peekNext(start + 1) == '.'.code) {
            pointer = start + 2
            val second = reader(this) ?: return null
            return Pair(null, second)
        }
        val first = reader(this) ?: return null
        val dots = pointer + peekWhitespaces()
        if (peekNext(dots) != '.'.code || peekNext(dots + 1) != '.'.code) {
            return Pair(first, first)
        }
        pointer = dots + 2
        val next = peekNext()
        if (next == null || Character.isWhitespace(next) || next == ']'.code || next == ','.code) {
            return Pair(first, null)
        }
        val second = reader(this) ?: return null
        return Pair(first, second)
    }
}
