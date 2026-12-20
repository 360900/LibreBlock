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

package org.libreblock.data.world.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.packet.receiver.PacketReceiver
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.int
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.UnloadChunkS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityCollectS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds

/** Packets received while a frame runs its entity traversal: none of them changes which entities that traversal ticks. */
@Test(groups = ["entities"])
class EntityTraversalPacketsTest {
    private val events: MutableList<Event> = Collections.synchronizedList(ArrayList())
    private val ticks: MutableList<Tick> = Collections.synchronizedList(ArrayList())
    private lateinit var session: PlaySession
    private lateinit var receiver: PacketReceiver

    private data class Event(val name: String, val thread: Thread)
    private data class Tick(val entity: Entity, val riding: Boolean)

    private fun setup() {
        events.clear()
        ticks.clear()
        session = ChunkFormatTestUtil.session(SMALL)
        val connection = NetworkConnection(ServerAddress("test"), false)
        session::connection.forceSet(connection)
        receiver = NettyClient(connection, session).receiver
        connection.state = ProtocolStates.PLAY
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        session.world.chunks.update(ChunkPosition(1, 0), ChunkData(), false)
    }

    /** One frame running one client tick of the entities. */
    private fun frame() = session.ticker.exclusive {
        session.world.entities.tick()
        events += Event("traversal end", Thread.currentThread())
    }

    private fun entity(id: Int, x: Double = 0.5, onTick: () -> Unit = {}) = RecordingEntity(session, ticks, Vec3d(x, 1.0, 0.5), onTick).apply {
        init()
        session.world.entities.add(id, null, this)
    }

    /** Hands [packet] to the receiver as [name], recording where it ran once handled. */
    private fun receive(name: String, packet: PlayS2CPacket, done: CountDownLatch) = receiver.onReceive(DefaultPackets.S2C[ProtocolStates.PLAY]!![name]!!, object : PlayS2CPacket {
        override fun handle(session: PlaySession) {
            try {
                packet.handle(session)
                events += Event(name, Thread.currentThread())
            } finally {
                done.countDown()
            }
        }

        override fun log(reducedLog: Boolean) = Unit
    })

    /** Receives on a network thread, which must not wait for the frame. */
    private fun network(block: () -> Unit): Thread {
        val network = thread(name = "network") { block() }
        network.join(2_000)
        assertFalse(network.isAlive, "the network thread waited for the frame")
        return network
    }

    private fun assertWorkerReady() {
        assertTrue(DefaultThreadPool.awaitIdle(10.seconds), "the pool stayed busy")
        assertTrue(DefaultThreadPool.queueSize < DefaultThreadPool.threadCount - 1, "the pool queue reached the cutoff for packets handled on the pool")
    }

    private fun await(condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            assertTrue(System.nanoTime() < end, "timed out")
            Thread.sleep(1)
        }
    }

    private fun frameWaiters() = (FRAME.get(session.ticker) as ReentrantLock).hasQueuedThreads()

    private fun packet(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(session).apply(write).toArray(), session)

    private fun events(name: String) = events.filter { it.name == name }

    private fun index(name: String) = events.indexOfFirst { it.name == name }

    fun `an unbundled pickup during a traversal waits for it behind the earlier chunk`() {
        setup()
        val chunk = ChunkS2CP(ChunkFormatTestUtil.buffer(session, concat(int(2), int(0), ByteArray(1), bytes("08"), ByteArray(15))))
        val pickup = EntityCollectS2CP(packet { writeVarInt(VEHICLE); writeVarInt(99); writeVarInt(1) })
        val chunkDone = CountDownLatch(1)
        val pickupDone = CountDownLatch(1)
        var network: Thread? = null
        val seen = ArrayList<Boolean>()

        val vehicle = entity(VEHICLE)
        entity(HOOK) {
            if (chunkDone.count == 0L) return@entity
            assertWorkerReady()
            network = network {
                receive("level_chunk_with_light", chunk, chunkDone)
                receive("take_item_entity", pickup, pickupDone)
            }
            assertTrue(chunkDone.await(10, TimeUnit.SECONDS), "the chunk was not applied")
            // Either the pickup already ran, or it waits for this frame behind the chunk.
            await { pickupDone.count == 0L || frameWaiters() }
            seen += vehicle in session.world.entities
        }
        val rider = entity(RIDER)
        assertTrue(rider.attachment.mount(vehicle))

        frame()
        assertTrue(pickupDone.await(10, TimeUnit.SECONDS), "the pickup was not handled")

        val chunkEvent = events("level_chunk_with_light").single()
        assertTrue(chunkEvent.thread !== network && chunkEvent.thread !== Thread.currentThread(), "the chunk decoded on ${chunkEvent.thread.name}")
        assertTrue(index("level_chunk_with_light") < index("take_item_entity"), events.toString())
        assertTrue(index("traversal end") < index("take_item_entity"), events.toString())
        assertTrue(session.world.chunks.isTicking(ChunkPosition(2, 0)))
        assertEquals(seen, listOf(true))
        assertEquals(ticks.filter { it.entity === rider }, listOf(Tick(rider, true)))
        assertNull(session.world.entities[VEHICLE])
        assertNull(rider.attachment.vehicle)

        ticks.clear()
        frame()
        assertEquals(ticks.filter { it.entity === rider }, listOf(Tick(rider, false)))
    }

    fun `a chunk unloaded between two roots counts from the next traversal`() {
        setup()
        val unloaded = ChunkPosition(1, 0)
        val unload = UnloadChunkS2CP(ChunkFormatTestUtil.buffer(session, long(unloaded.raw)))
        val unloadDone = CountDownLatch(1)

        val first = entity(1) {
            if (unloadDone.count == 0L) return@entity
            assertWorkerReady()
            network { receive("forget_level_chunk", unload, unloadDone) }
            assertTrue(unloadDone.await(10, TimeUnit.SECONDS), "the unload was not applied")
            assertFalse(session.world.chunks.isTicking(unloaded))
        }
        val second = entity(2, x = 16.5)
        val rider = entity(3, x = 16.5)
        assertTrue(rider.attachment.mount(second))

        frame()
        assertEquals(ticks, listOf(Tick(first, false), Tick(second, false), Tick(rider, true)))
        assertTrue(events("forget_level_chunk").single().thread !== Thread.currentThread())

        ticks.clear()
        frame()
        assertEquals(ticks, listOf(Tick(first, false)))
    }

    private class RecordingEntity(session: PlaySession, private val ticks: MutableList<Tick>, position: Vec3d, private val onTick: () -> Unit) : Entity(session, EntityType(Companion.identifier, null, 1.0f, 1.0f, factory = Companion), EntityData(session), position, EntityRotation.EMPTY) {
        private var riding = false

        override fun tickRiding() {
            riding = true
            try {
                super.tickRiding()
            } finally {
                riding = false
            }
        }

        override fun tick() {
            ticks += Tick(this, riding)
            super.tick()
            onTick()
        }

        companion object : EntityFactory<RecordingEntity> {
            override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) = Broken()
            override val identifier = libreblock("traversal_recording")
        }
    }

    private companion object {
        val SMALL = DimensionProperties(minY = 0, height = 16)
        val FRAME = SessionTicker::class.java.getDeclaredField("frame").apply { isAccessible = true }
        const val VEHICLE = 10
        const val HOOK = 11
        const val RIDER = 12
    }
}
