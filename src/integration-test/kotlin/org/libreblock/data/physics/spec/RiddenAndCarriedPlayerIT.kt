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
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.ground
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.position
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.velocity
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.VehicleInputC2SP
import org.libreblock.protocol.packets.s2c.play.entity.move.MoveVehicleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.TeleportS2CP
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityPassengerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.spawn.EntityDestroyS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Teleports, vehicles the player leaves or stands on, lava and the automatic jump in the input packet. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class RiddenAndCarriedPlayerIT {
    private val forward = PlayerMovementInput(forward = true)

    private fun PlaySession.entity(name: String, position: Vec3d, id: Int = 50): Entity {
        if (registries.entityType[minecraft(name)] == null) registries.parent = CreativeTestUtil.vanilla
        val entity = registries.entityType[minecraft(name)]!!.build(this, position, EntityRotation.EMPTY, EntityData(this), null)!!
        entity.init()
        world.entities.add(id, null, entity)
        entity._id = id
        return entity
    }

    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    private fun PlaySession.passengers(vehicle: Int, vararg ids: Int) = EntityPassengerS2CP(buffer { writeVarInt(vehicle); writeVarInt(ids.size); ids.forEach { writeVarInt(it) } }).handle(this)

    private fun PlaySession.teleport(id: Int, position: Vec3d) = PositionRotationS2CP(buffer {
        writeVarInt(id)
        for (value in doubleArrayOf(position.x, position.y, position.z, 0.0, 0.0, 0.0)) writeDouble(value)
        writeFloat(0.0f); writeFloat(0.0f)
        writeInt(RELATIVE_VELOCITY_AND_VIEW)
    }).handle(this)

    /** On an adult harnessed happy ghast high in the air, after some ride ticks. */
    private fun riding(input: PlayerMovementInput = PlayerMovementInput()): Pair<LocalPlayerEntity, Entity> {
        val session = world(floor = null)
        val player = session.spawn(y = 200.0, input = input)
        session.world.entities.add(1, null, player)
        player._id = 1
        val ghast = session.entity("happy_ghast", Vec3d(0.5, 200.0, 0.5))
        (ghast as LivingEntity).equipment[EquipmentSlots.BODY] = ItemStack(session.registries.item[minecraft("blue_harness")] ?: object : Item(minecraft("blue_harness")) {})
        player.attachment.mount(ghast)
        repeat(3) { player.ride(ghast) }
        session.packets()
        return player to ghast
    }

    private fun LocalPlayerEntity.ride(vehicle: Entity) {
        vehicle.forceTick()
        tickRiding()
        physics().sendMovement()
    }

    fun `a teleport after eating keeps velocity, view, fall distance and ground flag`() {
        val session = world()
        val player = session.spawn(velocity = Vec3d(0.1, -0.2, 0.3), onGround = true, yaw = 30.0f, pitch = 10.0f)
        player.physics.fallDistance = 2.5f
        session.teleport(7, Vec3d(8.5, 80.0, -3.5))
        player.position(8.5, 80.0, -3.5, 0.0)
        player.velocity(0.1, -0.2, 0.3, 0.0)
        assertEquals(player.physics.rotation, EntityRotation(30.0f, 10.0f))
        assertEquals(player.physics.fallDistance, 2.5f)
        player.ground(true)
        assertEquals(session.packets().filterIsInstance<ConfirmTeleportC2SP>().map { it.teleportId }, listOf(7))
    }

    fun `teleports are confirmed in order and only apply off the vehicle`() {
        val (player, _) = riding()
        val session = player.session
        val seat = player.physics.position
        session.teleport(3, Vec3d(1.0, 210.0, 1.0))
        assertEquals(player.physics.position, seat)
        session.passengers(50)
        session.teleport(4, Vec3d(2.0, 211.0, 2.0))
        session.teleport(5, Vec3d(3.0, 212.0, 3.0))
        player.position(3.0, 212.0, 3.0, 0.0)
        assertEquals(session.packets().filterIsInstance<ConfirmTeleportC2SP>().map { it.teleportId }, listOf(3, 4, 5))
    }

    fun `an older server places the rider before it ends the ride`() = place(0)

    fun `an older server places the rider a tick before it ends the ride`() = place(1)

    private fun place(ticks: Int) {
        val (player, vehicle) = riding()
        val session = player.session
        (session.connection as TestNetwork).serverProtocol = 110
        val place = Vec3d(1.5, 201.0876, 1.8875)
        session.teleport(3, place)
        repeat(ticks) { player.ride(vehicle) }
        session.passengers(50)
        player.position(place.x, place.y, place.z, 0.0)
        assertEquals(session.packets().filterIsInstance<ConfirmTeleportC2SP>().map { it.position }, listOf(place))
    }

    fun `a passenger list that keeps the rider also keeps the place for the end of the ride`() {
        val (player, vehicle) = riding()
        val session = player.session
        (session.connection as TestNetwork).serverProtocol = 110
        val place = Vec3d(1.5, 201.0876, 1.8875)
        session.teleport(3, place)
        session.passengers(50, 1)
        assertSame(player.attachment.vehicle, vehicle)
        player.ride(vehicle)
        assertTrue(player.physics.position != place, "sits again")
        session.passengers(50, 1)
        session.passengers(50)
        player.position(place.x, place.y, place.z, 0.0)
    }

    fun `a place from long before is not where the ride ends`() {
        val (player, vehicle) = riding()
        (player.session.connection as TestNetwork).serverProtocol = 110
        val place = Vec3d(1.5, 201.0876, 1.8875)
        player.session.teleport(3, place)
        repeat(6) { player.ride(vehicle); player.session.passengers(50, 1) }
        player.session.passengers(50)
        assertTrue(player.physics.position != place)
    }

    fun `a rider and its vehicle say nothing before the answer that waits`() {
        val (player, ghast) = riding()
        val session = player.session
        (session.connection as TestNetwork).serverProtocol = 763
        session.ticker::class.java.getDeclaredField("registered").apply { isAccessible = true }.setBoolean(session.ticker, true)
        val frozen = MonotonicClock::class.java.getDeclaredField("frozenNanos").apply { isAccessible = true }
        MonotonicClock.freeze()
        try {
            session.teleport(3, Vec3d(1.0, 210.0, 1.0))
            val moved = listOf(Vec3d(0.5, 201.0, 0.5), Vec3d(900.5, 200.0, 0.5))
            MoveVehicleS2CP(session.buffer { writeVec3d(moved[0]); writeFloat(0.0f); writeFloat(0.0f) }).handle(session)
            TeleportS2CP(session.buffer {
                writeVarInt(50); writeVec3d(moved[1]); writeVec3d(Vec3d.EMPTY)
                writeFloat(0.0f); writeFloat(0.0f); writeInt(0); writeBoolean(false)
            }).handle(session)
            player.ride(ghast)
            assertEquals(session.packets(), emptyList<C2SPacket>())

            frozen.set(MonotonicClock, MonotonicClock.nanos + 60_000_000L)
            session.connection.teleports.tick()
            val packets = session.packets()
            assertEquals(packets.map { it::class }, listOf(ConfirmTeleportC2SP::class, MoveVehicleC2SP::class, MoveVehicleC2SP::class))
            assertEquals((packets[0] as ConfirmTeleportC2SP).teleportId, 3)
            assertEquals(packets.drop(1).map { (it as MoveVehicleC2SP).position }, listOf(moved[1], moved[1])) // where it is by now
            player.ride(ghast)
            assertEquals(session.packets().map { it::class }, listOf(RotationC2SP::class, MoveVehicleC2SP::class))
        } finally {
            MonotonicClock.unfreeze()
        }
    }

    fun `the answer of a vehicle follows the teleports before and after it`() {
        val (player, _) = riding()
        val session = player.session
        (session.connection as TestNetwork).serverProtocol = 763
        session.ticker::class.java.getDeclaredField("registered").apply { isAccessible = true }.setBoolean(session.ticker, true)
        val frozen = MonotonicClock::class.java.getDeclaredField("frozenNanos").apply { isAccessible = true }
        MonotonicClock.freeze()
        val start = MonotonicClock.nanos
        try {
            session.teleport(3, Vec3d(1.0, 210.0, 1.0))
            val moved = Vec3d(0.5, 201.0, 0.5)
            MoveVehicleS2CP(session.buffer { writeVec3d(moved); writeFloat(0.0f); writeFloat(0.0f) }).handle(session)
            frozen.set(MonotonicClock, start + 40_000_000L)
            session.teleport(4, Vec3d(2.0, 211.0, 2.0))
            assertEquals(session.packets(), emptyList<C2SPacket>())

            frozen.set(MonotonicClock, start + 60_000_000L)
            session.connection.teleports.tick()
            assertEquals(session.packets().map { (it as ConfirmTeleportC2SP).teleportId }, listOf(3))

            frozen.set(MonotonicClock, start + 100_000_000L)
            session.connection.teleports.tick()
            val packets = session.packets()
            assertEquals(packets.map { it::class }, listOf(ConfirmTeleportC2SP::class, MoveVehicleC2SP::class))
            assertEquals((packets[0] as ConfirmTeleportC2SP).teleportId, 4)
            assertEquals((packets[1] as MoveVehicleC2SP).position, moved)
        } finally {
            MonotonicClock.unfreeze()
        }
    }

    private fun PlaySession.correct(position: Vec3d) = MoveVehicleS2CP(buffer { writeVec3d(position); writeFloat(0.0f); writeFloat(0.0f) }).handle(this)

    /** What the vehicle answers when it is corrected while a teleport waits and [then] happens before the end of the wait. */
    private fun answers(then: (LocalPlayerEntity, Entity) -> Unit): List<Vec3d> {
        val (player, ghast) = riding()
        val session = player.session
        (session.connection as TestNetwork).serverProtocol = 763
        session.ticker::class.java.getDeclaredField("registered").apply { isAccessible = true }.setBoolean(session.ticker, true)
        session.teleport(3, Vec3d(1.0, 210.0, 1.0))
        session.correct(Vec3d(0.5, 201.0, 0.5))
        then(player, ghast)
        assertEquals(session.packets(), emptyList<C2SPacket>())
        session.connection.teleports.flush()
        val packets = session.packets()
        assertEquals((packets.first() as ConfirmTeleportC2SP).teleportId, 3)
        return packets.drop(1).map { (it as MoveVehicleC2SP).position }
    }

    fun `the answer of a corrected vehicle holds its place of the time it is sent`() {
        val last = Vec3d(0.5, 203.0, 0.5)
        assertEquals(answers { player, _ -> player.session.correct(last) }, listOf(last, last))
        assertEquals(answers { _, ghast -> ghast.forceTeleport(last) }, listOf(last))
    }

    fun `a vehicle the player no longer controls does not answer`() {
        assertEquals(answers { player, _ -> player.session.passengers(50) }, emptyList<Vec3d>())
        assertEquals(answers { _, ghast -> (ghast as LivingEntity).equipment.remove(EquipmentSlots.BODY) }, emptyList<Vec3d>())
        assertEquals(answers { player, _ ->
            val next = player.session.entity("happy_ghast", Vec3d(30.5, 200.0, 0.5), id = 51)
            (next as LivingEntity).equipment[EquipmentSlots.BODY] = ItemStack(player.session.registries.item[minecraft("blue_harness")] ?: object : Item(minecraft("blue_harness")) {})
            player.session.passengers(50)
            player.attachment.mount(next)
            assertTrue(next.isLocallyAuthoritative)
        }, emptyList<Vec3d>())
    }

    fun `a boat carries nobody who stands on it`() {
        val session = world(floor = null)
        val boat = session.entity("oak_boat", Vec3d(0.5, 100.0, 0.5))
        val player = session.spawn(y = 100.5625, velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick()
        player.ground(true)
        player.position(0.5, 100.5625, 0.5)
        assertNull(player.physics.supportingBlock)
        boat.forceTeleport(Vec3d(0.9, 100.0, 0.5))
        boat.setVelocity(Vec3d(0.4, 0.0, 0.0))
        player.tick()
        player.position(0.5, 100.5625, 0.5)
        player.velocity(0.0, -0.0784, 0.0)
        player.ground(true)
        boat.forceTeleport(Vec3d(3.0, 100.0, 0.5))
        player.tick()
        player.ground(false)
        player.position(0.5, 100.5625 - 0.0784, 0.5)
    }

    fun `a boat that rises into the player lets it sink through`() {
        val session = world(floor = null)
        val boat = session.entity("oak_boat", Vec3d(0.5, 100.0, 0.5))
        val player = session.spawn(y = 100.5625, velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick()
        boat.forceTeleport(Vec3d(0.5, 100.01, 0.5))
        player.tick()
        player.position(0.5, 100.5625 - 0.0784, 0.5)
        player.ground(false)
        player.input = forward
        player.tick()
        assertTrue(player.physics.position.z > 0.5)
        assertTrue(player.physics.position.y < 100.5625 - 0.0784)
    }

    fun `the friction on a boat comes from the block below it`() {
        for ((floor, factor) in listOf(null to 0.6 * 0.91, "blue_ice" to 0.989 * 0.91)) {
            val session = world(floor = null)
            if (floor != null) session[0, 100, 0] = session.state(floor)
            session.entity("oak_boat", Vec3d(0.5, 100.5, 0.5))
            val player = session.spawn(y = 101.0625, velocity = Vec3d(0.1, -0.0784, 0.0), onGround = true)
            player.tick()
            player.ground(true)
            assertEquals(player.physics.velocity.x, 0.1 * factor, 1.0E-6, floor)
        }
    }

    private fun LocalPlayerEntity.step() {
        tick()
        physics().sendMovement()
    }

    fun `an automatic jump sets the jump bit of the next tick only`() {
        val session = world()
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.step()
        session.packets()
        player.physics().autoJumpRequest = true
        player.step()
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().map { it.flags }, listOf(0x10))
        player.step()
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().map { it.flags }, listOf(0x00))
        player.step()
        assertTrue(session.packets().filterIsInstance<VehicleInputC2SP>().isEmpty())

        player.input = PlayerMovementInput(jump = true)
        player.physics().autoJumpRequest = true
        player.step()
        player.step()
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().map { it.flags }, listOf(0x10))
    }

    fun `the jump bit of an automatic jump ends when the vehicle does not tick`() {
        val (player, ghast) = riding()
        val session = player.session
        player.physics().autoJumpRequest = true
        player.ride(ghast)
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().map { it.flags }, listOf(0x10))
        player.physics().sendMovement()
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().map { it.flags }, listOf(0x00))
        player.physics().sendMovement()
        assertTrue(session.packets().filterIsInstance<VehicleInputC2SP>().isEmpty())

        player.input = PlayerMovementInput(jump = true)
        player.physics().autoJumpRequest = true
        player.ride(ghast)
        player.physics().sendMovement()
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().map { it.flags }, listOf(0x10))
    }

    private fun lava(height: Double, x: Double, y: Double) {
        val session = world(floor = null)
        session.world.fill(BlockPosition(-3, 64, -3), BlockPosition(3, 64, 3), session.state("lava"))
        val player = session.spawn(y = 64.0 + 8.0 / 9.0 - height)
        player.physics().velocity.put(Vec3d(0.1, -0.1, 0.0))
        player.tick()
        player.velocity(x, y, 0.0)
    }

    fun `shallow lava drags by both factors and adjusts the fall`() = lava(0.3, x = 0.05, y = -0.105)
    fun `deep lava drags every axis by half`() = lava(0.7, x = 0.05, y = -0.07)
    fun `the threshold in lava does not depend on the ground`() = lava(0.2, x = 0.05, y = -0.105)

    fun `leaving a happy ghast resets the ride but not the movement`() {
        val (player, ghast) = riding()
        val session = player.session
        player.handsBusy = true
        player.attachment.boardingCooldown = 5
        player.velocity(0.0, -0.0784, 0.0)
        val position = player.physics.position
        session.passengers(50)
        assertNull(player.attachment.vehicle)
        assertEquals(player.attachment.boardingCooldown, 0)
        assertFalse(player.handsBusy)
        assertEquals(player.physics.position, position)
        assertEquals(player.physics.fallDistance, 0.0f)
        player.velocity(0.0, -0.0784, 0.0)
        ghast.discard()
        session.world.entities.remove(ghast)
        player.step()
        assertEquals(player.physics().jumpRidingScale, 0.0f)
        player.position(position.x, position.y - 0.0784, position.z)
        player.velocity(0.0, -0.155232, 0.0)
        assertTrue(session.packets().any { it is PositionC2SP || it is PositionRotationC2SP })
    }

    fun `the first tick on top of the ghast stays there`() {
        val (player, ghast) = riding()
        val session = player.session
        session.passengers(50)
        session.teleport(9, Vec3d(ghast.physics.position.x, ghast.physics.aabb!!.max.y, ghast.physics.position.z))
        val top = player.physics.position
        player.tick()
        assertEquals(player.physics.position, top)
        player.ground(true)
        player.velocity(0.0, -0.0784, 0.0)
    }

    fun `the horizontal part of the last ride tick goes on`() {
        for ((input, move, after) in listOf(Triple(forward, 0.037436, 0.03406676), Triple(PlayerMovementInput(), 0.017836, 0.01623076))) {
            val (player, _) = riding(forward)
            player.velocity(0.0, -0.0784, 0.017836)
            player.session.world.entities[50]!!.let { player.session.world.entities.remove(it) }
            val z = player.physics.position.z
            player.input = input
            player.tick()
            assertEquals(player.physics.position.z - z, move, 1.0E-6)
            assertEquals(player.physics.velocity.z, after, 1.0E-6)
        }
    }

    fun `a removed ghast puts the player on foot and a repeated passenger packet mounts anew`() {
        val (player, ghast) = riding()
        val session = player.session
        player.handsBusy = true
        val counter = player.sounds.ridingCounter
        session.passengers(50, 1)
        assertSame(player.attachment.vehicle, ghast)
        assertFalse(player.handsBusy)
        assertEquals(player.attachment.boardingCooldown, 0)
        assertEquals(player.sounds.ridingCounter, counter + 1)
        player.handsBusy = true
        EntityDestroyS2CP(session.buffer { writeVarInt(1); writeVarInt(50) }).handle(session)
        assertNull(player.attachment.vehicle)
        assertFalse(player.handsBusy)
    }

    private companion object {
        const val RELATIVE_VELOCITY_AND_VIEW = 0xF8
    }
}
