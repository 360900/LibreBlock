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
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.NetworkAllocator
import org.libreblock.protocol.network.network.client.netty.exceptions.NetworkException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketDecodeException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketReadException
import org.libreblock.protocol.network.network.client.netty.exceptions.type.UnknownPacketIdException
import org.libreblock.protocol.network.network.client.netty.packet.receiver.QueuedS2CP
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.S2CPacket
import org.libreblock.protocol.protocol.DefaultPacketMapping
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.versions.Version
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
            NetworkAllocator.free(data.array)
            val error = UnknownPacketIdException(packetId, state, version)
            throw if (state == ProtocolStates.PLAY) PacketDecodeException.unknown(packetId, error) else error
        }

        val length = data.size - (buffer.offset - data.offset)
        try {
            return decode(type, state, ArbitraryByteArray(buffer.offset, length, data.array))
        } finally {
            NetworkAllocator.free(data.array)
        }
    }

    private fun decode(type: PacketType, state: ProtocolStates, buffer: ArbitraryByteArray): QueuedS2CP<S2CPacket>? {
        if (type.extra != null && type.extra.skip(client.session)) {
            return null
        }

        val packet = try {
            type.create(buffer, client.session).unsafeCast<S2CPacket>()
        } catch (error: Throwable) {
            if (!client.receiver.beforeReadFailure()) return null
            val real = (error as? InvocationTargetException)?.cause ?: error
            val failure = if (state == ProtocolStates.PLAY && !ClientCrashes.fatalKind(real)) PacketDecodeException.failed(type.name, real) else null
            type.extra?.onError(failure ?: real, client.session)
            throw failure ?: if (error is NetworkException) error else PacketReadException(real)
        }

        return QueuedS2CP(type, packet)
    }


    companion object {
        const val NAME = "packet_decoder"
    }
}
