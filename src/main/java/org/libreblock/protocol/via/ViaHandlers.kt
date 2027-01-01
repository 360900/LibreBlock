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

package org.libreblock.protocol.via

import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.protocol.packet.State
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.type.Types
import com.viaversion.viaversion.connection.UserConnectionImpl
import com.viaversion.viaversion.exception.CancelCodecException
import com.viaversion.viaversion.exception.CancelDecoderException
import com.viaversion.viaversion.exception.CancelEncoderException
import com.viaversion.viaversion.libs.gson.JsonObject
import com.viaversion.viaversion.libs.gson.JsonPrimitive
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufAllocator
import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.ChannelPromise
import io.netty.handler.codec.MessageToMessageDecoder
import io.netty.handler.codec.MessageToMessageEncoder
import org.libreblock.protocol.network.network.client.netty.NetworkAllocator

private fun ByteBufAllocator.copy(data: ArbitraryByteArray): ByteBuf {
    val buffer = buffer(data.size).writeBytes(data.array, data.offset, data.size)
    NetworkAllocator.free(data.array)
    return buffer
}

private fun ByteBuf.toArray(): ArbitraryByteArray {
    try {
        val size = readableBytes()
        val array = NetworkAllocator.allocate(size)
        readBytes(array, 0, size)
        return ArbitraryByteArray(0, size, array)
    } finally {
        release()
    }
}

/**
 * ViaVersion forgets a connection as soon as its channel closed, before the pipeline hears of it. Packets that waited until then (a kick while the world is prepared) are still translated here:
 * the connection is forgotten once the pipeline is gone.
 */
class TranslatedConnection(channel: Channel) : UserConnectionImpl(channel, true) {

    override fun setActive(active: Boolean) {
        if (active || channel?.isOpen != false) super.setActive(active)
    }

    override fun clearStoredObjects() {
        if (channel?.isOpen != false) super.clearStoredObjects()
    }

    fun forget() {
        super.setActive(false)
        super.clearStoredObjects()
    }
}

/** Translates the server's packets (after length framing and decompression) into this client's protocol. */
class ViaDecoder(private val user: TranslatedConnection) : MessageToMessageDecoder<ArbitraryByteArray>() {

    override fun decode(context: ChannelHandlerContext, data: ArbitraryByteArray, out: MutableList<Any>) {
        if (!user.checkIncomingPacket(data.size)) throw CancelDecoderException.generate(null)
        val buffer = context.alloc().copy(data)
        try {
            if (user.shouldTransformPacket()) {
                if (user.protocolInfo.serverState == State.PLAY && user.protocolInfo.serverProtocolVersion() == ProtocolVersion.v1_8) keepRuleConfirmation(buffer)
                user.transformIncoming(buffer, CancelDecoderException::generate)
            }
            out += buffer.retain()
        } finally {
            buffer.release()
        }
    }

    override fun handlerRemoved(context: ChannelHandlerContext) = user.forget()

    override fun exceptionCaught(context: ChannelHandlerContext, cause: Throwable) {
        if (cause !is CancelCodecException) super.exceptionCaught(context, cause)
    }

    /** 1.8 sends this key without arguments. Keep it translatable before Via rewrites it to a template that takes two. */
    private fun keepRuleConfirmation(buffer: ByteBuf) {
        val packet = buffer.duplicate()
        if (Types.VAR_INT.readPrimitive(packet) != CHAT_1_8) return
        val text = Types.COMPONENT.read(packet) as? JsonObject ?: return
        if (text.get("translate") != JsonPrimitive("commands.gamerule.success") || packet.readableBytes() != 1) return
        val position = packet.readByte()
        text.addProperty("translate", "commands.gamerule.legacy.success")
        buffer.clear()
        Types.VAR_INT.writePrimitive(buffer, CHAT_1_8)
        Types.COMPONENT.write(buffer, text)
        buffer.writeByte(position.toInt())
    }

    companion object {
        const val NAME = "via_decoder"
        private const val CHAT_1_8 = 0x02
    }
}

/** Translates this client's packets into the server's protocol; a packet the server has no equivalent for is dropped. */
class ViaEncoder(private val user: UserConnection) : MessageToMessageEncoder<ArbitraryByteArray>() {

    override fun encode(context: ChannelHandlerContext, data: ArbitraryByteArray, out: MutableList<Any>) {
        if (!user.checkOutgoingPacket()) throw CancelEncoderException.generate(null)
        val buffer = context.alloc().copy(data)
        try {
            if (user.shouldTransformPacket()) user.transformOutgoing(buffer, CancelEncoderException::generate)
            out += buffer.retain()
        } finally {
            buffer.release()
        }
    }

    override fun write(context: ChannelHandlerContext, message: Any, promise: ChannelPromise) {
        try {
            super.write(context, message, promise)
        } catch (error: CancelEncoderException) {
            promise.trySuccess()
        }
    }

    companion object {
        const val NAME = "via_encoder"
    }
}

/**
 * Turns the byte buffers the translation hands to the packet decoder, including packets it makes up itself, back into the arrays the pipeline reads.
 * The translation can release packets while the client writes one, for example the queued play packets of a server without a configuration phase while the client acknowledges its end.
 * When that write comes from the handler of a packet that is still being read, the released packets wait until that handler is done, so they are read in order after it.
 */
class ViaInboundArrays : ChannelInboundHandlerAdapter() {
    private val pending = ArrayDeque<Any>()
    private var reading = false

    override fun channelRead(context: ChannelHandlerContext, message: Any) {
        val data = if (message is ByteBuf) message.toArray() else message
        if (reading) {
            pending += data
            return
        }
        reading = true
        try {
            context.fireChannelRead(data)
            while (pending.isNotEmpty()) context.fireChannelRead(pending.removeFirst())
        } finally {
            reading = false
        }
    }

    companion object {
        const val NAME = "via_inbound"
    }
}

/** Turns the byte buffers the translation sends towards the server, including packets it makes up itself, back into the arrays compression and framing read. */
class ViaOutboundArrays : ChannelOutboundHandlerAdapter() {

    override fun write(context: ChannelHandlerContext, message: Any, promise: ChannelPromise) {
        context.write(if (message is ByteBuf) message.toArray() else message, promise)
    }

    companion object {
        const val NAME = "via_outbound"
    }
}
