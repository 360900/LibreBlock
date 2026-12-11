/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.arguments

import org.libreblock.data.registries.identified.ResourceLocation

/** Rule 34: Identifier reader. */
object IdentifierReader {

    fun isAllowedChar(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'z' || c == '_' || c == ':' || c == '/' || c == '.' || c == '-'

    fun isValidNamespaceChar(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'z' || c == '_' || c == '.' || c == '-'

    fun isValidPathChar(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'z' || c == '_' || c == '.' || c == '-' || c == '/'

    fun isValidNamespace(ns: String): Boolean {
        if (ns == "..") return false
        for (c in ns) {
            if (!isValidNamespaceChar(c)) return false
        }
        return true
    }

    fun isValidPath(path: String): Boolean {
        for (c in path) {
            if (!isValidPathChar(c)) return false
        }
        return true
    }

    fun parseOrNull(raw: String): ResourceLocation? {
        val colon = raw.indexOf(':')
        val namespace: String
        val path: String
        when {
            colon < 0 -> {
                namespace = "minecraft"
                path = raw
            }

            colon == 0 -> {
                namespace = "minecraft"
                path = raw.substring(1)
            }

            else -> {
                namespace = raw.substring(0, colon)
                path = raw.substring(colon + 1)
            }
        }
        if (!isValidNamespace(namespace) || !isValidPath(path)) return null
        return ResourceLocation(namespace, path)
    }

    fun read(reader: BrigadierReader): ResourceLocation {
        val start = reader.cursor
        while (reader.canRead() && isAllowedChar(reader.peek())) {
            reader.skip()
        }
        val raw = reader.input.substring(start, reader.cursor)
        return parseOrNull(raw) ?: CommandSyntaxError.resetAndThrow(reader, start, "argument.id.invalid")
    }

    fun readNonEmpty(reader: BrigadierReader): ResourceLocation {
        val start = reader.cursor
        while (reader.canRead() && isAllowedChar(reader.peek())) {
            reader.skip()
        }
        val raw = reader.input.substring(start, reader.cursor)
        if (raw.isEmpty()) {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.id.invalid")
        }
        return parseOrNull(raw) ?: CommandSyntaxError.resetAndThrow(reader, start, "argument.id.invalid")
    }
}

/** Rule 35: Ranges (int_range, float_range, selector ranges). */
data class IntBounds(val min: Int?, val max: Int?)
data class DoubleBounds(val min: Double?, val max: Double?)
data class FloatBounds(val min: Float?, val max: Float?)

object RangeReader {

    private fun isAllowedRangeNumberChar(reader: BrigadierReader): Boolean {
        val c = reader.peek()
        if (c in '0'..'9' || c == '-') return true
        if (c == '.') {
            return !reader.canRead(2) || reader.peek(1) != '.'
        }
        return false
    }

    private fun readNumberText(reader: BrigadierReader): String {
        val start = reader.cursor
        while (reader.canRead() && isAllowedRangeNumberChar(reader)) {
            reader.skip()
        }
        return reader.input.substring(start, reader.cursor)
    }

    private fun <T : Comparable<T>> readRange(
        reader: BrigadierReader,
        checkSwapped: Boolean,
        invalidKey: String,
        parser: (String) -> T,
    ): Pair<T?, T?> {
        val start = reader.cursor
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.range.empty")
        }
        val minText = readNumberText(reader)
        val hasDots = reader.canRead(2) && reader.peek() == '.' && reader.peek(1) == '.'
        val maxText = if (hasDots) {
            reader.skip(2)
            readNumberText(reader)
        } else {
            minText
        }
        if (minText.isEmpty() && maxText.isEmpty()) {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.range.empty")
        }
        val min = if (minText.isEmpty()) null else try {
            parser(minText)
        } catch (_: NumberFormatException) {
            CommandSyntaxError.resetAndThrow(reader, start, invalidKey, minText)
        }
        val max = if (maxText.isEmpty()) null else if (!hasDots) min else try {
            parser(maxText)
        } catch (_: NumberFormatException) {
            CommandSyntaxError.resetAndThrow(reader, start, invalidKey, maxText)
        }
        if (checkSwapped && min != null && max != null && min > max) {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.range.swapped")
        }
        return min to max
    }

    fun readIntRange(reader: BrigadierReader): IntBounds {
        val (min, max) = readRange(reader, checkSwapped = true, invalidKey = "parsing.int.invalid") { it.toInt() }
        return IntBounds(min, max)
    }

    fun readDoubleRange(reader: BrigadierReader): DoubleBounds {
        val (min, max) = readRange(reader, checkSwapped = true, invalidKey = "parsing.double.invalid") { it.toDouble() }
        return DoubleBounds(min, max)
    }

    fun readFloatRange(reader: BrigadierReader, checkSwapped: Boolean = false): FloatBounds {
        val (min, max) = readRange(reader, checkSwapped = checkSwapped, invalidKey = "parsing.float.invalid") { it.toFloat() }
        return FloatBounds(min, max)
    }
}

/** Rule 36: Coordinates (world and local, 2D and 3D). */
data class WorldCoordinate(val value: Double, val relative: Boolean)

sealed interface ParsedCoordinates3D {
    data class World(val x: WorldCoordinate, val y: WorldCoordinate, val z: WorldCoordinate) : ParsedCoordinates3D
    data class Local(val left: Double, val up: Double, val forwards: Double) : ParsedCoordinates3D
}

sealed interface ParsedCoordinates2D {
    data class World(val x: WorldCoordinate, val z: WorldCoordinate) : ParsedCoordinates2D
    data class Local(val left: Double, val forwards: Double) : ParsedCoordinates2D
}

object CoordinateReader {

    fun readWorldInt(reader: BrigadierReader): WorldCoordinate {
        if (reader.canRead() && reader.peek() == '^') {
            throw CommandSyntaxError.at(reader, "argument.pos.mixed")
        }
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.pos.missing.int")
        }
        val relative = if (reader.peek() == '~') {
            reader.skip()
            true
        } else {
            false
        }
        val value = if (reader.canRead() && reader.peek() != ' ') {
            if (relative) reader.readDouble() else reader.readInt().toDouble()
        } else {
            0.0
        }
        return WorldCoordinate(value, relative)
    }

    fun readWorldDouble(reader: BrigadierReader, center: Boolean): WorldCoordinate {
        if (reader.canRead() && reader.peek() == '^') {
            throw CommandSyntaxError.at(reader, "argument.pos.mixed")
        }
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.pos.missing.double")
        }
        val relative = if (reader.peek() == '~') {
            reader.skip()
            true
        } else {
            false
        }
        val numStart = reader.cursor
        var value = if (reader.canRead() && reader.peek() != ' ') {
            reader.readDouble()
        } else {
            0.0
        }
        val rawNum = reader.input.substring(numStart, reader.cursor)
        if (center && !relative && '.' !in rawNum) {
            value += 0.5
        }
        return WorldCoordinate(value, relative)
    }

    private fun readLocalAxis(reader: BrigadierReader, argStart: Int): Double {
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.pos.missing.double")
        }
        if (reader.peek() != '^') {
            CommandSyntaxError.resetAndThrow(reader, argStart, "argument.pos.mixed")
        }
        reader.skip()
        return if (reader.canRead() && reader.peek() != ' ') reader.readDouble() else 0.0
    }

    fun read3D(reader: BrigadierReader, integer: Boolean, autoCenter: Boolean): ParsedCoordinates3D {
        val start = reader.cursor
        if (reader.canRead() && reader.peek() == '^') {
            val left = readLocalAxis(reader, start)
            if (!reader.canRead() || reader.peek() != ' ') {
                CommandSyntaxError.resetAndThrow(reader, start, "argument.pos3d.incomplete")
            }
            reader.skip()
            val up = readLocalAxis(reader, start)
            if (!reader.canRead() || reader.peek() != ' ') {
                CommandSyntaxError.resetAndThrow(reader, start, "argument.pos3d.incomplete")
            }
            reader.skip()
            val forwards = readLocalAxis(reader, start)
            return ParsedCoordinates3D.Local(left, up, forwards)
        }
        val x = if (integer) readWorldInt(reader) else readWorldDouble(reader, autoCenter)
        if (!reader.canRead() || reader.peek() != ' ') {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.pos3d.incomplete")
        }
        reader.skip()
        val y = if (integer) readWorldInt(reader) else readWorldDouble(reader, center = false)
        if (!reader.canRead() || reader.peek() != ' ') {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.pos3d.incomplete")
        }
        reader.skip()
        val z = if (integer) readWorldInt(reader) else readWorldDouble(reader, autoCenter)
        return ParsedCoordinates3D.World(x, y, z)
    }

    fun read2D(reader: BrigadierReader, integer: Boolean, autoCenter: Boolean): ParsedCoordinates2D {
        val start = reader.cursor
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.pos2d.incomplete")
        }
        if (reader.peek() == '^') {
            val left = readLocalAxis(reader, start)
            if (!reader.canRead() || reader.peek() != ' ') {
                CommandSyntaxError.resetAndThrow(reader, start, "argument.pos2d.incomplete")
            }
            reader.skip()
            val forwards = readLocalAxis(reader, start)
            return ParsedCoordinates2D.Local(left, forwards)
        }
        val x = if (integer) readWorldInt(reader) else readWorldDouble(reader, autoCenter)
        if (!reader.canRead() || reader.peek() != ' ') {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.pos2d.incomplete")
        }
        reader.skip()
        val z = if (integer) readWorldInt(reader) else readWorldDouble(reader, autoCenter)
        return ParsedCoordinates2D.World(x, z)
    }
}
