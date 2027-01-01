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

import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import org.libreblock.client.DisconnectMessages
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.ClientNetwork
import org.libreblock.protocol.network.network.client.netty.exceptions.NetworkException
import org.libreblock.protocol.network.network.client.netty.exceptions.ciritical.CriticalNetworkException
import org.libreblock.protocol.network.network.client.netty.natives.NioNatives
import org.libreblock.protocol.network.network.client.netty.natives.TransportNatives
import org.libreblock.protocol.network.network.client.netty.packet.receiver.PacketReceiver
import org.libreblock.protocol.network.network.client.netty.packet.sender.PacketSender
import org.libreblock.protocol.network.network.client.netty.pipeline.ConfigurationHold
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
import org.libreblock.protocol.protocol.encryption.LoginKeyExchange
import org.libreblock.protocol.protocol.encryption.ProtocolCrypto
import org.libreblock.protocol.via.ViaEncoder
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import io.netty.bootstrap.Bootstrap
import io.netty.channel.*
import io.netty.handler.codec.EncoderException
import java.io.IOException
import java.util.concurrent.RejectedExecutionException
import javax.crypto.Cipher
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem


@ChannelHandler.Sharable
class NettyClient(
    override val connection: NetworkConnection,
    val session: Session,
) : SimpleChannelInboundHandler<Any>(), ClientNetwork {
    override val sender = PacketSender(this)
    override val receiver = PacketReceiver(this, session)
    override var compressionThreshold = 0
    override var encrypted: Boolean = false
        private set
    override var pendingLoginExchange: LoginKeyExchange? = null
    override var pendingCompression: Int? = null
    override var loginKeyReceived: Boolean = false
    override var loginKeySent: Boolean = false
    override var loginKeyPending: Boolean = false
    private var channel: Channel? = null

    /** The channel while it connects; [disconnect] closes it, so a connect it interrupts neither opens nor fails. */
    @Volatile
    private var connecting: Channel? = null

    @Volatile
    private var closing = false
    private var loop: EventLoop? = null
    private val writer = OrderedWriter()
    override var detached = false
        private set

    override fun connect() {
        val natives = if (connection.native) TransportNatives.get() else NioNatives
        val bootstrap = Bootstrap()
            .group(natives.pool)
            .channel(natives.channel)
            .option(ChannelOption.AUTO_CLOSE, false) // a failed write must not drop what is still unread
            .handler(NetworkPipeline(this))

        val address = connection.address
        val future = bootstrap.connect(address.hostname, address.port)
        connecting = future.channel()
        if (closing) future.channel().close()
        future.addListener {
            if (it.isSuccess || closing) return@addListener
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

    override fun applyInboundOptions(options: Byte) {
        val bits = options.toInt()
        if (bits and 0x01 != 0) {
            check(loginKeySent) { "Encryption requested while the key exchange was still running" }
            val exchange = pendingLoginExchange ?: throw IllegalStateException("Encryption requested without key exchange")
            val (serverToClient) = exchange.ivs()
            requireChannel().pipeline().addBefore(
                LengthDecoder.NAME,
                PacketDecryptor.NAME,
                PacketDecryptor(ProtocolCrypto.createStreamCipher(Cipher.DECRYPT_MODE, exchange.decryptKey(), serverToClient)),
            )
            encrypted = true
        }
        if (bits and 0x02 != 0) setupInflater((pendingCompression ?: 0).coerceAtLeast(0))
    }

    override fun applyOutboundOptions(options: Byte) {
        val bits = options.toInt()
        if (bits and 0x01 != 0) {
            check(loginKeySent) { "Encryption requested while the key exchange was still running" }
            val exchange = pendingLoginExchange ?: throw IllegalStateException("Encryption requested without key exchange")
            val (_, clientToServer) = exchange.ivs()
            requireChannel().pipeline().addBefore(
                LengthEncoder.NAME,
                PacketEncryptor.NAME,
                PacketEncryptor(ProtocolCrypto.createStreamCipher(Cipher.ENCRYPT_MODE, exchange.encryptKey(), clientToServer)),
            )
            pendingLoginExchange = null
        }
        if (bits and 0x02 != 0) {
            val threshold = (pendingCompression ?: 0).coerceAtLeast(0)
            compressionThreshold = threshold
            pendingCompression = threshold
            setupDeflater(threshold)
        }
    }

    override fun setupCompression(threshold: Int) {
        val channel = channel ?: return
        val pipeline = channel.pipeline()
        if (threshold < 0) {
            // disable
            pipeline[PacketDeflater.NAME]?.let { pipeline.remove(PacketDeflater.NAME) }
            pipeline[PacketInflater.NAME]?.let { pipeline.remove(PacketInflater.NAME) }
        } else {
            setupInflater(threshold)
            setupDeflater(threshold)
        }
        compressionThreshold = threshold
    }

    private fun setupInflater(threshold: Int) {
        val pipeline = requireChannel().pipeline()
        if (pipeline[PacketInflater.NAME] == null) {
            pipeline.addAfter(LengthDecoder.NAME, PacketInflater.NAME, PacketInflater(ProtocolDefinition.PACKET_MAX_SIZE))
        }
        compressionThreshold = threshold
    }

    private fun setupDeflater(threshold: Int) {
        val pipeline = requireChannel().pipeline()
        val deflater = pipeline[PacketDeflater.NAME]?.nullCast<PacketDeflater>()
        if (deflater == null) {
            pipeline.addAfter(LengthEncoder.NAME, PacketDeflater.NAME, PacketDeflater(threshold))
        } else {
            deflater.threshold = threshold
        }
    }

    override fun disconnect() {
        closing = true
        connecting?.close()
        channel?.close()
        encrypted = false
        channel = null
        compressionThreshold = 0
        pendingLoginExchange = null
        pendingCompression = null
        loginKeyPending = false
        connection.state = null
    }

    override fun detach() {
        detached = true
        channel?.close()
    }

    override fun handOff() {
        val channel = channel ?: return disconnect()
        catchAll { channel.config().isAutoRead = false }
        val loop = channel.eventLoop()
        if (loop.inEventLoop()) {
            // Replies other threads queued before the transfer still leave in this phase.
            writer.drain(channel)
            return disconnect()
        }
        // Behind the writes other threads queued, so those are still encoded in this phase; closed before the caller goes on.
        try {
            loop.submit(Runnable { disconnect() }).syncUninterruptibly()
        } catch (_: RejectedExecutionException) {
            disconnect()
        }
    }

    override fun forceSend(packet: C2SPacket) {
        val channel = getChannel() ?: return

        val profile = session.nullCast<PlaySession>()?.profiles?.other ?: OtherProfileManager.selected
        val reduced = profile.log.reducedProtocolLog
        packet.log(reduced)
        writer.write(channel, packet)
    }

    override val translation: UserConnection? get() = getChannel()?.pipeline()?.get(ViaEncoder::class.java)?.user

    override fun know(item: ViaItem) {
        writer.write(getChannel() ?: return, item)
    }


    override fun execute(task: () -> Unit) {
        val channel = getChannel() ?: return
        channel.eventLoop().execute {
            if (getChannel() !== channel) return@execute
            try {
                task()
            } catch (error: Throwable) {
                handleError(error)
            }
        }
    }

    override fun serial(task: () -> Unit) {
        val loop = loop
        if (loop == null || loop.inEventLoop()) return task()
        try {
            loop.execute(task)
        } catch (_: RejectedExecutionException) {
            task()
        }
    }

    override fun hold(limit: Long, capacity: Long, playLimit: Long, finish: () -> Unit): ConfigurationHold? {
        val channel = getChannel() ?: return null
        check(channel.eventLoop().inEventLoop()) { "Not on the receiving thread" }
        // a server without a configuration phase placed the player at the login already, and some drop it after 15 s of silence
        val placed = ViaTranslation.older(connection, ProtocolVersion.v1_20_2)
        return ConfigurationHold(this, channel, limit, capacity, if (placed) 0L else playLimit, finish)
    }

    override fun channelRead0(context: ChannelHandlerContext?, message: Any?) = Unit

    override fun channelReadComplete(context: ChannelHandlerContext) {
        if (loginKeyPending) {
            loginKeyPending = false
            loginKeySent = true
        }
        context.fireChannelReadComplete()
    }

    override fun channelActive(context: ChannelHandlerContext) {
        catchAll { context.channel().config().setOption(ChannelOption.TCP_NODELAY, true) }
        val channel = context.channel()
        if (closing) {
            channel.close()
            return
        }
        this.channel = channel
        this.loop = channel.eventLoop()
        connection.state = ProtocolStates.HANDSHAKE
        channel.config().isAutoRead = true
    }

    override fun channelInactive(context: ChannelHandlerContext) {
        Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "Session closed (${connection.address})" }
        if (detached) return
        if (!closing) connection.ended = true
        this.channel = null
        connection.state = null
    }

    /** A fatal error kind goes to the main loop and reading stops (spec other/gaps-9 statement 1.8.3); any other inbound error closes the connection (protocol/login-flow 11, protocol/packets-login-configuration and protocol/packets-play-clientbound: decode error); a non critical send failure is only logged. */
    override fun handleError(error: Throwable) {
        val cause = DisconnectMessages.unwrap(error, handle = false)
        if ((session as? PlaySession)?.closed != true && ClientCrashes.forward(cause)) {
            catchAll { channel?.config()?.isAutoRead = false }
            return
        }
        if (error is EncoderException && cause is NetworkException && cause !is CriticalNetworkException) {
            Log.log(LogMessageType.NETWORK_OUT, LogLevels.WARN) { cause }
            return
        }
        connection.failure = cause
        session.error = cause
        (session as? PlaySession)?.cancelTransfer()
        disconnect()
    }

    /** The server hung up: its last packets (the disconnect reason) may still be unread, so the read side ends the connection. */
    fun handleWriteError(channel: Channel, error: Throwable) {
        if (error is IOException && (closing || connection.ended || (channel.isOpen && channel.config().isAutoRead))) {
            Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Can not send: $error" }
            return
        }
        handleError(error)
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
