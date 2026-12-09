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

package org.libreblock.data.world.chunk.light

import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import java.util.*

/** Light masks and arrays of a chunk with light or light update packet, before the light task hands them over. */
class LightData(
    val skyMask: BitSet,
    val blockMask: BitSet,
    val emptySkyMask: BitSet,
    val emptyBlockMask: BitSet,
    val skyArrays: List<ByteArray>,
    val blockArrays: List<ByteArray>,
) {

    fun handoff(sections: Int, hasSkyLight: Boolean): PendingLightLayers {
        val pending = PendingLightLayers(sections)
        var index = 0

        for (i in 0..sections + 1) {
            if (skyMask[i]) {
                val array = skyArrays.getOrNull(index++) ?: throw IllegalStateException("Missing sky light array for section $i")
                check(array.size == ARRAY_SIZE) { "Sky light array has ${array.size} bytes, expected $ARRAY_SIZE" }
                if (hasSkyLight) pending.sky[i] = array.copyOf()
            } else if (emptySkyMask[i]) {
                if (hasSkyLight) pending.sky[i] = EMPTY_LAYER
            }
        }

        index = 0
        for (i in 0..sections + 1) {
            if (blockMask[i]) {
                val array = blockArrays.getOrNull(index++) ?: throw IllegalStateException("Missing block light array for section $i")
                check(array.size == ARRAY_SIZE) { "Block light array has ${array.size} bytes, expected $ARRAY_SIZE" }
                pending.block[i] = array.copyOf()
            } else if (emptyBlockMask[i]) {
                pending.block[i] = EMPTY_LAYER
            }
        }

        return pending
    }

    companion object {
        const val ARRAY_SIZE = 2048
        val EMPTY_LAYER = ByteArray(0)

        fun read(buffer: PlayInByteBuffer): LightData {
            val skyMask = buffer.readLightMask()
            val blockMask = buffer.readLightMask()
            val emptySkyMask = buffer.readLightMask()
            val emptyBlockMask = buffer.readLightMask()

            val skyArrays = buffer.readLightArrays()
            val blockArrays = buffer.readLightArrays()

            return LightData(skyMask, blockMask, emptySkyMask, emptyBlockMask, skyArrays, blockArrays)
        }

        private fun PlayInByteBuffer.readLightMask(): BitSet {
            val count = readVarInt()
            check(count >= 0) { "Negative light mask byte count: $count" }
            if (count > remaining) throw IllegalArgumentException("Light mask byte count $count above the bytes left $remaining")
            val bytes = ByteArray(count)
            readByteArray(bytes)
            return BitSet.valueOf(bytes)
        }

        private fun PlayInByteBuffer.readLightArrays(): List<ByteArray> {
            val count = readVarInt()
            check(count >= 0) { "Negative light array count: $count" }
            val arrays = ArrayList<ByteArray>(count)
            for (i in 0 until count) {
                val length = readVarInt()
                check(length >= 0) { "Negative light array length: $length" }
                if (length > ARRAY_SIZE) throw IllegalArgumentException("Light array length $length above $ARRAY_SIZE")
                arrays += readByteArray(length)
            }
            return arrays
        }
    }
}

/** Received layers waiting for the light engine; `EMPTY_LAYER` is a byte-less layer of value 0. */
class PendingLightLayers(sections: Int) {
    val sky = arrayOfNulls<ByteArray>(sections + 2)
    val block = arrayOfNulls<ByteArray>(sections + 2)
}
