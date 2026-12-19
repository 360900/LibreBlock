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

package org.libreblock.protocol.network.network.client.netty

import org.libreblock.protocol.network.network.client.netty.pipeline.ClientPacketHandler
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.network.network.client.netty.pipeline.exception.InExceptionHandler
import org.libreblock.protocol.network.network.client.netty.pipeline.exception.OutExceptionHandler
import org.libreblock.protocol.network.network.client.netty.pipeline.length.LengthDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.length.LengthEncoder
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.via.ViaTranslation
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInitializer
import io.netty.channel.socket.SocketChannel
import io.netty.handler.timeout.ReadTimeoutHandler

class NetworkPipeline(private val client: NettyClient) : ChannelInitializer<SocketChannel>() {
    private val maxLength = if (client.session.version == null) ProtocolDefinition.STATUS_PROTOCOL_PACKET_MAX_SIZE else ProtocolDefinition.FRAME_MAX_SIZE

    override fun initChannel(channel: SocketChannel) {
        val pipeline = channel.pipeline()

        if (!client.connection.local) pipeline.addLast("timeout", ReadTimeoutHandler(ProtocolDefinition.SOCKET_TIMEOUT.inWholeSeconds.toInt()))


        pipeline.addLast(LengthDecoder.NAME, LengthDecoder(maxLength) { (client.session as? PlaySession)?.debugSamples?.received?.addAndGet(it.toLong()) })
        pipeline.addLast(PacketDecoder.NAME, PacketDecoder(client))
        pipeline.addLast(ClientPacketHandler.NAME, ClientPacketHandler(client.receiver))

        pipeline.addLast(LengthEncoder.NAME, LengthEncoder(maxLength))
        pipeline.addLast(PacketEncoder.NAME, PacketEncoder(client))

        pipeline.addLast(InExceptionHandler.NAME, InExceptionHandler(client))
        pipeline.addLast(OutExceptionHandler.NAME, OutExceptionHandler(client))


        pipeline.addLast("client", client)

        val protocol = client.connection.serverProtocol
        if (client.session is PlaySession && ViaTranslation.supports(protocol)) ViaTranslation.inject(channel, protocol, client)
    }

    override fun exceptionCaught(channel: ChannelHandlerContext, cause: Throwable) {
        cause.printStackTrace()

        channel.close()
    }
}
