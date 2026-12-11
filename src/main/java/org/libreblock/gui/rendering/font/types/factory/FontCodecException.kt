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


package org.libreblock.gui.rendering.font.types.factory

import org.libreblock.data.registries.identified.ResourceLocation

/**
 * Invalid font definition json; only the file of that pack is skipped
 */
class FontCodecException(message: String) : IllegalArgumentException(message) {

    companion object {

        fun Map<String, Any?>.float(key: String, default: Float? = null): Float = when (val value = this[key]) {
            null -> default ?: throw FontCodecException("$key missing")
            is Number -> value.toFloat()
            else -> throw FontCodecException("$key is not a number: $value")
        }

        fun Map<String, Any?>.int(key: String, default: Int? = null): Int = when (val value = this[key]) {
            null -> default ?: throw FontCodecException("$key missing")
            is Int, is Long, is Short, is Byte -> (value as Number).toInt()
            else -> throw FontCodecException("$key is not an integer: $value")
        }

        fun Map<String, Any?>.string(key: String): String = this[key] as? String ?: throw FontCodecException("$key missing")

        fun Map<String, Any?>.location(key: String): ResourceLocation = try {
            ResourceLocation.of(string(key))
        } catch (error: IllegalArgumentException) {
            throw FontCodecException("Invalid $key: ${error.message}")
        }

        fun Any?.codePoint(): Int {
            val string = this as? String ?: throw FontCodecException("Not a string: $this")
            if (string.isEmpty() || string.codePointCount(0, string.length) != 1) throw FontCodecException("Not a single code point: $string")
            return string.codePointAt(0)
        }
    }
}
