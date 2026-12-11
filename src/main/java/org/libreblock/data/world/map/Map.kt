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

package org.libreblock.data.world.map

class MapRecord(
    val id: Int,
    val scale: Byte,
    val locked: Boolean,
    val colors: ByteArray = ByteArray(SIZE * SIZE),
    decorations: List<MapPin> = emptyList(),
) {
    @Volatile
    var decorations: List<MapPin> = decorations

    fun applyPatch(startColumn: Int, startRow: Int, columns: Int, rows: Int, patch: ByteArray) {
        for (c in 0 until columns) {
            for (r in 0 until rows) {
                colors[(startColumn + c) + SIZE * (startRow + r)] = patch[c + columns * r]
            }
        }
    }

    companion object {
        const val SIZE = 128
        const val PIXEL_COUNT = SIZE * SIZE
    }
}
