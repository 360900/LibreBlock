/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.primitive

import java.nio.ByteOrder

object LongUtil {

    fun Any?.toLong() = when (this) {
        is Long -> this
        is Number -> this.toLong()
        is String -> java.lang.Long.parseLong(this)
        else -> throw IllegalArgumentException("Unknown long value: $this")
    }

    fun Long.toByteArray(order: ByteOrder): ByteArray {
        var value = this
        val result = ByteArray(Long.SIZE_BYTES)


        for (i in 0 until Long.SIZE_BYTES) {
            val index = if (order == ByteOrder.BIG_ENDIAN) Long.SIZE_BYTES - i - 1 else i
            result[index] = (value and 0xFFL).toByte()
            value = value ushr Byte.SIZE_BITS
        }

        return result
    }
}
