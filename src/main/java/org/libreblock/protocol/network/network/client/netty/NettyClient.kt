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

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.ClientNetwork
import org.libreblock.protocol.network.network.client.netty.exceptions.NetworkException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketReadException
import org.libreblock.protocol.network.network.client.netty.exceptions.ciritical.CriticalNetworkException
import org.libreblock.protocol.network.network.client.netty.natives.NioNatives
import org.libreblock.protocol.network.network.client.netty.natives.TransportNatives
import org.libreblock.protocol.network.network.client.netty.packet.receiver.PacketReceiver
import org.libreblock.protocol.network.network.client.netty.packet.sender.PacketSender
import org.libreblock.protocol.network.network.client.netty.pipeline.compression.PacketDeflater
import org.libreblock.protocol.network.network.client.netty.pipeline.compression.PacketInflater
import org.libreblock.protocol.network.network.client.netty.pipeline.encryption.PacketDecryptor
import org.libreblock.protocol.network.network.client.netty.pipeline.encryption.PacketEncryptor
import org.libreblock.protocol.network.network.client.netty.pipeline.length.LengthDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.length.LengthEncoder
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.encryption.CryptManager
import org.libreblock.protocol.protocol.encryption.LoginKeyExchange
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import io.netty.bootstrap.Bootstrap
import io.netty.channel.*
import io.netty.handler.codec.DecoderException
import io.netty.handler.codec.EncoderException
import javax.crypto.Cipher


@ChannelHandler.Sharable
class NettyClient(
    override val connection: NetworkConnection,
    val session: Session,
) : SimpleChannelInboundHandler<Any>(), ClientNetwork {
    override val sender = PacketSender(this)
    override val receiver = PacketReceiver(this, session)
    override var compressionThreshold = -1
    override var encrypted: Boolean = false
        private set
    override var pendingLoginExchange: LoginKeyExchange? = null
    override var pendingCompression: Int? = null
    private var channel: Channel? = null
    override var detached = false
        private set

    override fun connect() {
        val natives = if (connection.native) TransportNatives.get() else NioNatives
        val bootstrap = Bootstrap()
            .group(natives.pool)
            .channel(natives.channel)
            .handler(NetworkPipeline(this))

        val address = connection.address
        val future = bootstrap.connect(address.hostname, address.port)
        future.addListener {
            if (it.isSuccess) return@addListener
            handleError(it.cause())
        }
    }

    override fun setupEncryption(encrypt: Cipher, decrypt: Cipher) {
        if (encrypted) throw IllegalStateException("Already encrypted!")
        val pipeline = requireChannel().pipeline()
        pipeline.addBefore(LengthEncoder.NAME, PacketEncryptor.NAME, PacketEncryptor(encrypt))
        pipeline.addBefore(LengthDecoder.NAME, PacketDecryptor.NAME, PacketDecryptor(decrypt))
        encrypted = true
    }

    override fun applyLoginOptions(options: Byte) {
        if (options.toInt() and 0x01 != 0) {
            val exchange = pendingLoginExchange ?: throw IllegalStateException("Encryption requested without key exchange")
            val (serverToClient, clientToServer) = exchange.ivs()
            setupEncryption(
                CryptManager.createNetCipherInstance(Cipher.ENCRYPT_MODE, exchange.encryptKey(), clientToServer),
                CryptManager.createNetCipherInstance(Cipher.DECRYPT_MODE, exchange.decryptKey(), serverToClient),
            )
            pendingLoginExchange = null
        }
        if (options.toInt() and 0x02 != 0 || pendingCompression != null) {
            val threshold = pendingCompression ?: throw IllegalStateException("Compression requested without threshold")
            setupCompression(threshold)
            pendingCompression = null
        }
    }

    override fun setupCompression(threshold: Int) {
        val channel = channel ?: return
        val pipeline = channel.pipeline()
        if (threshold < 0) {
            // disable
            pipeline.remove(PacketDeflater.NAME)
            pipeline.remove(PacketInflater.NAME)
        } else {
            // enable or update
            val inflater = pipeline[PacketInflater.NAME]?.nullCast<PacketInflater>()
            if (inflater == null) {
                pipeline.addAfter(LengthDecoder.NAME, PacketInflater.NAME, PacketInflater(ProtocolDefinition.PACKET_MAX_SIZE))
            }
            val deflater = pipeline[PacketDeflater.NAME]?.nullCast<PacketDeflater>()
            if (deflater == null) {
                pipeline.addAfter(LengthEncoder.NAME, PacketDeflater.NAME, PacketDeflater(threshold))
            } else {
                deflater.threshold = threshold
            }
        }
    }

    override fun disconnect() {
        channel?.close()
        encrypted = false
        channel = null
        compressionThreshold = -1
        connection.state = null
    }

    override fun detach() {
        detached = true
        channel?.close()
    }

    override fun forceSend(packet: C2SPacket) {
        val channel = getChannel() ?: return

        val profile = session.nullCast<PlaySession>()?.profiles?.other ?: OtherProfileManager.selected
        val reduced = profile.log.reducedProtocolLog
        packet.log(reduced)
        channel.writeAndFlush(packet)
    }


    override fun channelRead0(context: ChannelHandlerContext?, message: Any?) = Unit

    override fun channelActive(context: ChannelHandlerContext) {
        catchAll { context.channel().config().setOption(ChannelOption.TCP_NODELAY, true) }
        val channel = context.channel()
        this.channel = channel
        connection.state = ProtocolStates.HANDSHAKE
        channel.config().isAutoRead = true
    }

    override fun channelInactive(context: ChannelHandlerContext) {
        Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "Session closed (${connection.address})" }
        if (detached) return
        this.channel = null
        connection.state = null
    }

    override fun handleError(error: Throwable) {
        var cause = error
        if (cause is DecoderException) {
            cause = error.cause ?: cause
        } else if (cause is EncoderException) {
            cause = error.cause ?: cause
        }
        var log = true
        if (cause !is NetworkException || cause is CriticalNetworkException || connection.state == ProtocolStates.LOGIN) {
            session.error = cause
            log = false
            disconnect()
        }
        if (log) {
            val message = if (cause is PacketHandleException || cause is PacketReadException) cause.cause else cause
            Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { message }
        }
    }

    private fun requireChannel(): Channel {
        return getChannel() ?: throw IllegalStateException("Not connected!")
    }

    private fun getChannel(): Channel? {
        val channel = this.channel
        if (channel == null || connection.state == null) {
            return null
        }
        return channel
    }
}
