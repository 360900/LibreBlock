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

package org.libreblock.data.world.container.palette.data

import org.libreblock.data.world.container.palette.data.array.ArrayPaletteData
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

interface PaletteData {
    val isEmpty: Boolean
    val size: Int

    fun get(index: Int): Int

    /** Writes every entry to [target], the same as [get] for each index. */
    fun get(target: IntArray) {
        for (index in 0 until size) target[index] = get(index)
    }

    fun read(buffer: PlayInByteBuffer)

    fun free()

    companion object {
        private val IDS = ThreadLocal.withInitial { IntArray(0) }

        /** Every entry of [data] in a buffer of the calling thread, valid until its next call. */
        fun ids(data: PaletteData): IntArray {
            var ids = IDS.get()
            if (ids.size < data.size) ids = IntArray(data.size).also { IDS.set(it) }
            data.get(ids)
            return ids
        }

        fun create(bits: Int, size: Int): PaletteData {
            return when (bits) {
                0 -> EmptyPaletteData(size)
                else -> ArrayPaletteData(bits, size)
            }
        }
    }
}
