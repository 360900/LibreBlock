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

package org.libreblock.protocol.network.network.client.netty.pipeline.encoding

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.NetworkAllocator
import org.libreblock.protocol.network.network.client.netty.exceptions.NetworkException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketReadException
import org.libreblock.protocol.network.network.client.netty.exceptions.type.PacketNotImplementedException
import org.libreblock.protocol.network.network.client.netty.exceptions.type.UnknownPacketIdException
import org.libreblock.protocol.network.network.client.netty.packet.receiver.QueuedS2CP
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.S2CPacket
import org.libreblock.protocol.protocol.DefaultPacketMapping
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.versions.Version
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import io.netty.channel.ChannelHandlerContext
import io.netty.handler.codec.MessageToMessageDecoder
import java.lang.reflect.InvocationTargetException

class PacketDecoder(
    private val client: NettyClient,
) : MessageToMessageDecoder<ArbitraryByteArray>() {
    private val version: Version? = client.session.version

    override fun decode(context: ChannelHandlerContext, array: ArbitraryByteArray, out: MutableList<Any>) {
        out += decode(array) ?: return
    }

    fun decode(data: ArbitraryByteArray): QueuedS2CP<S2CPacket>? {
        val buffer = InByteBuffer(data)
        val packetId = buffer.readVarInt()

        val state = client.connection.state ?: return null
        val type = version?.s2c?.get(state, packetId) ?: DefaultPacketMapping.S2C_PACKET_MAPPING[state, packetId]
        if (type == null) {
            if (state == org.libreblock.protocol.protocol.ProtocolStates.CONFIGURATION) {
                NetworkAllocator.free(data.array)
                throw UnknownPacketIdException(packetId, state, version)
            }
            if (state == org.libreblock.protocol.protocol.ProtocolStates.PLAY && UNKNOWN.add("$state:$packetId")) {
                Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Skipping unknown packet $packetId in $state" }
            }
            NetworkAllocator.free(data.array)
            return null
        }

        val length = data.size - (buffer.offset - data.offset)
        try {
            return decode(type, ArbitraryByteArray(buffer.offset, length, data.array))
        } finally {
            NetworkAllocator.free(data.array)
        }
    }

    private fun decode(type: PacketType, buffer: ArbitraryByteArray): QueuedS2CP<S2CPacket>? {
        if (type.extra != null && type.extra.skip(client.session)) {
            return null
        }

        val packet = try {
            type.create(buffer, client.session).unsafeCast<S2CPacket>()
        } catch (error: PacketNotImplementedException) {
            error.printStackTrace()
            return null
        } catch (exception: NetworkException) {
            type.extra?.onError(exception, client.session)
            throw exception
        } catch (error: Throwable) {
            var real = error
            if (error is InvocationTargetException) {
                error.cause?.let { real = it }
            }
            type.extra?.onError(real, client.session)
            throw PacketReadException(real)
        }

        return QueuedS2CP(type, packet)
    }


    companion object {
        const val NAME = "packet_decoder"
        private val UNKNOWN = java.util.Collections.synchronizedSet(HashSet<String>())
    }
}
