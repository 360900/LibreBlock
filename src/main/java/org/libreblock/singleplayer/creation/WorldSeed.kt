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

package org.libreblock.singleplayer.creation

import java.util.Random

/** The seed box of spec ui/world-create statements 32 and 33. */
object WorldSeed {

    fun random() = Random().nextLong()

    /** A blank text draws [random]; a signed decimal 64-bit integer (any Unicode decimal digits) is that value; else the string hash. */
    fun parse(text: String, random: () -> Long = ::random): Long {
        val trimmed = text.trim { it <= ' ' }
        if (trimmed.isEmpty()) return random()
        return try {
            java.lang.Long.parseLong(trimmed)
        } catch (_: NumberFormatException) {
            trimmed.hashCode().toLong()
        }
    }
}
