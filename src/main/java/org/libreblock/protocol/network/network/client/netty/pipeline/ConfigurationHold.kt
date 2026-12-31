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

package org.libreblock.protocol.network.network.client.netty.pipeline

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.util.concurrent.ScheduledFuture
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.NetworkAllocator
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.length.LengthDecoder
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Holds the answer to the server's finished configuration back while the world renderer loads: the player is not in the world before it, so nothing kicks one who hangs in the air.
 *
 * What the server sends behind it belongs to the next protocol state, so it stays undecoded and in order until [finish] ran, which answers and switches the state. The socket is still read, so the end of the connection is noticed at once.
 * [finish] runs once: on [release], after [limit] milliseconds, with more than [capacity] bytes waiting, or when the connection ends, whose last packets (a kick) are then still read.
 * A world that takes longer than [limit] keeps the packets waiting for [playLimit] more milliseconds behind the answer: the server only counts the flying of a player that confirmed its position.
 *
 * Created on the event loop by the handler of the finished configuration; everything else runs there too.
 */
class ConfigurationHold(
    private val client: NettyClient,
    channel: Channel,
    limit: Long,
    private val capacity: Long,
    private val playLimit: Long = 0L,
    finish: () -> Unit,
) {
    private var finish: (() -> Unit)? = finish
    private var bytes = 0L
    private var opened = false
    private var dropped = false

    /** Decrypted frames, before decompression and the translation for older servers. */
    private val received = Received()

    /** What the translation hands on by itself, above all the packets it kept until the answer passes it: that happens before the state is switched. */
    private val translated = Frames()
    private var timer: ScheduledFuture<*>

    init {
        channel.pipeline().addAfter(LengthDecoder.NAME, RECEIVED, received).addBefore(PacketDecoder.NAME, TRANSLATED, translated)
        timer = channel.eventLoop().schedule({ if (answer()) timer = channel.eventLoop().schedule(::open, playLimit, TimeUnit.MILLISECONDS) }, limit, TimeUnit.MILLISECONDS)
    }

    /** Answers and reads on. */
    fun release() = client.serial(::open)

    /** The session was given up: nothing is answered or read anymore. */
    fun drop() = client.serial(::discard)

    private fun open() {
        if (opened || dropped) return
        opened = true
        if (!answer()) return
        translated.flush()
        received.flush()
    }

    /** Whether the packets can still be read. */
    private fun answer(): Boolean {
        if (dropped) return false
        timer.cancel(false)
        val finish = this.finish ?: return true
        if (!client.connection.active) {
            discard()
            return false
        }
        this.finish = null
        try {
            finish()
        } catch (error: Throwable) {
            discard()
            client.handleError(error)
            return false
        }
        return !dropped
    }

    private fun discard() {
        dropped = true
        finish = null
        timer.cancel(false)
        translated.clear()
        received.clear()
    }

    private open inner class Frames : ChannelInboundHandlerAdapter() {
        private val frames = ArrayDeque<Any>()
        private var context: ChannelHandlerContext? = null

        override fun handlerAdded(context: ChannelHandlerContext) {
            this.context = context
        }

        override fun handlerRemoved(context: ChannelHandlerContext) {
            this.context = null
        }

        override fun channelRead(context: ChannelHandlerContext, message: Any) {
            if (dropped) return free(message)
            frames += message
            bytes += ((message as? ArbitraryByteArray)?.array?.size ?: 0) + OVERHEAD
            if (bytes > capacity) open()
        }

        /** Hands on everything in order, also what is added meanwhile, then leaves the pipeline. */
        fun flush() {
            val context = this.context ?: return
            while (true) context.fireChannelRead(frames.removeFirstOrNull() ?: break)
            if (!dropped && !context.isRemoved) context.pipeline().remove(this)
        }

        fun clear() {
            while (true) free(frames.removeFirstOrNull() ?: break)
        }

        /** The translation also hands on packets that are decoded already. */
        private fun free(message: Any) {
            if (message is ArbitraryByteArray) NetworkAllocator.free(message.array)
        }
    }

    private inner class Received : Frames() {

        override fun channelInactive(context: ChannelHandlerContext) {
            end()
            context.fireChannelInactive()
        }

        /** What came before the error is read before it; one that ended the connection (a kick by a server that then resets it) is what ended it. */
        override fun exceptionCaught(context: ChannelHandlerContext, cause: Throwable) {
            val active = client.connection.active
            if (cause is IOException) end() else open()
            if (!active || client.connection.active) context.fireExceptionCaught(cause)
        }

        private fun end() {
            if (client.connection.active) client.connection.ended = true
            open()
        }
    }

    companion object {
        const val RECEIVED = "configuration_hold"
        const val TRANSLATED = "configuration_hold_translated"

        /** Milliseconds. A server drops a client that leaves the finished configuration unanswered for 15 s. */
        const val LIMIT = 12_000L

        /** Milliseconds. A server drops a client that leaves its first keep alive in the world unanswered 30 s after the login. */
        const val PLAY_LIMIT = 24_000L

        /** Bytes, about what a frame takes besides its data. */
        private const val OVERHEAD = 64

        /** Bytes. */
        const val CAPACITY = 16L * 1024 * 1024
    }
}
