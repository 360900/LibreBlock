/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.c2s.common

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.types.CustomPayloadCodec
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ChannelC2SP(
    val channel: ResourceLocation,
    val data: ByteArray,
) : PlayC2SPacket {

    constructor(channel: ResourceLocation, buffer: OutByteBuffer) : this(channel, buffer.toArray())
    private constructor(payload: Pair<ResourceLocation, ByteArray>) : this(payload.first, payload.second)
    constructor(buffer: PlayInByteBuffer) : this(read(buffer))

    override fun write(buffer: PlayOutByteBuffer) {
        CustomPayloadCodec.validate(channel, data, serverbound = true)
        buffer.writeResourceLocation(channel)
        buffer.writeBareByteArray(data)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Channel (channel=$channel, data=${data.contentToString()})" }
    }

    companion object {
        private fun read(buffer: PlayInByteBuffer): Pair<ResourceLocation, ByteArray> {
            val channel = buffer.readResourceLocation()
            return channel to CustomPayloadCodec.read(buffer, channel, serverbound = true)
        }
    }
}
