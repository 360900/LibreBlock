/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.network.client.netty.packet.receiver

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolStates
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import java.util.Collections
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.testng.annotations.Test

/** Chunk packets are applied in packet order behind the batch packets, which are handled on arrival; other ordered packets wait for earlier chunks. */
@Test(groups = ["network"])
class PacketReceiverOrderTest {
    private val events: MutableList<String> = Collections.synchronizedList(ArrayList())

    private lateinit var session: PlaySession

    private fun receiver(): PacketReceiver {
        events.clear()
        session = createSession(version = "1.20.4")
        val connection = NetworkConnection(ServerAddress("test"), false)
        session::connection.forceSet(connection)
        val client = NettyClient(connection, session)
        connection.state = ProtocolStates.PLAY
        return client.receiver
    }

    private fun PacketReceiver.receive(name: String, handle: (PlaySession) -> Unit = { events += name }) {
        onReceive(DefaultPackets.S2C[ProtocolStates.PLAY]!![name]!!, object : PlayS2CPacket {
            override fun handle(session: PlaySession) = handle(session)
            override fun log(reducedLog: Boolean) = Unit
        })
    }

    fun `chunk batch packets are handled on arrival before earlier chunks are applied`() {
        val receiver = receiver()
        receiver.receive("chunk_batch_start")
        receiver.receive("forget_level_chunk")
        repeat(3) { index -> receiver.receive("level_chunk_with_light") { Thread.sleep(10); events += "chunk $index" } }
        receiver.receive("light_update")
        receiver.receive("chunk_batch_finished")
        assertTrue("chunk 2" !in events, events.toString())
        receiver.receive("set_time")
        assertEquals(events.filter { it != "chunk_batch_finished" }, listOf("chunk_batch_start", "forget_level_chunk", "chunk 0", "chunk 1", "chunk 2", "light_update", "set_time"))
        assertTrue(events.indexOf("chunk_batch_finished") < events.indexOf("chunk 2"), events.toString())
    }

    fun `world changing packets run on the receiving thread after earlier chunks`() {
        val receiving = Thread.currentThread()
        for (name in listOf("login", "respawn", "start_configuration")) {
            val receiver = receiver()
            receiver.receive("level_chunk_with_light") { Thread.sleep(20); events += "chunk" }
            receiver.receive(name) { events += if (Thread.currentThread() === receiving) name else "$name off thread" }
            assertEquals(events, listOf("chunk", name))
        }
    }

    fun `entity data and attributes wait for the ticks of a running frame`() {
        val receiver = receiver()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val frame = thread { session.ticker.exclusive { started.countDown(); release.await(); events += "ticks" } }
        started.await()
        val network = thread { receiver.receive("set_entity_data"); receiver.receive("update_attributes") }
        network.join(100)
        assertEquals(events, emptyList<String>())
        release.countDown()
        frame.join(); network.join()
        assertEquals(events, listOf("ticks", "set_entity_data", "update_attributes"))
    }
}
