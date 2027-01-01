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

package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.display.DisplayEntity
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.monster.piglin.Piglin
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.entities.entities.projectile.Projectile
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.data.entities.interpolation.SteppedInterpolator
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.s2c.play.entity.EntityCollectS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.AddEntityMotionS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.EntityPositionSyncS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.HeadRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.MoveMinecartAlongTrackS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.MoveVehicleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.RelativeMoveS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.TeleportS2CP
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityAttachS2CP
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityPassengerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.spawn.EntityObjectSpawnS2CP
import org.libreblock.protocol.packets.s2c.play.tab.TabListS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.play.EntityMoveStep
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.test.IT
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*

/** entity/interpolation-tracking, test vectors and behaviors. */
@Test(groups = ["entities"])
class InterpolationTrackingTest {

    private fun <T : Entity> spawn(session: PlaySession, name: String, position: Vec3d = Vec3d.EMPTY, rotation: EntityRotation = EntityRotation.EMPTY, id: Int? = null, uuid: UUID? = UUID.randomUUID()): T {
        val identifier = minecraft(name)
        val type = session.registries.entityType[identifier] ?: EntityType(identifier, null, if (name == BOAT) 1.375f else 0.6f, if (name == BOAT) 0.5625f else 1.8f, factory = DefaultEntityFactories[identifier] ?: throw IllegalArgumentException("No entity $name"))
        val entity = type.build(session, position, rotation, null, uuid)!!
        entity.init()
        session.world.entities.add(id, uuid, entity)
        @Suppress("UNCHECKED_CAST")
        return entity as T
    }

    private fun remotePlayer(session: PlaySession, position: Vec3d = Vec3d.EMPTY, id: Int? = null): RemotePlayerEntity {
        val player = RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), position, EntityRotation.EMPTY, PlayerAdditional("Dummy"))
        player.init()
        session.world.entities.add(id, UUID.randomUUID(), player)
        return player
    }

    private fun PlaySession.packet(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    private fun PlayOutByteBuffer.delta(x: Int, y: Int, z: Int) {
        writeShort(x)
        writeShort(y)
        writeShort(z)
    }

    private fun PlaySession.passengers(vehicle: Int, vararg passengers: Int) = EntityPassengerS2CP(packet {
        writeVarInt(vehicle)
        writeVarInt(passengers.size)
        passengers.forEach { writeVarInt(it) }
    }).handle(this)

    private fun PlaySession.teleport(id: Int, position: Vec3d) = TeleportS2CP(packet {
        writeVarInt(id)
        writeVec3d(position)
        writeVec3d(Vec3d(0.0, 0.2, 0.0))
        writeFloat(90.0f)
        writeFloat(0.0f)
        writeInt(0x01EF)
        writeBoolean(false)
    }).handle(this)

    private fun PlaySession.moveVehicle(position: Vec3d, yaw: Float) = MoveVehicleS2CP(packet {
        writeVec3d(position)
        writeFloat(yaw)
        writeFloat(0.0f)
    }).handle(this)

    private fun Entity.assertPosition(x: Double, y: Double, z: Double, delta: Double = 0.0) {
        val position = physics.position
        assertEquals(position.x, x, delta)
        assertEquals(position.y, y, delta)
        assertEquals(position.z, z, delta)
    }

    private fun Entity.set(field: EntityDataField, value: Any) {
        val registries = session.registries
        data[registries.getEntityDataIndex(field) ?: 100.also { registries.entityDataIndexMap[field] = it }] = value
    }

    private fun assertVector(actual: Vec3d?, x: Double, y: Double, z: Double) {
        assertNotNull(actual)
        assertEquals(actual!!.x, x, 0.0)
        assertEquals(actual.y, y, 0.0)
        assertEquals(actual.z, z, 0.0)
    }

    private fun Entity.aiStep() = (physics as LivingEntityPhysics<*>).tickMovement()

    private fun teleportTarget(session: PlaySession): Entity {
        val boat = spawn<Entity>(session, BOAT, Vec3d(10.0, 64.0, 0.0), EntityRotation(90.0f, 0.0f), 1)
        boat.physics.setOld(Vec3d(9.5, 64.0, 0.0), EntityRotation(80.0f, 0.0f))
        boat.physics.velocity.put(Vec3d(0.0, 0.0, 1.0))
        return boat
    }


    fun `relative move quantizes moving axes only`() {
        val session = createSession()
        val item = spawn<Entity>(session, "item", Vec3d(10.0001, 64.0001, -5.0), id = 1)
        RelativeMoveS2CP(session.packet { writeVarInt(1); writeVarInt(1); delta(4096, 0, -2048) }).handle(session)
        val target = Vec3d(11.0, 64.0001, -5.5)
        assertEquals(item.physics.position, target)
        assertEquals(item.positionBase, target)
        assertTrue(item.physics.onGround)
    }

    fun `relative move stepped path`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0), id = 1)
        val packet = RelativeMoveS2CP(session.packet {
            writeVarInt(1)
            writeVarInt(5)
            writeBoolean(false)
            writeVarInt(1)
            delta(2048, 0, 0)
            writeVarInt(2)
            delta(2048, 4096, 0)
        })
        val path = packet.movement.decode(zombie.positionBase)
        assertTrue(path.stepped)
        assertFalse(path.startImmediately)
        assertTrue(packet.movement.onGround)
        assertEquals(path.steps.map { it.position }, listOf(Vec3d(0.5, 64.0, 0.0), Vec3d(1.0, 65.0, 0.0)))
        assertEquals(path.steps.map { it.offset }, listOf(1, 2))
        packet.handle(session)
        assertEquals(zombie.positionBase, Vec3d(1.0, 65.0, 0.0))
    }

    fun `relative move rounds half up`() {
        val decoded = EntityMoveStep(0, 1, 0, 1).decode(Vec3d(-20480.5 / 4096, 64.0, 20480.5 / 4096))
        assertEquals(decoded.x, -4.999755859375)
        assertEquals(decoded.y, 64.0)
        assertEquals(decoded.z, 5.00048828125)
    }

    /** Recorded on 1.16.1: the boat rests at 4.523258, 18527 steps, and the player it let go stands on it at 5.085758. */
    fun `an older server counts relative moves from places rounded down`() {
        fun rest(protocol: Int): Double {
            val session = createSession()
            (session.connection as TestNetwork).serverProtocol = protocol
            val boat = spawn<Entity>(session, "oak_boat", Vec3d(8.5, 5.1, 1010.5), id = 1)
            for (step in intArrayOf(-983, -1330, -32, -23, 6)) RelativeMoveS2CP(session.packet { writeVarInt(1); writeVarInt(0); delta(0, step, 0) }).handle(session)
            return boat.positionBase.y
        }
        for (protocol in intArrayOf(110, 736, 758)) {
            assertEquals(rest(protocol), 18527 / 4096.0, "$protocol")
            assertTrue(rest(protocol) + 0.5625 <= 5.085758214790598, "$protocol")
        }
        for (protocol in intArrayOf(762, ProtocolDefinition.PROTOCOL_VERSION)) assertEquals(rest(protocol), 18528 / 4096.0, "$protocol")
    }

    @Test(expectedExceptions = [IllegalStateException::class])
    fun `relative move with more steps than bytes fails`() {
        val session = createSession()
        RelativeMoveS2CP(session.packet { writeVarInt(1); writeVarInt(5); writeBoolean(false); writeVarInt(1); delta(1, 0, 0) })
    }

    fun `angle bytes`() {
        val buffer = PlayInByteBuffer(byteArrayOf(-128, -64, 0, 127), createSession())
        assertEquals(buffer.readAngle(), -180.0f)
        assertEquals(buffer.readAngle(), -90.0f)
        assertEquals(buffer.readAngle(), 0.0f)
        assertEquals(buffer.readAngle(), 178.59375f)
    }

    fun `linear boat`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT, Vec3d(0.0, 64.0, 0.0), EntityRotation(170.0f, 0.0f))
        boat.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 64.0, 0.0)), -170.0f, 30.0f)
        val yaw = floatArrayOf(176.66667f, 183.33333f, 190.0f)
        for (i in 0 until 3) {
            boat.interpolator!!.tick(1.0f)
            boat.assertPosition(i + 1.0, 64.0, 0.0)
            assertEquals(boat.physics.rotation.yaw, yaw[i], 1.0E-4f)
            assertEquals(boat.physics.rotation.pitch, (i + 1) * 10.0f, 1.0E-5f)
        }
        assertFalse(boat.interpolator!!.interpolating)
    }

    fun `stepped zombie with rotation`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        val handler = zombie.interpolator as SteppedInterpolator
        zombie.moveOrInterpolate(InterpolationPath.linear(Vec3d(0.0, 64.0, 0.0)), 0.0f, 0.0f)
        repeat(3) { handler.tick(1.0f) }
        assertFalse(handler.interpolating)
        assertEquals(handler.targetPosition, Vec3d(0.0, 64.0, 0.0))

        zombie.moveOrInterpolate(InterpolationPath(listOf(InterpolationPath.Step(Vec3d(1.0, 64.0, 0.0), 1), InterpolationPath.Step(Vec3d(4.0, 64.0, 0.0), 2)), true, false), 90.0f, 30.0f)
        assertEquals(handler.queued, listOf(Vec3d(1.0, 64.0, 0.0) to 30.0f, Vec3d(4.0, 64.0, 0.0) to 90.0f))
        val x = doubleArrayOf(1.0, 2.5, 4.0)
        for (i in 0 until 3) {
            handler.tick(1.0f)
            zombie.assertPosition(x[i], 64.0, 0.0)
            assertEquals(zombie.physics.rotation, EntityRotation((i + 1) * 30.0f, (i + 1) * 10.0f))
        }
        assertFalse(handler.interpolating)
    }

    fun `pushed and server and client self moves shift the target`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        zombie.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 64.0, 0.0)), 0.0f, 0.0f)
        zombie.physics.move(Vec3d(0.0, 0.0, 1.0), true)
        assertEquals(zombie.interpolator!!.targetPosition, Vec3d(3.0, 64.0, 1.0))
        zombie.physics.move(Vec3d(0.0, 0.0, 1.0))
        assertEquals(zombie.interpolator!!.targetPosition, Vec3d(3.0, 64.0, 1.0))

        val hook = spawn<Entity>(session, "fishing_bobber", Vec3d(0.0, 64.0, 0.0))
        hook.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 64.0, 0.0)), 0.0f, 0.0f)
        hook.physics.move(Vec3d(0.0, 0.0, 1.0))
        assertEquals(hook.interpolator!!.targetPosition, Vec3d(3.0, 64.0, 1.0))
    }

    fun `remote player at 40 ticks per second`() {
        val session = createSession()
        session.world.ticks.state(40.0f, false)
        assertEquals(session.world.ticks.relativeSpeed, 2.0f)
        val player = remotePlayer(session, Vec3d(0.0, 64.0, 0.0))
        val handler = player.interpolator as SteppedInterpolator
        player.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 64.0, 0.0)), null, null)
        assertEquals(handler.totalWeight, 2.0f)
        assertEquals(handler.remaining, 3.0f)
        handler.tick(2.0f)
        player.assertPosition(2.000000059604644775390625, 64.0, 0.0)
        assertEquals(handler.totalWeight, 0.6666666269302368f)
        assertEquals(handler.remaining, 1.0f)
        handler.tick(2.0f)
        player.assertPosition(3.0, 64.0, 0.0)
        assertFalse(handler.interpolating)
    }

    fun `experimental minecart track`() {
        val session = createSession()
        session.features += minecraft("minecart_improvements")
        val cart = spawn<AbstractMinecart>(session, "minecart", Vec3d(0.0, 64.0, 0.0), id = 1)
        assertNull(cart.interpolator)
        MoveMinecartAlongTrackS2CP(session.packet {
            writeVarInt(1)
            writeVarInt(2)
            writeVec3d(Vec3d(1.0, 64.0, 0.0))
            writeVec3d(Vec3d(0.5, 0.0, 0.0))
            writeByte(0)
            writeByte(0)
            writeFloat(1.0f)
            writeVec3d(Vec3d(3.0, 64.0, 0.0))
            writeVec3d(Vec3d(1.0, 0.0, 0.0))
            writeByte(64)
            writeByte(0)
            writeFloat(2.0f)
        }).handle(session)

        cart.tick()
        cart.assertPosition(1.0000000298023224, 64.0, 0.0)
        assertEquals(cart.physics.velocity.x, 0.5000000074505806)
        assertEquals(cart.physics.rotation.yaw, 90.0f * 1.4901161E-8f)
        cart.tick()
        cart.assertPosition(2.0, 64.0, 0.0)
        assertEquals(cart.physics.velocity.x, 0.75)
        assertEquals(cart.physics.rotation.yaw, 45.0f)
        cart.tick()
        cart.assertPosition(3.0, 64.0, 0.0)
        assertEquals(cart.physics.velocity.x, 1.0)
        assertEquals(cart.physics.rotation.yaw, 90.0f)
    }

    fun `experimental minecart render step`() {
        val session = createSession()
        session.features += minecraft("minecart_improvements")
        val cart = spawn<AbstractMinecart>(session, "minecart", Vec3d(0.0, 64.0, 0.0), id = 1)
        assertNull(cart.trackStep(0.5f))
        cart.addTrack(listOf(
            AbstractMinecart.TrackStep(Vec3d(1.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 1.0f),
            AbstractMinecart.TrackStep(Vec3d(3.0, 64.0, 0.0), Vec3d.EMPTY, 90.0f, 0.0f, 2.0f),
        ))
        cart.tick()
        // delay 3, partial 0.5: alpha 1/6, threshold 0.5 of the total weight 3, half way into step 0 from the old point
        val half = cart.trackStep(0.5f)!!
        assertEquals(half.position.x, 0.5, 1.0E-7)
        assertEquals(half.yaw, 0.0f)
        cart.tick()
        // delay 2, partial 0.5: alpha 1/2, threshold 1.5, a quarter into step 1
        val quarter = cart.trackStep(0.5f)!!
        assertEquals(quarter.position.x, 1.5, 1.0E-6)
        assertEquals(quarter.yaw, 22.5f, 1.0E-4f)
        cart.tick()
        cart.tick()
        assertNull(cart.trackStep(0.5f))
    }

    /** item/client-behavior 29a.2: what a boat placed at a point collides with (block/signals-pushable 26.1, world border). */
    fun `a new boat collides with collidable and pushable entities and the world border`() {
        val session = createSession()
        val world = session.world
        val box = AABB(-0.6875, 64.0, -0.6875, 0.6875, 64.5625, 0.6875)
        session.player.physics.forceTeleport(Vec3d(50.0, 64.0, 0.0))
        spawn<Entity>(session, "armor_stand", Vec3d(0.0, 64.0, 0.0), id = 1)
        assertFalse(world.hasBoatCollision(box))
        spawn<Entity>(session, BOAT, Vec3d(1.0, 64.0, 0.0), id = 2)
        assertTrue(world.hasBoatCollision(box))
        assertFalse(world.hasBoatCollision(box.offset(Vec3d(10.0, 0.0, 0.0))))
        assertTrue(world.hasBoatCollision(box.offset(Vec3d(50.0, 0.0, 0.0))))
        spawn<Entity>(session, "zombie", Vec3d(10.0, 64.0, 0.0), id = 3)
        assertTrue(world.hasBoatCollision(box.offset(Vec3d(10.0, 0.0, 0.0))))

        assertFalse(world.hasBorderCollision(0.0, 0.0, box))
        world.border.setSize(20.0)
        assertFalse(world.hasBorderCollision(0.0, 0.0, box))
        assertTrue(world.hasBorderCollision(9.5, 0.0, box.offset(Vec3d(9.5, 0.0, 0.0))))
    }

    fun `classic minecart has no render step`() {
        val session = createSession()
        val cart = spawn<AbstractMinecart>(session, "minecart", Vec3d(0.0, 64.0, 0.0))
        cart.addTrack(listOf(AbstractMinecart.TrackStep(Vec3d(1.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 1.0f)))
        cart.tick()
        assertNull(cart.trackStep(0.5f))
    }

    fun `classic minecart ignores track steps`() {
        val session = createSession()
        val cart = spawn<AbstractMinecart>(session, "minecart", Vec3d(0.0, 64.0, 0.0))
        cart.addTrack(listOf(AbstractMinecart.TrackStep(Vec3d(1.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 1.0f)))
        cart.tick()
        assertNotNull(cart.interpolator)
        cart.assertPosition(0.0, 64.0, 0.0)
    }

    fun `head lerp`() {
        val session = createSession()
        val zombie = spawn<LivingEntity>(session, "zombie", id = 1)
        zombie.setHeadRotation(170.0f)
        HeadRotationS2CP(session.packet { writeVarInt(1); writeByte(-120) }).handle(session)
        for (expected in floatArrayOf(177.08333f, 184.16667f, 191.25f)) {
            zombie.tickHeadLerp()
            assertEquals(zombie.physics.headYaw, expected, 1.0E-4f)
        }
    }

    fun `mob body control`() {
        val session = createSession()
        val zombie = spawn<Mob>(session, "zombie", Vec3d(0.0, 64.0, 0.0), EntityRotation(90.0f, 0.0f))
        zombie.physics.storeOld()
        repeat(12) { zombie.turnBody(0.0f) }
        assertEquals(zombie.stableTime, 12)

        zombie.forceTeleport(Vec3d(0.01, 64.0, 0.0))
        zombie.turnBody(0.0f)
        assertEquals(zombie.bodyYaw, 90.0f)
        assertEquals(zombie.physics.headYaw, 15.0f)
        assertEquals(zombie.stableTime, 0)

        zombie.physics.storeOld()
        zombie.setHeadRotation(180.0f)
        val body = FloatArray(21)
        val stable = IntArray(21)
        for (i in 0 until 21) {
            zombie.turnBody(0.0f)
            body[i] = zombie.bodyYaw
            stable[i] = zombie.stableTime
        }
        assertEquals(stable.take(12), (0..11).toList())
        for (i in 0..10) assertEquals(body[i], 105.0f)
        assertEquals(body[11], 112.5f)
        assertEquals(body[15], 142.5f)
        assertEquals(body[20], 180.0f)
    }

    fun `ai step of an interpolating zombie`() {
        val session = createSession()
        val zombie = spawn<LivingEntity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        zombie.moveOrInterpolate(InterpolationPath.linear(Vec3d(5.0, 64.0, 0.0)), null, null)
        zombie.physics.velocity.put(Vec3d(0.002, -0.0029, 0.5))
        zombie.aiStep()
        assertEquals(zombie.physics.velocity.unsafe, Vec3d(0.0, 0.0, 0.5))
    }

    fun `ai step of an idle zombie`() {
        val session = createSession()
        val zombie = spawn<LivingEntity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        zombie.physics.velocity.put(Vec3d(0.0031, 0.1, 0.0))
        zombie.aiStep()
        val velocity = zombie.physics.velocity
        assertEquals(velocity.x, 0.003038, 1.0E-15)
        assertEquals(velocity.y, 0.098, 1.0E-15)
        assertEquals(velocity.z, 0.0)
        zombie.aiStep()
        assertEquals(velocity.x, 0.0)
        assertEquals(velocity.y, 0.09604, 1.0E-15)
        assertEquals(velocity.z, 0.0)
    }

    fun `ai step zeroing of the local player`() {
        val session = createSession()
        val physics = session.player.physics as LivingEntityPhysics<*>
        physics.velocity.put(Vec3d(0.002, 0.002, 0.002))
        physics.drag()
        physics.zero()
        assertEquals(physics.velocity.unsafe, Vec3d(0.0, 0.0, 0.0))
    }

    fun `ai step of a remote player`() {
        val session = createSession()
        val player = remotePlayer(session)
        player.physics.velocity.put(Vec3d(0.001, 0.001, 0.0))
        player.aiStep()
        assertEquals(player.physics.velocity.unsafe, Vec3d(0.001, 0.001, 0.0))
    }

    fun `goat head setter clamps, lerp does not`() {
        val session = createSession()
        val goat = spawn<LivingEntity>(session, "goat")
        goat.setHeadYaw(40.0f)
        assertEquals(goat.physics.headYaw, 15.0f)
        goat.setHeadRotation(0.0f)
        goat.lerpHeadTo(90.0f)
        goat.tickHeadLerp()
        assertEquals(goat.physics.headYaw, 30.0f)
    }

    fun `display with negative teleport duration`() {
        val session = createSession()
        val display = spawn<Entity>(session, "block_display", Vec3d(0.0, 64.0, 0.0), id = 1)
        display.set(DisplayEntity.POSITION_ROTATION_DURATION, -1)
        assertEquals(display.interpolator!!.steps, -1)
        RelativeMoveS2CP(session.packet { writeVarInt(1); writeVarInt(0); delta(4096, 0, 0) }).handle(session)
        display.interpolator!!.tick(1.0f)
        display.assertPosition(0.0, 64.0, 0.0)
        assertFalse(display.interpolator!!.interpolating)
        assertEquals(display.positionBase, Vec3d(1.0, 64.0, 0.0))
    }

    fun `frame before the first tick`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie")
        zombie.forceTeleport(Vec3d(5.0, 64.0, 5.0))
        assertEquals(zombie.physics.oldPosition, Vec3d.EMPTY)
        zombie.renderInfo.sync()
        session.ticker.timer.withResidual(0.3f) { zombie.renderInfo.draw() }
        assertEquals(zombie.physics.oldPosition, Vec3d(5.0, 64.0, 5.0))
        assertEquals(zombie.renderInfo.position, Vec3d(5.0, 64.0, 5.0))
    }

    private fun frame(entity: Entity): Double {
        entity.age = 1
        entity.forceTeleport(Vec3d(1.0, 64.0, 0.0))
        entity.renderInfo.sync()
        entity.renderInfo.draw()
        return entity.renderInfo.position.x
    }

    fun `a packet move without a handler is drawn before the next tick`() {
        val session = createSession()
        for (name in listOf("item", "arrow", "tnt", "falling_block")) {
            val entity = spawn<Entity>(session, name, Vec3d(0.0, 64.0, 0.0))
            assertNull(entity.interpolator, name)
            entity.age = 1
            entity.renderInfo.sync()
            entity.moveOrInterpolate(InterpolationPath.linear(Vec3d(1.0, 64.0, 0.0)), 40.0f, 20.0f)
            session.ticker.timer.withResidual(0.25f) { entity.renderInfo.draw() }
            assertEquals(entity.renderInfo.position, Vec3d(0.25, 64.0, 0.0), name)
            assertEquals(entity.renderInfo.rotation, EntityRotation(10.0f, 5.0f), name)
        }
    }

    fun `frame of a frozen entity`() {
        val session = createSession()
        session.world.ticks.state(20.0f, true)
        session.world.ticks.tick()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        val player = remotePlayer(session, Vec3d(0.0, 64.0, 0.0))
        val timer = session.ticker.timer
        timer.withResidual(0.25f) {
            timer.frozen = true
            assertTrue(zombie.isFrozen)
            assertFalse(player.isFrozen)
            assertEquals(frame(zombie), 1.0)
            assertEquals(frame(player), 0.25, 1.0E-6)
        }
    }

    fun `freeze-entry frame of a frozen entity`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        val player = remotePlayer(session, Vec3d(0.0, 64.0, 0.0))
        val timer = session.ticker.timer
        timer.withResidual(0.25f) {
            session.world.ticks.state(20.0f, true)
            session.world.ticks.tick()
            assertTrue(zombie.isFrozen)
            assertFalse(timer.frozen)
            assertEquals(frame(zombie), 0.25, 1.0E-5)
            assertEquals(frame(player), 0.25, 1.0E-6)

            timer.frozen = true
            assertEquals(frame(zombie), 1.0)
            assertEquals(frame(player), 0.25, 1.0E-6)
        }
    }

    fun `entities share the frame partial tick`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT, Vec3d(0.0, 64.0, 0.0))
        val player = remotePlayer(session, Vec3d(0.0, 64.0, 0.0))
        session.ticker.timer.withResidual(0.4f) {
            assertEquals(frame(boat), 0.4, 1.0E-6)
            assertEquals(frame(player), 0.4, 1.0E-6)
        }
    }

    fun `paused frames keep the paused residual`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        zombie.age = 1
        zombie.forceTeleport(Vec3d(1.0, 64.0, 0.0))
        zombie.renderInfo.sync()
        val timer = session.ticker.timer
        val previous = timer.paused
        try {
            timer.paused = true
            zombie.renderInfo.draw()
            assertEquals(zombie.renderInfo.position.x, timer.pausedResidual.toDouble(), 1.0E-6)
        } finally {
            timer.paused = previous
        }
    }

    fun `the rotate with minecart option reaches the local player`() {
        val player = createPlayer()
        val controls = player.session.profiles.controls
        try {
            controls.rotateWithMinecart = true
            assertTrue(player.rotateWithMinecart)
            controls.rotateWithMinecart = false
            assertFalse(player.rotateWithMinecart)
        } finally {
            controls.rotateWithMinecart = false
        }
    }

    fun `minecart view rotation`() {
        val session = createSession()
        session.features += minecraft("minecart_improvements")
        val player = session.player
        val cart = spawn<Minecart>(session, "minecart", Vec3d(0.0, 64.0, 0.0))
        cart.rotationOffset = 30.0f
        cart.use()
        assertEquals(cart.playerRotationOffset, 30.0f)
        assertTrue(player.attachment.mount(cart))
        cart.use()
        cart.rotationOffset = 40.0f
        player.rotateWithMinecart = true
        player.forceRotate(EntityRotation(100.0f, 0.0f))
        cart.positionPassenger(player)
        assertEquals(player.physics.rotation.yaw, 95.0f)
        assertEquals(cart.playerRotationOffset, 35.0f)
    }

    fun `classic minecart accumulates the rotation offset only`() {
        val session = createSession()
        val player = session.player
        val cart = spawn<Minecart>(session, "minecart", Vec3d(0.0, 64.0, 0.0), EntityRotation(10.0f, 0.0f))
        cart.moveOrInterpolate(InterpolationPath.linear(Vec3d(1.5, 64.0, 0.0)), 55.0f, 0.0f)
        cart.forceTick()
        cart.assertPosition(0.5, 64.0, 0.0)
        assertEquals(cart.physics.rotation.yaw, 25.0f)
        assertEquals(cart.rotationOffset, 15.0f)

        assertTrue(player.attachment.mount(cart))
        player.rotateWithMinecart = true
        player.forceRotate(EntityRotation(100.0f, 0.0f))
        cart.positionPassenger(player)
        assertEquals(player.physics.rotation.yaw, 100.0f)
    }

    fun `remote player motion impulse`() {
        val session = createSession()
        val player = remotePlayer(session, id = 1)
        AddEntityMotionS2CP(session.packet { writeVarInt(1); writeLpVec3(Vec3d(3.0, -3.0, 0.0)) }).handle(session)
        for (i in 1..3) {
            player.aiStep()
            assertEquals(player.physics.velocity.unsafe, Vec3d(i.toDouble(), -i.toDouble(), 0.0))
        }
    }

    fun `shulker teleport`() {
        val session = createSession()
        val shulker = spawn<Shulker>(session, "shulker", Vec3d(0.5, 64.0, 0.5))
        shulker.age = 5
        shulker.moveOrInterpolate(InterpolationPath.linear(Vec3d(2.3, 64.2, 0.1)), null, null)
        shulker.assertPosition(2.5, 64.0, 0.5)
        assertEquals(shulker.teleportInterp, 6)
        assertVector(shulker.renderOffset(0.0f), -2.0, 0.0, 0.0)
        repeat(3) { shulker.tick() }
        assertVector(shulker.renderOffset(0.0f), -0.5, 0.0, 0.0)
        repeat(3) { shulker.tick() }
        assertNull(shulker.renderOffset(0.0f))
    }

    fun `shulker ignores velocity`() {
        val session = createSession()
        val shulker = spawn<Shulker>(session, "shulker", Vec3d(0.5, 64.0, 0.5))
        shulker.setVelocityFromPacket(Vec3d(1.0, 1.0, 1.0))
        assertEquals(shulker.physics.velocity.unsafe, Vec3d.EMPTY)
    }

    fun `teleport beyond 64 blocks snaps`() {
        val session = createSession()
        val boat = teleportTarget(session)
        session.teleport(1, Vec3d(100.0, 0.0, 0.0))
        assertFalse(boat.interpolator!!.interpolating)
        boat.assertPosition(110.0, 64.0, 0.0)
        assertEquals(boat.physics.rotation, EntityRotation(180.0f, 0.0f))
        assertEquals(boat.physics.velocity.unsafe, Vec3d(-1.0, 0.2, 0.0))
        assertEquals(boat.physics.oldPosition, Vec3d(109.5, 64.0, 0.0))
        assertEquals(boat.physics.oldRotation, EntityRotation(170.0f, 0.0f))
    }

    private fun PlaySession.snapTeleport(id: Int, position: Vec3d, yaw: Float, pitch: Float) {
        TeleportS2CP(packet {
            writeVarInt(id)
            writeVec3d(position)
            writeVec3d(Vec3d.EMPTY)
            writeFloat(yaw)
            writeFloat(pitch)
            writeInt(0)
            writeBoolean(false)
        }).handle(this)
    }

    fun `a snapped teleport leaves an indirectly riding local player at its place`() {
        val session = createSession()
        val player = session.player
        val cart = spawn<Entity>(session, "minecart", Vec3d(10.0, 64.0, 0.0), id = 1)
        val zombie = spawn<Entity>(session, "zombie", Vec3d(10.0, 64.0, 0.0), id = 2)
        assertTrue(zombie.attachment.mount(cart))
        assertTrue(player.attachment.mount(zombie))
        val place = player.physics.position
        player.physics.setOld(Vec3d(9.0, 64.0, 0.0), player.physics.rotation)
        session.snapTeleport(1, Vec3d(200.0, 64.0, 0.0), 0.0f, 0.0f)
        assertEquals(player.physics.position, place)
        assertEquals(player.physics.oldPosition, place)
        zombie.assertPosition(10.0, 64.0, 0.0)
    }

    fun `a snapped teleport keeps the rotation and stores a non-finite previous one`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0), EntityRotation(30.0f, 10.0f), id = 3)
        zombie.physics.oldRotation = EntityRotation(20.0f, 5.0f)
        session.snapTeleport(3, Vec3d(200.0, 64.0, 0.0), Float.POSITIVE_INFINITY, Float.NaN)
        zombie.assertPosition(200.0, 64.0, 0.0)
        assertEquals(zombie.physics.oldPosition, Vec3d(200.0, 64.0, 0.0))
        assertEquals(zombie.physics.rotation, EntityRotation(30.0f, 10.0f))
        assertEquals(zombie.physics.oldRotation, EntityRotation(Float.POSITIVE_INFINITY, Float.NaN))
    }

    fun `a snapped teleport takes the previous rotation unchecked`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0), EntityRotation(30.0f, 10.0f), id = 3)
        zombie.physics.oldRotation = EntityRotation(20.0f, 5.0f)

        session.snapTeleport(3, Vec3d(200.0, 64.0, 0.0), 50.0f, Float.NaN)
        assertEquals(zombie.physics.rotation, EntityRotation(50.0f, 10.0f))
        assertEquals(zombie.physics.oldRotation, EntityRotation(50.0f, Float.NaN))

        session.snapTeleport(3, Vec3d(400.0, 64.0, 0.0), Float.NEGATIVE_INFINITY, -40.0f)
        assertEquals(zombie.physics.rotation, EntityRotation(50.0f, -40.0f))
        assertEquals(zombie.physics.oldRotation, EntityRotation(Float.NEGATIVE_INFINITY, -40.0f))

        session.snapTeleport(3, Vec3d(600.0, 64.0, 0.0), Float.NaN, Float.NaN)
        assertEquals(zombie.physics.rotation, EntityRotation(50.0f, -40.0f))
        assertEquals(zombie.physics.oldRotation, EntityRotation(Float.NaN, Float.NaN))

        // the teleport clamps pitch to [-90, 90] first, so an infinite pitch arrives finite
        session.snapTeleport(3, Vec3d(800.0, 64.0, 0.0), Float.NaN, Float.POSITIVE_INFINITY)
        assertEquals(zombie.physics.rotation, EntityRotation(50.0f, 90.0f))
        assertEquals(zombie.physics.oldRotation, EntityRotation(Float.NaN, 90.0f))
    }

    fun `old rotation writes ignore non-finite components, a teleport stores them`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0), EntityRotation(30.0f, 10.0f), id = 3)
        val physics = zombie.physics
        physics.oldRotation = EntityRotation(20.0f, 5.0f)
        physics.oldRotation = EntityRotation(Float.NaN, 7.0f)
        assertEquals(physics.oldRotation, EntityRotation(20.0f, 7.0f))
        physics.oldRotation = EntityRotation(25.0f, Float.NEGATIVE_INFINITY)
        assertEquals(physics.oldRotation, EntityRotation(25.0f, 7.0f))
        physics.setOld(Vec3d(1.0, 64.0, 0.0), EntityRotation(Float.POSITIVE_INFINITY, Float.NaN))
        assertEquals(physics.oldPosition, Vec3d(1.0, 64.0, 0.0))
        assertEquals(physics.oldRotation, EntityRotation(Float.POSITIVE_INFINITY, Float.NaN))
    }

    fun `a rider is drawn between its previous and its final seat`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT, Vec3d(0.0, 64.0, 0.0))
        val rider = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        assertTrue(rider.attachment.mount(boat))
        rider.tickRiding()
        val seat = rider.physics.position
        boat.forceTeleport(Vec3d(1.0, 64.0, 0.0))
        rider.tickRiding()
        assertEquals(rider.physics.position, seat + Vec3d(1.0, 0.0, 0.0))
        assertEquals(rider.renderInfo.previousPosition, seat)
        assertEquals(rider.renderInfo.currentPosition, rider.physics.position)
        session.ticker.timer.withResidual(0.5f) { rider.renderInfo.draw() }
        assertEquals(rider.renderInfo.position, seat + Vec3d(0.5, 0.0, 0.0))
    }

    fun `teleport within 64 blocks interpolates`() {
        val session = createSession()
        val boat = teleportTarget(session)
        session.teleport(1, Vec3d(5.0, 0.0, 0.0))
        val handler = boat.interpolator!!
        assertTrue(handler.interpolating)
        assertEquals(handler.targetPosition, Vec3d(15.0, 64.0, 0.0))
        assertEquals(handler.targetYaw, 180.0f)
        assertEquals(handler.targetPitch, 0.0f)
        assertEquals(boat.physics.velocity.unsafe, Vec3d(-1.0, 0.2, 0.0))
        boat.assertPosition(10.0, 64.0, 0.0)
        assertEquals(boat.physics.oldPosition, Vec3d(9.5, 64.0, 0.0))
        assertEquals(boat.physics.oldRotation, EntityRotation(80.0f, 0.0f))
    }

    fun `teleport of the removed vehicle moves the local player`() {
        val session = createSession()
        val player = session.player
        val boat = spawn<Entity>(session, BOAT, Vec3d(10.0, 64.0, 0.0), id = 1)
        assertTrue(player.attachment.mount(boat))
        session.world.entities.formerVehicle = 1
        session.world.entities.remove(boat)
        assertNull(player.attachment.vehicle)
        player.forceTeleport(Vec3d(10.0, 64.0, 0.0))
        TeleportS2CP(session.packet {
            writeVarInt(1)
            writeVec3d(Vec3d(20.0, 70.0, 5.0))
            writeVec3d(Vec3d.EMPTY)
            writeFloat(0.0f)
            writeFloat(0.0f)
            writeInt(0)
            writeBoolean(false)
        }).handle(session)
        player.assertPosition(20.0, 70.0, 5.0)
    }

    fun `former vehicle teleport uses movement rotation arithmetic for relative velocity`() {
        val session = createSession()
        val player = session.player
        val boat = spawn<Entity>(session, BOAT, Vec3d(10.0, 64.0, 0.0), id = 1)
        assertTrue(player.attachment.mount(boat))
        session.world.entities.formerVehicle = 1
        session.world.entities.remove(boat)
        assertNull(player.attachment.vehicle)
        player.forceTeleport(Vec3d(1.0, 64.0, 2.0))
        player.forceRotate(EntityRotation(0.0f, 0.0f))
        player.physics.resetOldRotation()
        player.physics.velocity.put(Vec3d(0.0, 0.0, 1.0E12))
        val flags = PositionRotationS2CP.RELATIVE_YAW or PositionRotationS2CP.RELATIVE_VELOCITY_X or PositionRotationS2CP.ROTATE_VELOCITY
        TeleportS2CP(session.packet {
            writeVarInt(1)
            writeVec3d(Vec3d(20.0, 70.0, 5.0))
            writeVec3d(Vec3d(2.0, 0.0, 0.0))
            writeFloat(180.0f)
            writeFloat(0.0f)
            writeInt(flags)
            writeBoolean(false)
        }).handle(session)
        val rotated = PositionRotationS2CP.rotate(Vec3d(0.0, 0.0, 1.0E12), EntityRotation(0.0f, 0.0f), EntityRotation(180.0f, 0.0f))
        assertEquals(player.physics.rotation, EntityRotation(180.0f, 0.0f))
        assertEquals(player.physics.velocity.unsafe, Vec3d(rotated.x + 2.0, 0.0, 0.0))
        player.assertPosition(20.0, 70.0, 5.0)
    }

    fun `vehicle move snaps above the threshold`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT, Vec3d(10.0, 64.0, 10.0), id = 7)
        assertTrue(session.player.attachment.mount(boat))
        assertTrue(boat.isLocallyAuthoritative)

        session.moveVehicle(Vec3d(10.000005, 64.0, 10.0), 0.0f)
        boat.assertPosition(10.0, 64.0, 10.0)
        assertEquals(session.assertPacket(MoveVehicleC2SP::class.java).position, Vec3d(10.0, 64.0, 10.0))

        session.moveVehicle(Vec3d(10.00002, 64.0, 10.0), 45.0f)
        boat.assertPosition(10.00002, 64.0, 10.0)
        assertEquals(boat.physics.rotation.yaw, 45.0f)
        val reply = session.assertPacket(MoveVehicleC2SP::class.java)
        assertEquals(reply.position, Vec3d(10.00002, 64.0, 10.0))
        assertEquals(reply.rotation.yaw, 45.0f)
    }

    fun `vehicle move without an authoritative vehicle is ignored`() {
        val session = createSession()
        session.moveVehicle(Vec3d(1.0, 2.0, 3.0), 0.0f)
        session.assertNoPacket()
    }

    fun `authoritative vehicle only updates the delta base`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT, Vec3d(10.0, 64.0, 10.0), id = 7)
        assertTrue(session.player.attachment.mount(boat))
        RelativeMoveS2CP(session.packet { writeVarInt(7); writeVarInt(0); delta(4096, 0, 0) }).handle(session)
        assertEquals(boat.positionBase, Vec3d(11.0, 64.0, 10.0))
        boat.assertPosition(10.0, 64.0, 10.0)
        assertFalse(boat.interpolator!!.interpolating)
    }

    fun `boat riders`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT, Vec3d(10.0, 64.0, 20.0), EntityRotation(90.0f, 0.0f), 7)
        val player = remotePlayer(session, id = 1)
        val cow = spawn<LivingEntity>(session, "cow", id = 42)
        session.passengers(7, 1, 42)
        assertEquals(boat.attachment.passengers.toList(), listOf(player, cow))
        boat.positionPassenger(player)
        boat.positionPassenger(cow)
        player.assertPosition(9.799999997019768, 63.5875, 20.0)
        cow.assertPosition(10.400000035762787, 64.1875, 20.0)
        assertEquals(cow.bodyYaw, 180.0f)
    }

    fun `minecart riders`() {
        val session = createSession()
        val player = remotePlayer(session)
        val villager = spawn<Entity>(session, "villager")
        for (rider in listOf(player, villager)) {
            val cart = spawn<Entity>(session, "minecart", Vec3d(0.0, 64.0, 0.0))
            assertTrue(rider.attachment.mount(cart))
            cart.positionPassenger(rider)
        }
        player.assertPosition(0.0, 63.5875, 0.0)
        villager.assertPosition(0.0, 64.0, 0.0)
    }

    fun `rearing horse rider`() {
        val session = createSession()
        val horse = spawn<AbstractHorse>(session, "horse", Vec3d(0.0, 64.0, 0.0))
        val player = remotePlayer(session)
        horse.oldStand = 1.0f
        assertTrue(player.attachment.mount(horse))
        horse.positionPassenger(player)
        player.assertPosition(0.0, 64.99375002384186, -0.7, 1.0E-12)
    }

    fun `spider riders`() {
        val session = createSession()
        val y = doubleArrayOf(64.064999997615814208984375, 64.57749998569488525390625)
        for (baby in listOf(false, true)) {
            val spider = spawn<Entity>(session, "spider", Vec3d(0.0, 64.0, 0.0))
            val zombie = spawn<Zombie>(session, "zombie")
            if (baby) zombie.set(Zombie.IS_BABY_DATA, true)
            assertTrue(zombie.attachment.mount(spider))
            spider.positionPassenger(zombie)
            zombie.assertPosition(0.0, y[if (baby) 1 else 0], 0.0)
        }
    }

    fun `leash holder resolves lazily`() {
        val session = createSession()
        val mob = spawn<Mob>(session, "zombie", id = 10)
        val link = { holder: Int -> EntityAttachS2CP(session.packet { writeInt(10); writeInt(holder) }).handle(session) }
        link(25)
        assertNull(mob.attachment.leashHolder)
        assertEquals(mob.attachment.leashHolderId, 25)
        val holder = spawn<Entity>(session, "zombie", id = 25)
        assertSame(mob.attachment.leashHolder, holder)
        assertEquals(mob.attachment.leashHolderId, 0)
        link(0)
        assertNull(mob.attachment.leashHolder)
    }

    fun `only mobs and boats take a leash link`() {
        val session = createSession()
        val stand = spawn<Entity>(session, "armor_stand", id = 10)
        val boat = spawn<Entity>(session, BOAT, id = 11)
        spawn<Entity>(session, "zombie", id = 25)
        for (id in 10..11) EntityAttachS2CP(session.packet { writeInt(id); writeInt(25) }).handle(session)
        assertNull(stand.attachment.leashHolder)
        assertEquals(stand.attachment.leashHolderId, 0)
        assertEquals(boat.attachment.leashHolder, session.world.entities[25])
    }

    private fun PlaySession.spawnPacket(name: String, id: Int, position: Vec3d = Vec3d.EMPTY, data: Int = 0, uuid: UUID = UUID.randomUUID()) = EntityObjectSpawnS2CP(packet {
        writeVarInt(id)
        writeUUID(uuid)
        writeVarInt(registries.entityType.getId(registries.entityType[minecraft(name)]!!))
        writeVec3d(position)
        writeLpVec3(Vec3d.EMPTY)
        writeByte(32); writeByte(64); writeByte(0)
        writeVarInt(data)
    })

    private fun PlaySession.playerInfo(uuid: UUID) = TabListS2CP(packet {
        writeByte(1)
        writeVarInt(1)
        writeUUID(uuid)
        writeString("Angler")
        writeVarInt(0)
    })

    fun `player spawn sees the preceding player info update`() {
        val session = createSession()
        val uuid = UUID.randomUUID()
        val info = session.playerInfo(uuid)
        val spawn = session.spawnPacket("player", 1, uuid = uuid)
        info.handle(session)
        spawn.handle(session)
        val player = session.world.entities[1] as? RemotePlayerEntity
        assertEquals(player?.additional?.name, "Angler")
        assertEquals(session.social.seen[uuid], "Angler")
    }

    fun `projectile spawn sees the preceding owner spawn`() {
        val session = createSession()
        val owner = session.spawnPacket("skeleton", 1)
        val arrow = session.spawnPacket("arrow", 2, data = 1)
        owner.handle(session)
        arrow.handle(session)
        assertSame((session.world.entities[2] as Projectile).owner, session.world.entities[1]!!)
    }

    fun `fishing bobber spawn sees the preceding owner spawn`() {
        val session = createSession()
        val uuid = UUID.randomUUID()
        session.playerInfo(uuid).handle(session)
        val owner = session.spawnPacket("player", 1, uuid = uuid)
        val bobber = session.spawnPacket("fishing_bobber", 2, data = 1)
        owner.handle(session)
        bobber.handle(session)
        val player = session.world.entities[1] as PlayerEntity
        val fishing = session.world.entities[2] as? FishingBobber
        assertSame(fishing?.owner, player)
        assertSame(player.fishing, fishing)

        session.spawnPacket("fishing_bobber", 3, data = 2).handle(session)
        assertNull(session.world.entities[3])
    }

    fun `fishing bobber without a player owner logs an error`() {
        val session = createSession()
        val packet = session.spawnPacket("fishing_bobber", 3, data = 2)
        val type = LogMessageType.NETWORK_IN
        val colors = type.colorMap
        val thread = Thread.currentThread()
        val logged = mutableListOf<LogLevels>()
        type::colorMap.forceSet(object : Map<LogLevels, RGBAColor> by colors {
            override fun get(key: LogLevels): RGBAColor? {
                if (Thread.currentThread() === thread) logged += key
                return colors[key]
            }
        })
        try {
            packet.handle(session)
        } finally {
            type::colorMap.forceSet(colors)
        }
        assertEquals(logged, listOf(LogLevels.ERROR))
        assertNull(session.world.entities[3])
    }

    fun `item frame spawn turns to its facing`() {
        val session = createSession()
        for ((data, yaw, pitch) in listOf(Triple(0, 0.0f, 90.0f), Triple(1, 0.0f, -90.0f), Triple(2, 180.0f, 0.0f), Triple(3, 0.0f, 0.0f), Triple(4, 90.0f, 0.0f), Triple(-5, 270.0f, 0.0f))) {
            session.spawnPacket("item_frame", 1, Vec3d(3.2, 64.7, -1.4), data).handle(session)
            val frame = session.world.entities[1]!!
            assertEquals(frame.physics.rotation, EntityRotation(yaw, pitch))
            assertEquals(frame.physics.oldRotation, EntityRotation(yaw, pitch))
            assertEquals(frame.physics.oldPosition, frame.physics.position)
        }
    }

    fun `falling block records its start block`() {
        val session = createSession()
        val sand = session.registries.block[minecraft("sand")]!!.states.default
        session.spawnPacket("falling_block", 1, Vec3d(3.5, 64.0, -1.5), session.registries.blockState.getId(sand)).handle(session)
        val block = session.world.entities[1] as FallingBlockEntity
        assertEquals(block.spawnPosition, BlockPosition(3, 64, -2))
    }

    fun `baby piglins stack on a hoglin`() {
        val session = createSession()
        val hoglin = spawn<Entity>(session, "hoglin", id = 1)
        val piglins = (2..4).map { id -> spawn<Piglin>(session, "piglin", id = id).also { it.set(Piglin.IS_BABY_DATA, true) } }
        session.passengers(1, 2, 2, 3, 4)
        assertSame(piglins[0].attachment.vehicle, hoglin)
        assertSame(piglins[1].attachment.vehicle, piglins[0])
        assertSame(piglins[2].attachment.vehicle, piglins[1])
        assertEquals(hoglin.attachment.passengers.toList(), listOf<Entity>(piglins[0]))
    }

    fun `baby piglin rides the first rider of a hoglin`() {
        val session = createSession()
        val hoglin = spawn<Entity>(session, "hoglin", id = 1)
        val piglin = spawn<Piglin>(session, "piglin", id = 2).also { it.set(Piglin.IS_BABY_DATA, true) }
        val zombie = spawn<Entity>(session, "zombie", id = 5)
        session.passengers(1, 5, 2)
        assertSame(zombie.attachment.vehicle, hoglin)
        assertSame(piglin.attachment.vehicle, zombie)
    }

    fun `local player listed twice boards once`() {
        val session = createSession()
        val player = session.player
        session.world.entities.add(1, null, player)
        val boat = spawn<Entity>(session, BOAT, rotation = EntityRotation(90.0f, 0.0f), id = 7)
        if (session.registries.messageType[DefaultMessageTypes.GAME] == null) session.registries.messageType.add(2, ChatMessageType(DefaultMessageTypes.GAME, TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.HOTBAR))
        var shown = 0
        session.events.listen<ChatMessageEvent> { shown++ }
        session.passengers(7, 1, 1)
        assertSame(player.attachment.vehicle, boat)
        assertEquals(boat.attachment.passengers.toList(), listOf<Entity>(player))
        assertEquals(player.physics.rotation.yaw, 90.0f)
        assertEquals(shown, 2)
    }

    fun `a refused mount of the local player still clears the former vehicle and shows the overlay`() {
        val session = createSession()
        val player = session.player
        session.world.entities.add(1, null, player)
        spawn<Entity>(session, "marker", id = 7)
        session.world.entities.formerVehicle = 3
        if (session.registries.messageType[DefaultMessageTypes.GAME] == null) session.registries.messageType.add(2, ChatMessageType(DefaultMessageTypes.GAME, TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.HOTBAR))
        var shown = 0
        session.events.listen<ChatMessageEvent> { shown++ }
        session.passengers(7, 1)
        assertNull(player.attachment.vehicle)
        assertNull(session.world.entities.formerVehicle)
        assertEquals(shown, 1)
    }

    fun `a mob with ai is authoritative through an authoritative mob rider`() {
        val session = createSession(1)
        val chicken = spawn<Mob>(session, "chicken", Vec3d(0.0, 64.0, 0.0))
        val horse = spawn<AbstractHorse>(session, "horse", Vec3d(0.0, 64.0, 0.0))
        horse.equipment[EquipmentSlots.SADDLE] = ItemStack(session.registries.item[minecraft("saddle")]!!)
        assertTrue(horse.attachment.mount(chicken))
        assertFalse(chicken.isLocallyAuthoritative)
        assertTrue(session.player.attachment.mount(horse))
        assertTrue(horse.isLocallyAuthoritative)
        assertSame(chicken.controllingPassenger, horse)
        assertTrue(chicken.isLocallyAuthoritative)
        chicken.physics().travel(MovementInput())
        assertEquals(chicken.physics.velocity.y, -0.0784, 1.0E-6)
    }

    fun `a dying vehicle stays authoritative and resolves its own known movement`() {
        val session = createSession()
        val horse = spawn<AbstractHorse>(session, "horse", Vec3d(0.0, 64.0, 0.0))
        horse.equipment[EquipmentSlots.SADDLE] = ItemStack(session.registries.item[minecraft("saddle")]!!)
        assertTrue(session.player.attachment.mount(horse))
        horse.physics.velocity.put(Vec3d(0.0, 0.0, 1.0))
        session.player.physics.velocity.put(Vec3d(1.0, 0.0, 0.0))
        assertEquals(horse.knownMovement, Vec3d(1.0, 0.0, 0.0))
        horse.data[LivingEntity::class.java.getDeclaredField("HEALTH_DATA").apply { isAccessible = true }.get(null) as EntityDataField] = 0.0f
        assertTrue(horse.isLocallyAuthoritative)
        assertEquals(horse.knownMovement, Vec3d(0.0, 0.0, 1.0))
    }

    fun `skeletons and drowned copy the body yaw of a vehicle they control only`() {
        val session = createSession()
        for ((index, name) in listOf("skeleton", "drowned").withIndex()) {
            val id = 10 * index + 1
            val spider = spawn<LivingEntity>(session, "spider", Vec3d(0.0, 64.0, 0.0), id = id)
            spawn<Entity>(session, "zombie", id = id + 1)
            val rider = spawn<LivingEntity>(session, name, id = id + 2)
            spider.bodyYaw = 40.0f
            session.passengers(id, id + 1, id + 2)
            rider.tickRiding()
            assertNotEquals(rider.bodyYaw, 40.0f, name)
            session.passengers(id, id + 2)
            rider.tickRiding()
            assertEquals(rider.bodyYaw, 40.0f, name)
        }
    }

    fun `rendered yaw takes the shortest arc`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT, Vec3d(0.0, 64.0, 0.0))
        boat.age = 1
        for ((old, yaw, expected) in listOf(Triple(0.0f, 180.0f, -90.0f), Triple(-300.0f, 300.0f, -360.0f))) {
            boat.physics.setOld(boat.physics.position, EntityRotation(old, 0.0f))
            boat.forceRotate(EntityRotation(yaw, 0.0f))
            boat.renderInfo.sync()
            session.ticker.timer.withResidual(0.5f) { boat.renderInfo.draw() }
            assertEquals(boat.renderInfo.rotation.yaw, expected)
        }
    }

    fun `body and head yaw setters of armor stands, silverfish and endermites`() {
        val session = createSession()
        val chicken = spawn<LivingEntity>(session, "chicken", Vec3d(0.0, 64.0, 0.0))
        chicken.bodyYaw = 40.0f
        val stand = spawn<LivingEntity>(session, "armor_stand")
        assertTrue(stand.attachment.mount(chicken))
        chicken.positionPassenger(stand)
        assertEquals(listOf(stand.oldBodyYaw, stand.bodyYaw, stand.oldHeadYaw, stand.physics.headYaw), List(4) { 40.0f })
        stand.setHeadYaw(-20.0f)
        assertEquals(listOf(stand.oldBodyYaw, stand.bodyYaw, stand.oldHeadYaw, stand.physics.headYaw), List(4) { -20.0f })
        stand.attachment.dismount()

        for (name in listOf("silverfish", "endermite", "zombie")) {
            val rider = spawn<LivingEntity>(session, name)
            assertTrue(rider.attachment.mount(chicken))
            chicken.positionPassenger(rider)
            assertEquals(rider.bodyYaw, 40.0f)
            assertEquals(rider.physics.rotation.yaw, if (name == "zombie") 0.0f else 40.0f, name)
            rider.attachment.dismount()
        }
    }

    fun `a push shifts the interpolation target`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        zombie.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 64.0, 0.0)), 0.0f, 0.0f)
        zombie.physics.move(Vec3d(0.0, 0.0, 0.002), pushed = true)
        assertEquals(zombie.interpolator!!.targetPosition, Vec3d(3.0, 64.0, 0.002))
        assertEquals(zombie.interpolator!!.lastPosition, Vec3d(0.0, 64.0, 0.002))
    }

    fun `a fishing bobber feeds its own move to the interpolator`() {
        val session = createSession()
        val owner = remotePlayer(session, Vec3d(0.0, 64.0, 0.0))
        val bobber = spawn<FishingBobber>(session, "fishing_bobber", Vec3d(5.0, 64.0, 0.0))
        bobber.owner = owner
        bobber.moveOrInterpolate(InterpolationPath.linear(Vec3d(6.0, 64.0, 0.0)), 0.0f, 0.0f)
        val start = bobber.physics.position
        bobber.tick()
        assertNotEquals(bobber.physics.position, start)
        assertEquals(bobber.interpolator!!.targetPosition, Vec3d(6.0, 64.0, 0.0) + (bobber.physics.position - start))
    }

    fun `set passengers ejects the previous riders`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT, id = 7)
        val first = spawn<Entity>(session, "zombie", id = 1)
        val second = spawn<Entity>(session, "zombie", id = 2)
        session.passengers(7, 1)
        session.passengers(7, 2)
        assertNull(first.attachment.vehicle)
        assertEquals(first.attachment.boardingCooldown, 60)
        assertEquals(boat.attachment.passengers.toList(), listOf(second))
    }

    /** entity/interpolation-tracking 19a to 19c and 35: nothing is kept for an unknown vehicle; the packet sent again after its spawn seats the rider. */
    fun `passengers before the vehicle spawn are ignored and the packet sent again seats the rider`() {
        val session = createSession()
        val rider = spawn<LivingEntity>(session, "zombie", Vec3d(3.0, 70.0, 3.0), id = 2)
        session.passengers(7, 2)
        assertNull(rider.attachment.vehicle)
        val boat = spawn<Entity>(session, BOAT, Vec3d(10.0, 64.0, 20.0), id = 7)
        assertNull(rider.attachment.vehicle)
        assertTrue(boat.attachment.passengers.isEmpty())
        rider.assertPosition(3.0, 70.0, 3.0)

        session.passengers(7, 2)
        assertSame(rider.attachment.vehicle, boat)
        rider.tickRiding()
        rider.assertPosition(10.0, 64.0, 20.0, 1.0)

        val replacement = spawn<Entity>(session, BOAT, Vec3d(30.0, 64.0, 20.0), id = 7)
        assertNull(rider.attachment.vehicle)
        session.passengers(7, 2)
        assertSame(rider.attachment.vehicle, replacement)
        rider.tickRiding()
        rider.assertPosition(30.0, 64.0, 20.0, 1.0)
    }

    fun `same id replaces and removal unlinks`() {
        val session = createSession()
        val vehicle = spawn<Entity>(session, BOAT, id = 1)
        val rider = spawn<Entity>(session, "zombie", id = 2)
        assertTrue(rider.attachment.mount(vehicle))
        val replacement = spawn<Entity>(session, "zombie", id = 1)
        assertTrue(vehicle.removed)
        assertNull(rider.attachment.vehicle)
        assertSame(session.world.entities[1], replacement)

        assertTrue(rider.attachment.mount(replacement))
        session.world.entities.remove(rider)
        assertTrue(replacement.attachment.passengers.isEmpty())
        assertNull(session.world.entities[2])
    }

    fun `same id replaces the local player`() {
        val session = createSession()
        val player = session.player
        session.world.entities.add(1, player.uuid, player)
        val replacement = spawn<Entity>(session, "zombie", id = 1)
        assertTrue(player.removed)
        assertFalse(player in session.world.entities)
        assertSame(session.world.entities[1], replacement)
    }

    fun `tracked uuid keeps the newcomer out of the lookups`() {
        val session = createSession()
        val uuid = UUID.randomUUID()
        val first = spawn<Entity>(session, "zombie", id = 1, uuid = uuid)
        val second = spawn<Entity>(session, "zombie", id = 2, uuid = uuid)
        assertSame(session.world.entities[uuid], first)
        assertNull(session.world.entities[2])
        assertTrue(second in session.world.entities.entities)
    }

    fun `ticking needs a loaded chunk`() {
        val session = createSession(1)
        val near = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0))
        val far = spawn<Entity>(session, "zombie", Vec3d(1000.0, 64.0, 0.0))
        val player = remotePlayer(session, Vec3d(1000.0, 64.0, 0.0))
        assertTrue(near.isTicking)
        assertFalse(far.isTicking)
        assertTrue(player.isTicking)
    }

    fun `position sync interpolates ticking entities within 64 blocks`() {
        val session = createSession(1)
        val zombie = spawn<Entity>(session, "zombie", Vec3d(0.0, 64.0, 0.0), id = 1)
        val sync = { x: Double ->
            EntityPositionSyncS2CP(session.packet {
                writeVarInt(1)
                writeVarInt(0)
                writeVec3d(Vec3d(x, 64.0, 0.0))
                writeFloat(0.0f)
                writeFloat(0.0f)
                writeFloat(0.0f)
                writeBoolean(true)
            }).handle(session)
        }
        sync(1.0)
        assertTrue(zombie.interpolator!!.interpolating)
        zombie.assertPosition(0.0, 64.0, 0.0)
        assertEquals(zombie.positionBase, Vec3d(1.0, 64.0, 0.0))
        sync(100.0)
        zombie.assertPosition(100.0, 64.0, 0.0)
        assertEquals(zombie.physics.oldPosition, Vec3d(100.0, 64.0, 0.0))
    }

    @Test(expectedExceptions = [IllegalStateException::class])
    fun `position sync with an empty stepped path fails`() {
        val session = createSession()
        EntityPositionSyncS2CP(session.packet { writeVarInt(1); writeVarInt(1); writeVarInt(0) })
    }

    @Test(expectedExceptions = [IllegalStateException::class])
    fun `item collected by a non living entity fails`() {
        val session = createSession()
        spawn<Entity>(session, "item", id = 1)
        spawn<Entity>(session, BOAT, id = 2)
        EntityCollectS2CP(session.packet { writeVarInt(1); writeVarInt(2); writeVarInt(1) }).handle(session)
    }

    fun `non finite velocity is ignored`() {
        val session = createSession()
        val boat = spawn<Entity>(session, BOAT)
        boat.setVelocity(Vec3d(1.0, 2.0, 3.0))
        boat.setVelocity(Vec3d(Double.NaN, 0.0, 0.0))
        boat.setVelocity(Vec3d(0.0, Double.POSITIVE_INFINITY, 0.0))
        assertEquals(boat.physics.velocity.unsafe, Vec3d(1.0, 2.0, 3.0))

        val bullet = spawn<Entity>(session, "shulker_bullet")
        bullet.setVelocityFromPacket(Vec3d(1.0, 2.0, 3.0))
        bullet.setVelocityFromPacket(Vec3d(Double.NaN, 0.0, 0.0))
        assertEquals(bullet.physics.velocity.unsafe, Vec3d(1.0, 2.0, 3.0))
    }

    private companion object {
        const val BOAT = "oak_boat"
    }
}
