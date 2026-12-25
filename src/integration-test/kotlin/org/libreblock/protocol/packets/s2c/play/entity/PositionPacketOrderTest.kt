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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.world.World
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.ClientTickEndC2SP
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.protocol.packets.c2s.play.ReconfigureC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.s2c.play.InitializeS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readBytes
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.protocol.packets.s2c.play.RespawnS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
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

    /** A 1.20.1 server finds the translated answer too quick until its next tick and teleports again: a hundred times in a tick when it is answered at once. */
    fun `an older server gets one answer at once and the others with the next tick`() {
        TickTimer.GAME.paused = false
        val session = session()
        (session.connection as TestNetwork).serverProtocol = 763
        session.ticker::class.java.getDeclaredField("registered").apply { isAccessible = true }.setBoolean(session.ticker, true)
        fun answers() = session.packets().map { (it as? ConfirmTeleportC2SP)?.teleportId ?: it::class }
        for (id in 1..3) session.position(id, Vec3d(100.0 * id, 64.0, 0.0))
        assertEquals(answers(), listOf(1))
        assertEquals(session.player.physics.position, Vec3d(300.0, 64.0, 0.0))
        tick.invoke(session.ticker)
        assertEquals(answers(), listOf(2, 3, ClientTickEndC2SP::class))
        session.position(4, Vec3d(0.0, 64.0, 0.0))
        assertEquals(answers(), listOf<Any>())
        tick.invoke(session.ticker)
        assertEquals(answers(), listOf(4, ClientTickEndC2SP::class))
        tick.invoke(session.ticker)
        session.packets()
        session.position(5, Vec3d(0.0, 64.0, 0.0))
        assertEquals(answers(), listOf(5))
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
