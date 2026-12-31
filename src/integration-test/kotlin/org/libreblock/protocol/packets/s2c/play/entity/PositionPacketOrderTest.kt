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

package org.libreblock.protocol.packets.s2c.play.entity

import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.protocol.packet.State
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import com.viaversion.viaversion.api.type.Types
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.embedded.EmbeddedChannel
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.world.World
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.play.ClientTickEndC2SP
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.protocol.packets.c2s.play.ReconfigureC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.play.InitializeS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readBytes
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.protocol.packets.s2c.play.RespawnS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PlayerRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

@Test(groups = ["protocol"], singleThreaded = true)
class PositionPacketOrderTest {
    private val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"
    private val tick = SessionTicker::class.java.getDeclaredMethod("tick").apply { isAccessible = true }

    private fun session(): PlaySession {
        val session = PlayPacketTestUtil.session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        session::ticker.forceSet(SessionTicker(session).apply { init() })
        session::state.forceSet(DataObserver(PlaySessionStates.SPAWNING))
        session.login()
        return session
    }

    private fun PlaySession.login() {
        read(this, "00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(this)
        packets()
    }

    private fun PlaySession.packets(): List<C2SPacket> = generateSequence { (connection as TestNetwork).take() }.toList()

    private fun PlaySession.position(id: Int, position: Vec3d, yaw: Float = 0.0f, pitch: Float = 0.0f, flags: Int = 0) {
        val buffer = PlayOutByteBuffer(this).apply {
            writeVarInt(id)
            for (value in listOf(position.x, position.y, position.z, 0.0, 0.0, 0.0)) writeDouble(value)
            writeFloat(yaw)
            writeFloat(pitch)
            writeInt(flags)
        }
        readBytes(this, buffer.toArray(), ::PositionRotationS2CP).handle(this)
    }

    private fun PlaySession.rotation(yaw: Float) {
        val buffer = PlayOutByteBuffer(this).apply { writeFloat(yaw); writeBoolean(false); writeFloat(0.0f); writeBoolean(false) }
        readBytes(this, buffer.toArray(), ::PlayerRotationS2CP).handle(this)
    }

    private fun PlaySession.assertState(position: Vec3d, rotation: EntityRotation, velocity: Vec3d = Vec3d.EMPTY) {
        assertEquals(player.physics.position, position)
        assertEquals(player.physics.rotation, rotation)
        assertEquals(player.physics.velocity.unsafe, velocity)
    }

    private fun C2SPacket.assertAccept(id: Int, position: Vec3d, rotation: EntityRotation) {
        this as ConfirmTeleportC2SP
        assertEquals(teleportId, id)
        assertEquals(this.position, position)
        assertEquals(this.rotation, rotation)
    }

    fun `accept at once then loaded movement and tick end`() {
        TickTimer.GAME.paused = false
        val session = session()
        val position = Vec3d(8.5, 70.0, 8.5)
        val rotation = EntityRotation(90.0f, 0.0f)
        session.position(1, position, yaw = 90.0f)
        session.packets().single().assertAccept(1, position, rotation)

        repeat(40) {
            tick.invoke(session.ticker)
            assertEquals(session.packets().map { it::class }, listOf(ClientTickEndC2SP::class))
        }
        session.assertState(position, rotation)

        session.load.chunksLoadStart()
        session.load.tracker!!.compiled()
        tick.invoke(session.ticker)
        val packets = session.packets()
        assertEquals(packets.map { it::class }, listOf(PlayerLoadedC2SP::class, PositionRotationC2SP::class, ClientTickEndC2SP::class))
        val movement = packets[1] as PositionRotationC2SP
        assertEquals(movement.position, position)
        assertEquals(movement.rotation, rotation)
    }

    fun `waiting position packets are accepted one after another`() {
        val session = session()
        session.position(1, Vec3d(10.0, 64.0, 10.0))
        session.position(2, Vec3d(1.0, 0.0, 0.0), flags = PositionRotationS2CP.RELATIVE_X or PositionRotationS2CP.RELATIVE_Y or PositionRotationS2CP.RELATIVE_Z)
        val packets = session.packets()
        assertEquals(packets.size, 2)
        packets[0].assertAccept(1, Vec3d(10.0, 64.0, 10.0), EntityRotation(0.0f, 0.0f))
        packets[1].assertAccept(2, Vec3d(11.0, 64.0, 10.0), EntityRotation(0.0f, 0.0f))
    }

    /** A 1.20.1 server finds the translated answer too quick until its next tick and teleports again: a hundred times in a tick when it is answered at once. 1.12.2 teleports twice. */
    fun `an older server gets its answers a server tick later and no other place before them`() = lateAnswers(763, 40, 60)

    /** A 1.8.9 server that reads the answer in the tick of a far teleport loses the player: no chunks, no damage. Seen with answers after 0 to 6 ms, never after 10 ms and more, but with 30 ms when it was busy. */
    fun `a 1_8 server gets its answers two server ticks later and no other place before them`() = lateAnswers(47, 60, 110)

    private fun PlaySession.drive(protocol: Int) {
        (connection as TestNetwork).serverProtocol = protocol
        ticker::class.java.getDeclaredField("registered").apply { isAccessible = true }.setBoolean(ticker, true)
    }

    /** Runs [block] with a clock that only moves by its parameter, to the milliseconds since the start. */
    private fun clocked(block: ((Long) -> Unit) -> Unit) {
        val frozen = MonotonicClock::class.java.getDeclaredField("frozenNanos").apply { isAccessible = true }
        MonotonicClock.freeze()
        val start = MonotonicClock.nanos
        try {
            block { frozen.set(MonotonicClock, start + it * 1_000_000L) }
        } finally {
            MonotonicClock.unfreeze()
        }
    }

    private fun PlaySession.assertMovement(packet: C2SPacket) {
        packet as PositionRotationC2SP
        assertEquals(packet.position, player.physics.position)
        assertEquals(packet.rotation, player.physics.rotation)
    }

    private fun lateAnswers(protocol: Int, early: Long, late: Long) {
        TickTimer.GAME.paused = false
        val session = session()
        session.drive(protocol)
        session.load.chunksLoadStart()
        session.load.tracker!!.compiled()
        tick.invoke(session.ticker)
        session.packets()
        // the translation makes a movement of the tick end for a 1.8 server
        val quiet = if (protocol < 107) emptyList() else listOf(ClientTickEndC2SP::class)
        clocked { at ->
            for (id in 1..3) session.position(id, Vec3d(1000.0 * id, 64.0, 0.0), yaw = 10.0f * id)
            assertEquals(session.player.physics.position, Vec3d(3000.0, 64.0, 0.0))
            assertEquals(session.packets(), emptyList<C2SPacket>())
            for (time in listOf(0L, early)) { // ticks can follow each other at once
                at(time)
                tick.invoke(session.ticker)
                assertEquals(session.packets().map { it::class }, quiet, "after $time ms")
            }
            at(late)
            tick.invoke(session.ticker)
            val packets = session.packets()
            for (id in 1..3) packets[id - 1].assertAccept(id, Vec3d(1000.0 * id, 64.0, 0.0), EntityRotation(10.0f * id, 0.0f))
            session.assertMovement(packets[3])
            assertEquals(packets.drop(4).map { it::class }, listOf(ClientTickEndC2SP::class))
            repeat(3) {
                tick.invoke(session.ticker)
                val falling = session.packets()
                assertEquals(falling.map { it::class }.toString(), listOf(PositionC2SP::class, ClientTickEndC2SP::class).toString())
                assertEquals((falling[0] as PositionC2SP).position, session.player.physics.position)
            }

            session.position(4, Vec3d(0.0, 64.0, 0.0))
            tick.invoke(session.ticker)
            assertEquals(session.packets().map { it::class }, quiet)
            at(late * 2)
            tick.invoke(session.ticker)
            val next = session.packets()
            next[0].assertAccept(4, Vec3d(0.0, 64.0, 0.0), EntityRotation(0.0f, 0.0f))
            session.assertMovement(next[1])
            assertEquals(next.drop(2).map { it::class }, listOf(ClientTickEndC2SP::class))
        }
    }

    fun `answers that wait are sent before the configuration`() {
        for (protocol in intArrayOf(764, 774)) {
            val session = session()
            session.drive(protocol)
            session.position(7, Vec3d(1.0, 70.0, 1.0))
            session.position(8, Vec3d(2.0, 70.0, 2.0))
            assertEquals(session.packets(), emptyList<C2SPacket>())
            read(session, "", ::ReconfigureS2CP).handle(session)
            val packets = session.packets()
            packets[0].assertAccept(7, Vec3d(1.0, 70.0, 1.0), EntityRotation(0.0f, 0.0f))
            packets[1].assertAccept(8, Vec3d(2.0, 70.0, 2.0), EntityRotation(0.0f, 0.0f))
            assertEquals(packets.drop(2).map { it::class }, listOf(ReconfigureC2SP::class))
            tick.invoke(session.ticker)
            assertEquals(session.packets(), emptyList<C2SPacket>())
        }
    }

    fun `the answer to a rotation follows the teleport that waits`() {
        val session = session()
        session.drive(763)
        clocked { at ->
            session.position(1, Vec3d(1.0, 70.0, 1.0), yaw = 5.0f)
            session.rotation(20.0f)
            assertEquals(session.packets(), emptyList<C2SPacket>())
            at(60)
            session.ticker.teleports.tick()
            val packets = session.packets()
            packets[0].assertAccept(1, Vec3d(1.0, 70.0, 1.0), EntityRotation(5.0f, 0.0f))
            assertEquals((packets[1] as RotationC2SP).rotation, EntityRotation(20.0f, 0.0f))
            assertEquals(packets.size, 2)
        }
    }

    /** The later teleport turned the player again: the view of now goes out, not that of the packet. */
    fun `the answer to a rotation follows the teleports before and after it`() {
        val session = session()
        session.drive(763)
        clocked { at ->
            session.position(1, Vec3d(1.0, 70.0, 1.0), yaw = 5.0f)
            session.rotation(20.0f)
            at(40)
            session.position(2, Vec3d(2.0, 70.0, 2.0), yaw = 30.0f)
            at(60)
            session.ticker.teleports.tick()
            session.packets().single().assertAccept(1, Vec3d(1.0, 70.0, 1.0), EntityRotation(5.0f, 0.0f))
            at(100)
            session.ticker.teleports.tick()
            val packets = session.packets()
            packets[0].assertAccept(2, Vec3d(2.0, 70.0, 2.0), EntityRotation(30.0f, 0.0f))
            assertEquals((packets[1] as RotationC2SP).rotation, EntityRotation(30.0f, 0.0f))
            assertEquals(packets.size, 2)
        }
    }

    /** The way of the client's packets to a server speaking [protocol]; to the names of the packets it gets. */
    private fun translation(protocol: Int): (PlaySession) -> List<String> {
        ViaTranslation.prepare(protocol)
        val release = Versions["26.4"]!!
        val channel = EmbeddedChannel()
        channel.pipeline().addLast(PacketDecoder.NAME, ChannelInboundHandlerAdapter()).addLast(PacketEncoder.NAME, ChannelOutboundHandlerAdapter())
        val user = ViaTranslation.inject(channel, protocol, null)
        fun write(data: ByteArray) = channel.writeAndFlush(ArbitraryByteArray(0, data.size, data)).cause()?.let { throw it }
        write(OutByteBuffer().apply { writeVarInt(0); HandshakeC2SP("127.0.0.1", 25565, HandshakeC2SP.Actions.PLAY, release.protocolId).write(this) }.toArray())
        while (channel.readOutbound<Any>() != null) Unit
        user.protocolInfo.setState(State.PLAY)
        val path = Via.getManager().protocolManager.getProtocolPath(ViaTranslation.CLIENT, ProtocolVersion.getProtocol(VersionType.RELEASE, protocol))!!
        val names = path.asReversed().firstNotNullOf { it.protocol().packetTypesProvider?.mappedServerboundPacketTypes()?.get(State.PLAY) } // some releases change no packet
        return { session ->
            for (packet in session.packets()) {
                val id = release.c2s[ProtocolStates.PLAY, DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]]
                write(PlayOutByteBuffer(session).apply { writeVarInt(id); (packet as PlayC2SPacket).write(this) }.toArray())
            }
            generateSequence { channel.readOutbound<ArbitraryByteArray>() }.map { names.typeById(Types.VAR_INT.readPrimitive(Unpooled.wrappedBuffer(it.array, it.offset, it.size)))!!.name }.toList()
        }
    }

    fun `only answers the translation adds a movement to wait`() {
        val releases = ProtocolVersion.getProtocols().filter { it.versionType == VersionType.RELEASE && ViaTranslation.supports(it.version) }.map { it.version }.distinct()
        assertTrue(ProtocolVersion.v26_3.version in releases)
        for (protocol in releases) {
            val session = session()
            session.drive(protocol)
            session.position(1, Vec3d(1.0, 70.0, 1.0))
            val server = translation(protocol)
            val atOnce = server(session)
            session.ticker.teleports.flush()
            val later = server(session)
            if (protocol == ProtocolVersion.v26_3.version) {
                assertEquals(atOnce to later, listOf("ACCEPT_TELEPORTATION") to emptyList<String>())
            } else {
                assertEquals(atOnce, emptyList<String>(), "$protocol")
                assertEquals(later.last(), "MOVE_PLAYER_POS_ROT", "$protocol")
            }
        }
    }

    /** Digging ends at once, but the server reads that after the answer; what the player digs next follows it. */
    fun `an older server gets the end of the digging after the answer`() {
        for (protocol in intArrayOf(47, 340, 763)) {
            val answer = listOfNotNull("ACCEPT_TELEPORTATION".takeIf { protocol > 47 }, "MOVE_PLAYER_POS_ROT")
            val session = session()
            session.drive(protocol)
            val server = translation(protocol)
            val breaking = session.camera.interactions.breaking
            clocked { at ->
                breaking::destroying.forceSet(true)
                session.position(1, Vec3d(10.0, 64.0, 10.0))
                assertFalse(breaking.destroying)
                breaking::destroying.forceSet(true)
                breaking.stop() // digging again
                at(40)
                session.ticker.teleports.tick()
                assertEquals(server(session), emptyList<String>(), "$protocol")
                at(110)
                session.ticker.teleports.tick()
                assertEquals(server(session), answer + listOf("PLAYER_ACTION", "PLAYER_ACTION"), "$protocol")
                breaking::destroying.forceSet(true)
                breaking.stop()
                assertEquals(server(session), listOf("PLAYER_ACTION"), "$protocol")
            }
        }
    }

    fun `a running block break is aborted after the accept`() {
        val session = session()
        session.camera.interactions.breaking::destroying.forceSet(true)
        session.position(1, Vec3d(10.0, 64.0, 10.0))
        assertEquals(session.packets().map { it::class }, listOf(ConfirmTeleportC2SP::class, PlayerActionC2SP::class))
    }

    fun `relative yaw of the first teleport`() {
        val session = session()
        session.assertState(Vec3d.EMPTY, EntityRotation(-180.0f, 0.0f))
        session.position(1, Vec3d(0.0, 64.0, 0.0), yaw = 90.0f, flags = PositionRotationS2CP.RELATIVE_YAW)
        session.packets().single().assertAccept(1, Vec3d(0.0, 64.0, 0.0), EntityRotation(-90.0f, 0.0f))
    }

    private fun PlaySession.old() {
        position(1, Vec3d(100.0, 70.0, -30.0), yaw = 30.0f, pitch = 10.0f)
        player.physics.velocity.put(Vec3d(0.1, 0.2, 0.3))
        packets()
    }

    private fun PlaySession.respawn(keep: String) = read(this, "00 $overworld 00 00 00 00 00 3F $keep", ::RespawnS2CP).handle(this)

    fun `respawn starts at the origin`() {
        for (keep in listOf("00", "01")) {
            val session = session()
            session.old()
            session.respawn(keep)
            session.assertState(Vec3d.EMPTY, EntityRotation(-180.0f, 0.0f))
        }
    }

    fun `respawn with entity data keeps velocity and rotation only`() {
        val session = session()
        session.old()
        session.respawn("02")
        session.assertState(Vec3d.EMPTY, EntityRotation(30.0f, 10.0f), Vec3d(0.1, 0.2, 0.3))
        session.position(2, Vec3d(1.0, 2.0, 3.0), yaw = 5.0f, flags = PositionRotationS2CP.RELATIVE_X or PositionRotationS2CP.RELATIVE_Y or PositionRotationS2CP.RELATIVE_Z or PositionRotationS2CP.RELATIVE_YAW)
        session.packets().single().assertAccept(2, Vec3d(1.0, 2.0, 3.0), EntityRotation(35.0f, 0.0f))
    }

    fun `accept before the configuration and a new player after it`() {
        val session = session()
        session.old()
        val old = session.player
        session.position(7, Vec3d(1.0, 70.0, 1.0))
        read(session, "", ::ReconfigureS2CP).handle(session)
        assertEquals(session.packets().map { it::class }, listOf(ConfirmTeleportC2SP::class, ReconfigureC2SP::class))
        session.login()
        assertTrue(session.player !== old)
        session.assertState(Vec3d.EMPTY, EntityRotation(-180.0f, 0.0f))
    }
}
