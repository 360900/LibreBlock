/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.assets.pack

import java.math.BigInteger

class PackMetadataException(message: String) : Exception(message)

internal fun jsonInt(value: Any?): Int = when (value) {
    is Byte, is Short, is Int -> value.toInt()
    is Long -> value.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt() ?: throw PackMetadataException("Not a 32-bit integer: $value")
    is BigInteger -> value.takeIf { it >= BigInteger.valueOf(Int.MIN_VALUE.toLong()) && it <= BigInteger.valueOf(Int.MAX_VALUE.toLong()) }?.toInt() ?: throw PackMetadataException("Not a 32-bit integer: $value")
    else -> throw PackMetadataException("Not an integer: $value")
}

data class PackFormat(val major: Int, val minor: Int) : Comparable<PackFormat> {

    override fun compareTo(other: PackFormat): Int {
        val major = major.compareTo(other.major)
        if (major != 0) return major
        return minor.compareTo(other.minor)
    }

    override fun toString() = if (minor == OPEN) "$major.*" else "$major.$minor"

    companion object {
        const val OPEN = Int.MAX_VALUE
        const val LAST_WITHOUT_MINORS = 64
        const val MIN_MULTI_VERSION = 15
        val GAME = PackFormat(104, 0)

        fun read(value: Any?, max: Boolean): PackFormat {
            val parts = when (value) {
                is Number -> listOf(value)
                is List<*> -> value.also { if (it.size !in 1..256) throw PackMetadataException("Format version needs 1 to 256 elements: $value") }
                else -> throw PackMetadataException("Not a format version: $value")
            }.map { jsonInt(it).takeIf { number -> number >= 0 } ?: throw PackMetadataException("Not a non-negative integer: $it") }
            return PackFormat(parts[0], parts.getOrNull(1) ?: if (max) OPEN else 0)
        }
    }
}

/** The game's format version and last format without minor versions (L) of a pack type (data/resource-packs 13 and 14; spec ui/world-create statement 57 for data packs). */
data class PackType(val game: PackFormat, val last: Int) {
    companion object {
        val RESOURCES = PackType(PackFormat.GAME, PackFormat.LAST_WITHOUT_MINORS)
        val DATA = PackType(PackFormat(129, 0), 81)
    }
}

enum class PackCompatibility(val key: String?) {
    TOO_OLD("old"),
    TOO_NEW("new"),
    UNKNOWN("unknown"),
    COMPATIBLE(null),
    ;

    val compatible get() = this == COMPATIBLE
}

data class FormatRange(val min: PackFormat, val max: PackFormat) {

    operator fun contains(format: PackFormat) = format >= min && format <= max

    fun compatibility(game: PackFormat = PackFormat.GAME) = when {
        min.major == PackFormat.OPEN -> PackCompatibility.UNKNOWN
        max < game -> PackCompatibility.TOO_OLD
        game < min -> PackCompatibility.TOO_NEW
        else -> PackCompatibility.COMPATIBLE
    }

    override fun toString() = "$min to $max"

    companion object {
        val UNKNOWN = FormatRange(PackFormat(PackFormat.OPEN, PackFormat.OPEN), PackFormat(PackFormat.OPEN, PackFormat.OPEN))

        fun ofMajors(first: Int, last: Int) = FormatRange(PackFormat(first, 0), PackFormat(last, 0))

        fun readInt(value: Any?): Int = jsonInt(value)

        fun readIntRange(value: Any?): IntRange {
            val (first, last) = when (value) {
                is Number -> jsonInt(value).let { Pair(it, it) }
                is List<*> -> value.takeIf { it.size == 2 }?.let { Pair(readInt(it[0]), readInt(it[1])) } ?: throw PackMetadataException("Integer range needs two values: $value")
                is Map<*, *> -> Pair(readInt(value["min_inclusive"]), readInt(value["max_inclusive"]))
                else -> throw PackMetadataException("Not an integer range: $value")
            }
            if (first > last) throw PackMetadataException("Invalid integer range: $first > $last")
            return first..last
        }

        /** [packFormat] is ignored and not required when [overlay] is set; [multiVersion] forces the "min major at most L" branch */
        fun validate(min: PackFormat?, max: PackFormat?, supported: IntRange?, packFormat: Int?, overlay: Boolean = false, multiVersion: Boolean = false, last: Int = PackFormat.LAST_WITHOUT_MINORS): FormatRange {
            fun checkPackFormat(range: IntRange, required: Boolean) {
                if (overlay) return
                if (packFormat == null) {
                    if (required) throw PackMetadataException("pack_format is required")
                    return
                }
                if (packFormat !in range || packFormat < PackFormat.MIN_MULTI_VERSION) throw PackMetadataException("pack_format $packFormat outside of $range or below ${PackFormat.MIN_MULTI_VERSION}")
            }
            if ((min == null) != (max == null)) throw PackMetadataException("min_format and max_format must both be present")
            if (min != null && max != null) {
                if (min > max) throw PackMetadataException("min_format $min above max_format $max")
                if (min.major > last && !multiVersion) {
                    if (supported != null) throw PackMetadataException("supported_formats is deprecated with min_format above $last")
                    checkPackFormat(min.major..max.major, false)
                } else {
                    if (supported == null) throw PackMetadataException("supported_formats is required")
                    if (supported.first != min.major) throw PackMetadataException("supported_formats must start at ${min.major}")
                    if (supported.last != max.major && supported.last != last) throw PackMetadataException("supported_formats must end at ${max.major} or $last")
                    checkPackFormat(min.major..max.major, true)
                }
                return FormatRange(min, max)
            }
            if (supported != null) {
                if (supported.last > last) throw PackMetadataException("supported_formats ends above $last")
                checkPackFormat(supported, true)
                return ofMajors(supported.first, supported.last)
            }
            if (packFormat != null && !overlay) {
                if (packFormat > last) throw PackMetadataException("pack_format $packFormat above $last needs min_format and max_format")
                return ofMajors(packFormat, packFormat)
            }
            throw PackMetadataException("No format given")
        }
    }
}
