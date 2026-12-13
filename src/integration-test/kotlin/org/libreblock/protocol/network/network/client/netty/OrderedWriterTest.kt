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

package org.libreblock.protocol.network.network.client.netty

import io.netty.bootstrap.Bootstrap
import io.netty.bootstrap.ServerBootstrap
import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelInitializer
import io.netty.channel.MultiThreadIoEventLoopGroup
import io.netty.channel.local.LocalAddress
import io.netty.channel.local.LocalChannel
import io.netty.channel.local.LocalIoHandler
import io.netty.channel.local.LocalServerChannel
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@Test(groups = ["network"])
class OrderedWriterTest {

    /** A message sent from another thread while the event loop is busy, then a reply written inside the event loop: the server must see them in send order (physics/movement 138 and 141). */
    private fun order(send: (Channel, Any) -> Unit): List<Any> {
        val group = MultiThreadIoEventLoopGroup(2, LocalIoHandler.newFactory())
        val received = Collections.synchronizedList(ArrayList<Any>())
        val done = CountDownLatch(2)
        try {
            val address = LocalAddress("ordered-writer-" + System.nanoTime())
            ServerBootstrap().group(group).channel(LocalServerChannel::class.java).childHandler(object : ChannelInitializer<LocalChannel>() {
                override fun initChannel(channel: LocalChannel) {
                    channel.pipeline().addLast(object : ChannelInboundHandlerAdapter() {
                        override fun channelRead(context: ChannelHandlerContext, message: Any) {
                            received += message
                            done.countDown()
                        }
                    })
                }
            }).bind(address).sync()
            val channel = Bootstrap().group(group).channel(LocalChannel::class.java).handler(ChannelInboundHandlerAdapter()).connect(address).sync().channel()

            val queued = CountDownLatch(1)
            channel.eventLoop().submit {
                val tick = Thread { send(channel, "position"); queued.countDown() }
                tick.start()
                queued.await(5, TimeUnit.SECONDS)
                send(channel, "confirm")
            }.sync()
            done.await(5, TimeUnit.SECONDS)
            channel.close().sync()
        } finally {
            group.shutdownGracefully(0, 1, TimeUnit.SECONDS).sync()
        }
        return received.toList()
    }

    fun `writes from the tick thread stay ahead of later writes in the event loop`() {
        val writer = OrderedWriter()
        assertEquals(order { channel, message -> writer.write(channel, message) }, listOf("position", "confirm"))
    }

    fun `plain netty writes reorder them`() {
        assertEquals(order { channel, message -> channel.writeAndFlush(message) }, listOf("confirm", "position"))
    }
}
