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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.camera.view.person.PersonView
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.entity.move.PlayerFaceS2CP
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityPassengerS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Head yaw of the local player and of remote players (other/gaps-11 Part 1). */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class LocalHeadYawIT {

    private fun world() = MovementSpecUtil.world().apply {
        registries.parent = CreativeTestUtil.vanilla
        this::util.forceSet(SessionUtil(this))
    }

    private fun LocalPlayerEntity.head(previous: Float, head: Float) {
        setHeadRotation(head)
        oldHeadYaw = previous
    }

    private fun LocalPlayerEntity.drawn(partial: Float) = EntityAngles.lerpAngle(partial, oldHeadYaw, physics.headYaw)

    private fun PlaySession.boat(yaw: Float, turn: Float): Boat {
        val type = registries.entityType[minecraft("oak_boat")]!!
        val boat = type.build(this, Vec3d(0.5, 64.0, 0.5), EntityRotation(yaw, 0.0f), EntityData(this), null)!! as Boat
        boat.init()
        world.entities.add(100, null, boat)
        boat.physics().deltaRotation = turn
        return boat
    }

    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    fun `mouse turn moves the camera and the model pitch at once, not the head`() {
        val player = world().spawn(yaw = 10.0f)
        player.physics().oldRotation = EntityRotation(10.0f, 0.0f)
        player.head(10.0f, 10.0f)
        // 200 and 400 / 3 turn units of 0.15 degrees: 30 and 20 degrees
        PersonView.turn(player, 200.0, 400.0 / 3.0)
        val yaw = player.physics.rotation.yaw
        assertEquals(yaw, 40.0f, 1.0e-4f)
        assertEquals(player.physics.oldRotation.yaw, 40.0f, 1.0e-4f)
        assertEquals(player.physics.oldRotation.pitch, 20.0f, 1.0e-4f)
        assertEquals(player.drawn(0.5f), 10.0f)
        val state = LivingRenderState().apply { extract(player, 0.5f, 0.0f, 0.0f, false) }
        assertEquals(state.headPitch, 20.0f, 1.0e-4f)

        player.tick()
        assertEquals(player.oldHeadYaw, 10.0f)
        assertEquals(player.physics.headYaw, yaw)
        assertEquals(player.drawn(0.5f), 25.0f, 1.0e-4f)
    }

    fun `mouse turn clamps the pitch and the previous pitch without wrapping`() {
        val player = world().spawn(yaw = 10.0f, pitch = 80.0f)
        player.physics().oldRotation = EntityRotation(10.0f, 85.0f)
        PersonView.turn(player, 0.0, 100.0)
        assertEquals(player.physics.rotation.pitch, 90.0f)
        assertEquals(player.physics.oldRotation.pitch, 90.0f)

        player.physics().forceSetRotation(EntityRotation(10.0f, -80.0f))
        player.physics().oldRotation = EntityRotation(10.0f, -80.0f)
        PersonView.turn(player, 0.0, -2400.0)
        // -440 wraps to -80 for the rotation; the previous pitch is only clamped
        assertEquals(player.physics.rotation.pitch, -80.0f, 1.0e-4f)
        assertEquals(player.physics.oldRotation.pitch, -90.0f)
    }

    fun `a non-finite mouse turn keeps the rotation but moves the previous rotation unguarded`() {
        val player = world().spawn(yaw = 10.0f, pitch = 20.0f)
        player.physics().oldRotation = EntityRotation(10.0f, 20.0f)
        PersonView.turn(player, Double.NaN, Double.POSITIVE_INFINITY)
        assertEquals(player.physics.rotation, EntityRotation(10.0f, 20.0f))
        assertTrue(player.physics.oldRotation.yaw.isNaN())
        assertEquals(player.physics.oldRotation.pitch, 90.0f)

        // other writers still keep the previous rotation finite
        player.physics().oldRotation = EntityRotation(Float.NaN, 5.0f)
        assertTrue(player.physics.oldRotation.yaw.isNaN())
        player.physics().oldRotation = EntityRotation(1.0f, 5.0f)
        player.physics().oldRotation = EntityRotation(Float.NaN, 6.0f)
        assertEquals(player.physics.oldRotation, EntityRotation(1.0f, 6.0f))
    }

    fun `previous head is shifted into range`() {
        val player = world().spawn(yaw = -170.0f)
        player.head(0.0f, 170.0f)
        player.tick()
        assertEquals(player.physics.headYaw, -170.0f)
        assertEquals(player.oldHeadYaw, -190.0f)
        assertEquals(player.drawn(0.5f), -180.0f)
    }

    fun `half turn goes the negative way`() {
        val player = world().spawn()
        player.head(0.0f, 0.0f)
        player.forceRotate(EntityRotation(180.0f, 0.0f))
        player.tick()
        assertEquals(player.physics.headYaw, 180.0f)
        assertEquals(player.oldHeadYaw, 360.0f)
        assertEquals(player.drawn(0.5f), 270.0f)
    }

    fun `head is not wrapped`() {
        val player = world().spawn(yaw = 7230.0f)
        player.tick()
        assertEquals(player.physics.headYaw, 7230.0f)
    }

    fun `rotate head packet is overwritten by the copy`() {
        val player = world().spawn()
        player.head(0.0f, 0.0f)
        player.lerpHeadTo(90.0f)
        repeat(4) {
            player.tick()
            assertEquals(player.physics.headYaw, 0.0f)
        }
    }

    fun `player in a chunk that is not loaded still ticks`() {
        val player = world().spawn(x = 1000.5, z = 1000.5, yaw = 40.0f)
        player.head(0.0f, 0.0f)
        val attack = player.attackCounter
        player.tick()
        assertEquals(player.physics.headYaw, 40.0f)
        assertEquals(player.attackCounter, attack + 1)
    }

    fun `uncontrolled boat clamps yaw but not head`() {
        val session = world()
        val player = session.spawn(yaw = -100.0f)
        val boat = session.boat(20.0f, 0.0f)
        player.attachment.vehicle = boat
        player.tickRiding()
        assertEquals(player.physics.rotation.yaw, -85.0f)
        assertEquals(player.physics.headYaw, -100.0f)
        player.tickRiding()
        assertEquals(player.physics.headYaw, -85.0f)
    }

    fun `controlled boat turns yaw and head`() {
        val session = world()
        val player = session.spawn(yaw = 30.0f)
        val boat = session.boat(5.0f, 5.0f)
        player.attachment.vehicle = boat
        player.tickRiding()
        assertEquals(player.physics.rotation.yaw, 35.0f)
        assertEquals(player.physics.headYaw, 35.0f)
    }

    fun `not loaded player is still turned by its boat`() {
        val session = world()
        val player = session.spawn(yaw = 30.0f)
        player.head(20.0f, 30.0f)
        val boat = session.boat(5.0f, 5.0f)
        player.attachment.vehicle = boat
        session.load.start(WorldLoadReasons.OTHER)
        try {
            player.tickRiding()
        } finally {
            session.load.stop()
        }
        assertEquals(player.physics.rotation.yaw, 35.0f)
        assertEquals(player.physics.headYaw, 35.0f)
        assertEquals(player.oldHeadYaw, 20.0f)
    }

    fun `boarding a boat by packet snaps yaw and head`() {
        val session = world()
        val player = session.spawn()
        player.head(12.0f, 0.0f)
        session.boat(70.0f, 0.0f)
        session.registries.messageType.add(2, ChatMessageType(DefaultMessageTypes.GAME, TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.HOTBAR))
        val id = session.world.entities.getId(player)!!
        EntityPassengerS2CP(session.buffer { writeVarInt(100); writeVarInt(1); writeVarInt(id) }).handle(session)
        assertEquals(player.physics.rotation.yaw, 70.0f)
        assertEquals(player.physics.oldRotation.yaw, 70.0f)
        assertEquals(player.physics.headYaw, 70.0f)
        assertEquals(player.oldHeadYaw, 12.0f)
    }

    fun `remote player keeps its spawn head`() {
        val session = world()
        val remote = RemotePlayerEntity(session, session.registries.entityType[PlayerEntity]!!, EntityData(session), Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, PlayerAdditional("Bo"))
        remote.init()
        session.world.entities.add(7, UUID.randomUUID(), remote)
        remote.onSpawn(45.0f)
        remote.forceRotate(EntityRotation(90.0f, 0.0f))
        repeat(3) {
            remote.forceTick()
            assertEquals(remote.physics.headYaw, 45.0f)
        }
    }

    fun `new local player head`() {
        val player = world().spawn()
        player.random = object : Random() {
            override fun nextFloat() = 0.25f
        }
        player.session.util.prepareSpawn()
        player.forceRotate(EntityRotation(-180.0f, 0.0f))
        assertEquals(player.physics.headYaw, 90.0f)
        assertEquals(player.oldHeadYaw, 0.0f)
        assertEquals(player.physics.rotation.yaw, -180.0f)
        assertEquals(player.drawn(0.5f), 45.0f)
    }

    fun `respawn without data keeps the new head`() {
        val player = world().spawn(yaw = 33.0f)
        player.random = object : Random() {
            override fun nextFloat() = 0.25f
        }
        player.respawn(modifiers = false, entityData = false)
        val next = player.session.player
        assertEquals(next.physics.headYaw, 90.0f)
        assertEquals(next.oldHeadYaw, 0.0f)
        assertEquals(next.physics.rotation.yaw, -180.0f)
    }

    fun `look at sets head and body at once`() {
        val session = world()
        val player = session.spawn()
        player.head(10.0f, 40.0f)
        val bits = { value: Double -> "%016x".format(java.lang.Double.doubleToRawLongBits(value)) }
        val position = player.physics.position
        val hex = "01 ${bits(position.x - 10.0)} ${bits(position.y + player.eyeHeight)} ${bits(position.z)} 00"
        val bytes = hex.filterNot { it.isWhitespace() }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        PlayerFaceS2CP(PlayInByteBuffer(bytes, session)).handle(session)
        for (value in listOf(player.physics.headYaw, player.oldHeadYaw, player.bodyYaw, player.oldBodyYaw, player.physics.rotation.yaw, player.physics.oldRotation.yaw)) assertEquals(value, 90.0f)
        assertEquals(player.drawn(0.3f), 90.0f)

        player.tick()
        assertEquals(player.physics.headYaw, 90.0f)
        assertEquals(player.oldHeadYaw, 90.0f)
    }
}
