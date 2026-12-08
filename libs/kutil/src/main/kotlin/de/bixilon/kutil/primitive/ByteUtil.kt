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

object ByteUtil {

    // https://www.chessprogramming.org/Population_Count
    fun Byte.bitCount(): Int {
        var i = this.toInt() and 0xFF // treat byte as unsigned
        i -= (i ushr 1) and 0x55
        i = (i and 0x33) + ((i ushr 2) and 0x33)
        i = (i + (i ushr 4)) and 0x0F
        return i // 0..8
    }
}
