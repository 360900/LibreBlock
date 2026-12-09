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

package org.libreblock.protocol.network.network.client.netty.pipeline.compression

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import org.libreblock.protocol.network.network.client.netty.NetworkAllocator
import org.libreblock.protocol.network.network.client.netty.pipeline.compression.exception.SizeMismatchInflaterException
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import io.netty.channel.ChannelHandlerContext
import io.netty.handler.codec.MessageToMessageDecoder
import java.util.zip.DataFormatException
import java.util.zip.Inflater


class PacketInflater(
    @Suppress("UNUSED_PARAMETER") maxPacketSize: Int,
) : MessageToMessageDecoder<ArbitraryByteArray>() {

    fun decode(data: ArbitraryByteArray): ArbitraryByteArray {
        val buffer = InByteBuffer(data.array).apply { offset = data.offset }

        val length = buffer.readVarInt() // uncompressed
        val offset = buffer.offset
        val left = data.size - (offset - data.offset)

        if (length == 0) {
            // uncompressed
            return ArbitraryByteArray(offset, left, data.array)
        }
        if (length < 0) throw SizeMismatchInflaterException()

        val decompressed = NetworkAllocator.allocate(length)
        val decompressedLength = data.array.decompress(decompressed, offset, left, length)
        NetworkAllocator.free(data.array)


        if (length != decompressedLength) {
            NetworkAllocator.free(decompressed)
            throw SizeMismatchInflaterException()
        }

        return ArbitraryByteArray(0, length, decompressed)
    }

    private fun ByteArray.decompress(output: ByteArray, offset: Int, size: Int, length: Int): Int {
        val inflater = Inflater()
        try {
            inflater.setInput(this, offset, size)
            var pointer = 0

            while (pointer < length) {
                val read = inflater.inflate(output, pointer, length - pointer)
                if (read == 0) break
                pointer += read
            }
            return pointer
        } catch (error: DataFormatException) {
            throw SizeMismatchInflaterException()
        } finally {
            inflater.end()
        }
    }

    override fun decode(context: ChannelHandlerContext?, data: ArbitraryByteArray, out: MutableList<Any>) {
        out += decode(data)
    }

    companion object {
        const val NAME = "packet_inflater"
    }
}
