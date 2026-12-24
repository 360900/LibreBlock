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
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.SessionTestUtil.setDeferred
import org.libreblock.protocol.network.session.play.tick.DeferredPackets
import org.libreblock.protocol.network.session.play.util.ChunkReceiver
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkS2CP
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.common.HeartbeatC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.common.HeartbeatS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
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

    private fun PacketReceiver.receive(name: String, state: ProtocolStates = ProtocolStates.PLAY, handle: (PlaySession) -> Unit = { events += name }) {
        onReceive(DefaultPackets.S2C[state]!![name]!!, object : PlayS2CPacket {
            override fun handle(session: PlaySession) = handle(session)
            override fun log(reducedLog: Boolean) = Unit
        })
    }

    private fun PacketReceiver.delimiter() = receive(PlayPacketBundles.DELIMITER)

    /** Waits until the ordered packets ran; they are applied off the receiving thread. */
    private fun awaitEvents(count: Int) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (events.size < count && System.nanoTime() < end) Thread.sleep(1)
    }

    /** Receives [names] in order on one network thread while the frame holds the ticks; returns the events seen before the frame ends. */
    private fun duringFrame(receiver: PacketReceiver, before: () -> Unit = {}, vararg names: String): List<String> {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val frame = thread { session.ticker.exclusive { started.countDown(); release.await(10, TimeUnit.SECONDS); events += "ticks" } }
        var network: Thread? = null
        try {
            assertTrue(started.await(10, TimeUnit.SECONDS))
            before()
            network = thread { for (name in names) receiver.receive(name) }
            network.join(2_000)
            assertFalse(network.isAlive, "the network thread waited for the frame")
            return events.toList()
        } finally {
            release.countDown()
            frame.join(10_000)
            network?.join(10_000)
        }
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
        awaitEvents(8)
        assertEquals(events.filter { it != "chunk_batch_finished" }, listOf("chunk_batch_start", "forget_level_chunk", "chunk 0", "chunk 1", "chunk 2", "light_update", "set_time"))
        assertTrue(events.indexOf("chunk_batch_finished") < events.indexOf("chunk 2"), events.toString())
    }

    fun `world changing packets run on the receiving thread after earlier chunks`() {
        val receiving = Thread.currentThread()
        for (name in listOf("login", "respawn", "start_configuration", "update_tags")) {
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
        awaitEvents(3)
        assertEquals(events, listOf("ticks", "set_entity_data", "update_attributes"))
    }

    fun `merchant offers wait for the screen they belong to`() {
        val receiver = receiver()
        assertEquals(duringFrame(receiver, names = arrayOf("open_screen", "merchant_offers")), emptyList<String>())
        awaitEvents(3)
        assertEquals(events.toList(), listOf("ticks", "open_screen", "merchant_offers"))
    }

    fun `entity events wait for the entity they belong to`() {
        val receiver = receiver()
        assertEquals(duringFrame(receiver, names = arrayOf("add_entity", "damage_event", "sound_entity")), emptyList<String>())
        awaitEvents(4)
        assertEquals(events.toList(), listOf("ticks", "add_entity", "damage_event", "sound_entity"))
    }

    fun `entity, sound, animation and particle packets keep their order`() {
        val receiver = receiver()
        val names = arrayOf("sound_entity", "swing_animation", "add_entity", "hurt_animation", "animate", "damage_event", "sound_entity", "projectile_power", "set_entity_data", "level_particles", "sound", "explode", "level_event", "block_destruction", "remove_entities")
        receiver.receive("level_chunk_with_light") { Thread.sleep(20); events += "chunk" }
        for (name in names) receiver.receive(name)
        awaitEvents(names.size + 1)
        assertEquals(events, listOf("chunk", *names))
    }

    fun `a bundle is applied between the ticks of two frames`() {
        val receiver = receiver()
        val entered = CountDownLatch(1)
        val waiting = CountDownLatch(1)
        receiver.delimiter()
        receiver.receive("add_entity") { events += "add_entity"; entered.countDown(); waiting.await(10, TimeUnit.SECONDS) }
        receiver.receive("set_entity_data")
        assertEquals(events, emptyList<String>())
        receiver.delimiter()
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        val frame = thread { session.ticker.exclusive { events += "ticks" } }
        frame.join(50)
        waiting.countDown()
        frame.join(10_000)
        assertEquals(events, listOf("add_entity", "set_entity_data", "ticks"))
    }

    fun `an error in a bundle skips the rest of it and disconnects`() {
        val receiver = receiver()
        receiver.delimiter()
        receiver.receive("add_entity")
        receiver.receive("update_attributes") { events += "update_attributes"; error("not living") }
        receiver.receive("set_entity_data")
        receiver.delimiter()
        awaitEvents(2)
        Thread.sleep(50)
        assertEquals(events, listOf("add_entity", "update_attributes"))
        assertNotNull(session.error)
    }

    fun `a bundle held back while paused is applied as a whole`() {
        val receiver = receiver()
        receiver.paused = true
        receiver.receive("set_time")
        receiver.delimiter()
        receiver.receive("add_entity")
        receiver.receive("set_entity_data")
        receiver.delimiter()
        assertEquals(events, emptyList<String>())
        receiver.paused = false
        awaitEvents(3)
        assertEquals(events, listOf("set_time", "add_entity", "set_entity_data"))
    }

    fun `chunk batch packets do not wait for the ticks of a running frame`() {
        val receiver = receiver()
        assertEquals(duringFrame(receiver, names = arrayOf("chunk_batch_start", "chunk_batch_finished")), listOf("chunk_batch_start", "chunk_batch_finished"))
    }

    fun `chunk batch packets behind a packet waiting for the frame still run before the frame ends`() {
        val receiver = receiver()
        assertEquals(duringFrame(receiver, names = arrayOf("set_time", "chunk_batch_start", "set_entity_data", "chunk_batch_finished")), listOf("chunk_batch_start", "chunk_batch_finished"))
        awaitEvents(5)
        assertEquals(events, listOf("chunk_batch_start", "chunk_batch_finished", "ticks", "set_time", "set_entity_data"))
    }

    fun `chunk batch packets behind a bundled packet waiting for the frame still run before the frame ends`() {
        val receiver = receiver()
        val seen = duringFrame(receiver, before = { receiver.delimiter(); receiver.receive("set_time"); receiver.delimiter() }, names = arrayOf("chunk_batch_start", "chunk_batch_finished"))
        assertEquals(seen, listOf("chunk_batch_start", "chunk_batch_finished"))
        awaitEvents(4)
        assertEquals(events, listOf("chunk_batch_start", "chunk_batch_finished", "ticks", "set_time"))
    }

    fun `a bundled batch start is timed when its turn in the bundle comes`() {
        val receiver = receiver()
        val clock = longArrayOf(0L)
        val chunks = ChunkReceiver(session) { clock[0] }
        receiver.delimiter()
        receiver.receive("set_time") { clock[0] = 5_000_000L; events += "set_time" }
        receiver.receive("chunk_batch_start") { chunks.onBatchStart(); events += "chunk_batch_start" }
        receiver.delimiter()
        awaitEvents(2)
        clock[0] = 25_000_000L
        receiver.receive("chunk_batch_finished") { events += "chunk_batch_finished"; chunks.onBatchDone(10) }
        // Measured from its turn: 20 ms for 10 chunks, so 2 ms per chunk and the first estimate is kept.
        assertEquals(chunks.averageNanosPerChunk, 2_000_000.0)
        assertEquals(chunks.weight, 2)
        assertEquals(events.toList(), listOf("set_time", "chunk_batch_start", "chunk_batch_finished"))
    }

    fun `keep alive and chunk batch packets in a bundle keep its order`() {
        val receiver = receiver()
        val names = arrayOf("set_time", "keep_alive", "chunk_batch_start", "set_entity_data", "chunk_batch_finished")
        val seen = duringFrame(receiver, before = { receiver.delimiter(); names.forEach { receiver.receive(it) }; receiver.delimiter() })
        assertEquals(seen, emptyList<String>())
        awaitEvents(names.size + 1)
        assertEquals(events.toList(), listOf("ticks", *names))
    }

    fun `a keep alive alone in a bundle waits for its turn`() {
        val receiver = receiver()
        val seen = duringFrame(receiver, before = { receiver.receive("set_time"); receiver.delimiter(); receiver.receive("keep_alive"); receiver.delimiter() })
        assertEquals(seen, emptyList<String>())
        awaitEvents(3)
        assertEquals(events.toList(), listOf("ticks", "set_time", "keep_alive"))
    }

    fun `a keep alive passes 500 waiting packets, a ping does not`() {
        val receiver = receiver()
        val waiting = Array(500) { "set_time" }
        assertEquals(duringFrame(receiver, names = arrayOf(*waiting, "ping", "keep_alive")), listOf("keep_alive"))
        awaitEvents(503)
        assertEquals(events.toList(), listOf("keep_alive", "ticks", *waiting, "ping"))
    }

    fun `packets behind the end of the configuration wait until it was processed`() {
        for ((state, name) in listOf(ProtocolStates.PLAY to "start_configuration", ProtocolStates.CONFIGURATION to "finish_configuration")) {
            val receiver = receiver()
            (session.connection as NetworkConnection).state = state
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            val network = thread {
                receiver.receive(name, state) { entered.countDown(); release.await(10, TimeUnit.SECONDS); events += name }
                receiver.receive("keep_alive", state)
            }
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS))
                network.join(50)
                assertEquals(events.toList(), emptyList<String>())
            } finally {
                release.countDown()
                network.join(10_000)
            }
            assertEquals(events.toList(), listOf(name, "keep_alive"))
        }
    }

    fun `chunk batch packets behind stalled chunk work still run before it ends`() {
        val receiver = receiver()
        val release = CountDownLatch(1)
        receiver.receive("level_chunk_with_light") { release.await(10, TimeUnit.SECONDS); events += "chunk" }
        try {
            val network = thread { for (name in listOf("set_time", "chunk_batch_start", "chunk_batch_finished")) receiver.receive(name) }
            network.join(2_000)
            assertFalse(network.isAlive, "the network thread waited for the chunk")
            assertEquals(events, listOf("chunk_batch_start", "chunk_batch_finished"))
        } finally {
            release.countDown()
        }
        awaitEvents(4)
        assertEquals(events, listOf("chunk_batch_start", "chunk_batch_finished", "chunk", "set_time"))
    }

    fun `a respawn behind stalled chunk work is applied before the next chunk decodes`() {
        val receiver = receiver()
        val old = session.world.dimension
        val next = DimensionProperties(minY = 0, height = 16)
        val release = CountDownLatch(1)
        receiver.receive("chunk_batch_start")
        receiver.receive("level_chunk_with_light") { release.await(10, TimeUnit.SECONDS); events += "old chunk ${it.world.dimension === old}" }
        var decoded: Any? = null
        val network = thread {
            receiver.receive("respawn") { it.world.dimension = next; events += "respawn" }
            // The receiving thread decodes the next chunk only once the respawn ran.
            val body = ChunkFormatTestUtil.concat(ChunkFormatTestUtil.int(0), ChunkFormatTestUtil.int(0), byteArrayOf(0), byteArrayOf(0), byteArrayOf(0), ByteArray(6))
            decoded = ChunkS2CP::class.java.getDeclaredField("dimension").apply { isAccessible = true }.get(ChunkS2CP(ChunkFormatTestUtil.buffer(session, body)))
            receiver.receive("level_chunk_with_light") { events += "new chunk ${it.world.dimension === next}" }
            receiver.receive("chunk_batch_finished")
        }
        try {
            network.join(200)
            assertEquals(events, listOf("chunk_batch_start"))
        } finally {
            release.countDown()
            network.join(10_000)
        }
        awaitEvents(5)
        assertTrue(decoded === next, "the chunk decoded in the old dimension")
        assertEquals(events.filter { it != "chunk_batch_finished" }, listOf("chunk_batch_start", "old chunk true", "respawn", "new chunk true"))
        assertTrue(events.indexOf("chunk_batch_finished") > events.indexOf("respawn"), events.toString())
    }

    fun `keep alive replies at once while a world packet is queued and the ticks hold their lock`() {
        val receiver = receiver()
        val sent = LinkedBlockingQueue<C2SPacket>()
        setDeferred(session, DeferredPackets({ false }) { sent += it })
        val frameStarted = CountDownLatch(1)
        val frameRelease = CountDownLatch(1)
        val frame = thread { session.ticker.exclusive { frameStarted.countDown(); frameRelease.await(10, TimeUnit.SECONDS) } }
        val worldStarted = CountDownLatch(1)
        val worldRelease = CountDownLatch(1)
        val worldDone = CountDownLatch(1)
        val worldType = PacketType("test_world", extra = null, factory = null, world = true)
        var keepAlive: Thread? = null
        try {
            assertTrue(frameStarted.await(10, TimeUnit.SECONDS))
            receiver.onReceive(worldType, object : PlayS2CPacket {
                override fun handle(session: PlaySession) {
                    worldStarted.countDown()
                    try {
                        worldRelease.await(10, TimeUnit.SECONDS)
                    } finally {
                        worldDone.countDown()
                    }
                }

                override fun log(reducedLog: Boolean) = Unit
            })
            assertTrue(worldStarted.await(10, TimeUnit.SECONDS))
            val packet = HeartbeatS2CP(PlayInByteBuffer(PlayOutByteBuffer(session).apply { writeLong(42L) }.toArray(), session))
            val type = DefaultPackets.S2C[ProtocolStates.PLAY]!!["keep_alive"]!!
            keepAlive = thread { receiver.onReceive(type, packet) }
            val reply = sent.poll(2, TimeUnit.SECONDS)
            assertEquals((reply as? HeartbeatC2SP)?.id, 42L)
        } finally {
            frameRelease.countDown()
            worldRelease.countDown()
            worldDone.await(10, TimeUnit.SECONDS)
            frame.join(10_000)
            keepAlive?.join(10_000)
        }
    }
}
