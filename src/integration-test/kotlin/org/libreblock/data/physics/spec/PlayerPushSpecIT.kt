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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.position
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.ClientTickEndC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.GroundChangeC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readBytes
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** The local player moved by pistons and shulker boxes, through whole client ticks. */
@Test(groups = ["physics"], dependsOnGroups = ["block"], singleThreaded = true)
class PlayerPushSpecIT {
    private val tick = SessionTicker::class.java.getDeclaredMethod("tick").apply { isAccessible = true }

    /** A player standing still on the floor; the last movement packet with a position was [reminder] ticks ago. */
    private fun standing(x: Double = 10.5, reminder: Int = 3): LocalPlayerEntity {
        TickTimer.GAME.paused = false
        val session = world()
        val player = session.spawn(x = x, z = 3.5)
        session::ticker.forceSet(SessionTicker(session).apply { init() })
        session.world.loaded = true
        session.load.stop()
        session.tick()
        while (session.tick().none { it is PositionC2SP }) Unit
        repeat(reminder) { assertEquals(session.tick(), emptyList<C2SPacket>()) }
        assertTrue(player.physics.onGround)
        player.position(x, 64.0, 3.5)
        return player
    }

    /** One client tick and the packets sent in it before `client_tick_end`. */
    private fun PlaySession.tick(): List<C2SPacket> {
        tick.invoke(ticker)
        val packets = packets()
        assertTrue(packets.last() is ClientTickEndC2SP)
        return packets.dropLast(1)
    }

    private fun PlaySession.move(position: BlockPosition, direction: Directions, moved: String = "stone") {
        world[position] = state("moving_piston")
        world.createMovingPiston(position)!!.setMovement(state(moved), direction, extending = true, source = false, progress = 0.0f)
    }

    private fun PlaySession.teleport(position: Vec3d, flags: Int = 0) {
        val buffer = PlayOutByteBuffer(this).apply {
            writeVarInt(5)
            for (value in listOf(position.x, position.y, position.z, 0.0, 0.0, 0.0)) writeDouble(value)
            writeFloat(0.0f)
            writeFloat(0.0f)
            writeInt(flags)
        }
        readBytes(this, buffer.toArray(), ::PositionRotationS2CP).handle(this)
    }

    private fun List<C2SPacket>.assertPosition(x: Double, y: Double, onGround: Boolean) {
        assertEquals(size, 1, toString())
        val packet = single() as PositionC2SP
        assertEquals(packet.position.x, x, 1.0E-6)
        assertEquals(packet.position.y, y, 1.0E-6)
        assertEquals(packet.onGround, onGround)
    }

    private fun List<C2SPacket>.assertStatus(onGround: Boolean) {
        assertEquals(size, 1, toString())
        assertEquals((single() as GroundChangeC2SP).onGround, onGround)
    }

    fun `a block moving sideways pushes twice, each in the packet of its tick`() {
        val player = standing()
        player.session.move(BlockPosition(10, 64, 3), Directions.EAST)
        player.position(10.5, 64.0, 3.5)
        player.session.tick().assertPosition(10.81, 64.0, false)
        assertEquals(player.physics.oldPosition.x, 10.5, 1.0E-9)
        player.session.tick().assertPosition(11.31, 64.0, false)
        assertEquals(player.physics.oldPosition.x, 10.81, 1.0E-6)
        player.session.tick().assertStatus(true)
        player.position(11.31, 64.0, 3.5)
        assertEquals(player.session.tick(), emptyList<C2SPacket>())
    }

    fun `a block moving up lifts the player who then lands on it`() {
        val player = standing()
        player.session.move(BlockPosition(10, 64, 3), Directions.UP)
        player.session.tick().assertPosition(10.5, 64.51, false)
        player.session.tick().assertPosition(10.5, 65.01, false)
        player.session.tick().assertPosition(10.5, 65.0, true)
    }

    fun `the push starts at the teleported position, whatever came first`() {
        for (first in listOf(true, false)) {
            val player = standing(x = 12.5)
            val session = player.session
            if (first) session.move(BlockPosition(10, 64, 3), Directions.EAST)
            session.teleport(Vec3d(10.5, 64.0, 3.5))
            if (!first) session.move(BlockPosition(10, 64, 3), Directions.EAST)
            val accept = session.packets().single() as ConfirmTeleportC2SP
            assertEquals(accept.position, Vec3d(10.5, 64.0, 3.5))
            session.tick().assertPosition(10.81, 64.0, false)
        }
    }

    fun `a teleport to the same place without velocity costs the ground for a tick`() {
        val player = standing(reminder = 3)
        player.session.teleport(Vec3d(10.5, 64.0, 3.5))
        assertTrue(player.session.packets().single() is ConfirmTeleportC2SP)
        player.session.tick().assertStatus(false)
        player.session.tick().assertStatus(true)
        assertEquals(player.session.tick(), emptyList<C2SPacket>())
    }

    fun `a teleport to the same place that keeps the velocity sends no movement`() {
        val velocity = PositionRotationS2CP.RELATIVE_VELOCITY_X or PositionRotationS2CP.RELATIVE_VELOCITY_Y or PositionRotationS2CP.RELATIVE_VELOCITY_Z
        for ((position, flags) in listOf(
            Vec3d(10.5, 64.0, 3.5) to 0,
            Vec3d.EMPTY to (PositionRotationS2CP.RELATIVE_X or PositionRotationS2CP.RELATIVE_Y or PositionRotationS2CP.RELATIVE_Z),
        )) {
            val player = standing(reminder = 3)
            player.session.teleport(position, flags or velocity)
            assertEquals((player.session.packets().single() as ConfirmTeleportC2SP).position, Vec3d(10.5, 64.0, 3.5))
            assertEquals(player.session.tick(), emptyList<C2SPacket>())
        }
    }

    fun `the reminder goes on over a teleport to the same place`() {
        val player = standing(reminder = 19)
        player.session.teleport(Vec3d(10.5, 64.0, 3.5))
        player.session.packets()
        player.session.tick().assertPosition(10.5, 64.0, false)
    }

    fun `only a push down onto a floor sets the ground flag`() {
        val physics = standing().physics
        val time = physics.entity.session.world
        for ((movement, y, expected) in listOf(
            Triple(Vec3d(0.3, 0.0, 0.0), 64.0, false), Triple(Vec3d(0.0, 0.3, 0.0), 64.0, false),
            Triple(Vec3d(0.0, -0.3, 0.0), 64.2, true), Triple(Vec3d(0.0, -0.3, 0.0), 65.0, false),
        )) {
            time.updateTime(time.time.age + 1)
            physics.forceTeleport(Vec3d(10.5, y, 3.5))
            physics.onGround = !expected
            physics.pistonMove(movement)
            assertEquals(physics.onGround, expected, "$movement")
        }
        physics.onGround = true
        physics.forceTeleport(Vec3d(10.5, 64.0, 3.5))
        time.updateTime(time.time.age + 1)
        physics.pistonMove(Vec3d(0.6, 0.0, 0.0))
        physics.onGround = true
        physics.pistonMove(Vec3d(0.6, 0.0, 0.0))
        assertTrue(physics.onGround)
        assertEquals(physics.position.x, 11.01, 1.0E-9)
    }

    fun `a honey block does not drag a player pushed before in the tick`() {
        for (pushed in listOf(false, true)) {
            val player = standing()
            val session = player.session
            session[9, 63, 3] = null
            player.forceTeleport(Vec3d(9.5, 63.9375, 3.5))
            if (pushed) session.move(BlockPosition(9, 64, 3), Directions.EAST)
            session.move(BlockPosition(10, 63, 3), Directions.EAST, "honey_block")
            session.tick()
            player.position(if (pushed) 9.81 else 10.0, 63.9375, 3.5)
        }
    }

    fun `slime gives its velocity to the own movement of the next tick`() {
        val player = standing()
        player.session.move(BlockPosition(10, 64, 3), Directions.EAST, "slime_block")
        player.session.tick().assertPosition(10.81, 64.0, false)
        assertEquals(player.physics.velocity.x, 1.0, 1.0E-9)
        player.session.tick()
        assertTrue(player.physics.position.x > 11.8, player.physics.position.toString())
    }

    fun `ticks with the same level time share one limit`() {
        val player = standing()
        val session = player.session
        session.move(BlockPosition(10, 64, 3), Directions.EAST)
        session.tick().assertPosition(10.81, 64.0, false)
        session.world.updateTime(session.world.time.age - 1)
        session.tick().assertPosition(11.01, 64.0, false)
    }

    fun `several moving blocks share one limit`() {
        val player = standing()
        val session = player.session
        session[10, 65, 3] = null
        session.move(BlockPosition(10, 64, 3), Directions.EAST)
        session.move(BlockPosition(10, 65, 3), Directions.EAST)
        session.tick()
        player.position(10.81, 64.0, 3.5)
        session.world.updateTime(session.world.time.age - 1)
        session.tick()
        player.position(11.01, 64.0, 3.5)
    }

    fun `a rider and the vehicle are pushed on their own before their packets`() {
        val player = standing()
        val session = player.session
        val type = registriesBoat(session)
        val boat = type.build(session, Vec3d(10.5, 64.0, 3.5), EntityRotation.EMPTY, EntityData(session), UUID.randomUUID()) as Boat
        boat.init()
        session.world.entities.add(100, null, boat)
        player.attachment.vehicle = boat
        session.tick()
        val before = boat.physics.position.x
        val rider = player.physics.position.x
        session.move(BlockPosition(10, 64, 3), Directions.EAST)
        val packets = session.tick()
        assertTrue(boat.physics.position.x > before + 0.4, "${boat.physics.position}")
        assertTrue(player.physics.position.x > rider + 0.1, "${player.physics.position}")
        assertTrue(packets.any { it is RotationC2SP })
        assertEquals(packets.filterIsInstance<MoveVehicleC2SP>().single().position.x, boat.physics.position.x, 1.0E-9)
    }

    private fun registriesBoat(session: PlaySession): EntityType {
        val name = minecraft("oak_boat")
        return session.registries.entityType[name] ?: EntityType(name, null, 1.375f, 0.5625f, factory = DefaultEntityFactories[name]!!)
    }

    fun `nothing is pushed while the tick rate is frozen`() {
        val player = standing()
        val session = player.session
        session.move(BlockPosition(10, 64, 3), Directions.EAST)
        session.world.ticks.state(20.0f, true)
        player.physics.velocity.z = 0.2
        val frozen = session.tick().single() as PositionC2SP
        assertTrue(frozen.onGround)
        assertEquals(frozen.position.x, 10.5, 1.0E-6)
        assertEquals(frozen.position.z, 3.7, 1.0E-6)
        session.world.ticks.state(20.0f, false)
        session.tick()
        assertEquals(player.physics.position.x, 10.81, 1.0E-6)
    }

    fun `a player that is not loaded is pushed without a movement packet`() {
        val player = standing()
        player.session.load.start(WorldLoadReasons.OTHER)
        player.session.move(BlockPosition(10, 64, 3), Directions.EAST)
        assertEquals(player.session.tick(), emptyList<C2SPacket>())
        player.position(10.81, 64.0, 3.5)
    }

    fun `an opening shulker box pushes in the packet of its tick`() {
        val player = standing()
        val session = player.session
        session[10, 63, 3] = session.state("shulker_box").withProperties(BlockProperties.FACING to Directions.UP)
        val box = session.world.getBlockEntity(BlockPosition(10, 63, 3)) as ShulkerBoxBlockEntity
        box.setBlockActionData(1, 1)
        session.tick().assertPosition(10.5, 64.11, false)
    }
}
