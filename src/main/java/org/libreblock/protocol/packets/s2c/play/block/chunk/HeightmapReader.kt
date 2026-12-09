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

package org.libreblock.protocol.packets.s2c.play.block.chunk

import org.libreblock.data.world.chunk.heightmap.ChunkHeightmaps
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

object HeightmapReader {

    /** Received heightmaps by type; a `null` value means the sent array had the wrong length. */
    fun read(buffer: PlayInByteBuffer, height: Int): Map<Int, IntArray?> {
        val count = buffer.readVarInt()
        val maps: MutableMap<Int, IntArray?> = HashMap()
        if (count < 0) return maps

        val bits = ChunkHeightmaps.bits(height)
        val valuesPerLong = ChunkHeightmaps.valueCount(bits)
        val expectedLongs = ChunkHeightmaps.longCount(height)
        val mask = (1L shl bits) - 1

        for (i in 0 until count) {
            val type = buffer.readVarInt().let { if (it in 0..5) it else 0 }
            val longs = buffer.readVarInt()
            if (longs < 0) throw IllegalArgumentException("Negative heightmap long count $longs")
            if (longs > buffer.remaining / Long.SIZE_BYTES) throw IllegalArgumentException("Heightmap long count $longs above the bytes left")
            val data = buffer.readLongArray(longs)

            if (longs != expectedLongs) {
                maps[type] = null
                continue
            }
            val values = IntArray(VALUES)
            for (index in values.indices) {
                values[index] = ((data[index / valuesPerLong] ushr (index % valuesPerLong * bits)) and mask).toInt()
            }
            maps[type] = values
        }
        return maps
    }

    const val VALUES = 256
}
