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
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.display.DisplayEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.camera.view.person.CameraPlacement
import org.libreblock.gui.rendering.camera.view.person.PersonView
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.VehicleInputC2SP
import org.libreblock.protocol.packets.s2c.play.entity.move.EntityPositionSyncS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.MoveVehicleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.RelativeMoveS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.TeleportS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Entities in a chunk that does not tick: they replay their last tick, and packets move them on. */
@Test(groups = ["entities"], dependsOnGroups = ["block"])
class StoppedEntitiesIT {

    /** Only chunk (0, 0) ticks. */
    private fun world(): PlaySession {
        val session = createSession(0)
        session.registries.parent = CreativeTestUtil.vanilla
        session.world.chunks.enableTicking(ChunkPosition(0, 0))
        return session
    }

    private fun PlaySession.entity(name: String, x: Double, id: Int = 100, age: Int = 5): Entity {
        val entity = registries.entityType[minecraft(name)]!!.build(this, Vec3d(x, 64.0, 0.5), EntityRotation.EMPTY, EntityData(this), null)!!
        entity.init()
        world.entities.add(id, null, entity)
        entity.age = age
        entity.renderInfo.reset()
        return entity
    }

    private fun PlaySession.rider(vehicle: Entity): LocalPlayerEntity {
        val player = spawn(x = vehicle.physics.position.x)
        world.entities.add(1, null, player)
        player.attachment.vehicle = vehicle
        vehicle.repositionPlayer()
        packets()
        return player
    }

    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    private fun PlaySession.sync(x: Double, yaw: Float = 0.0f) = EntityPositionSyncS2CP(buffer {
        writeVarInt(100)
        writeVarInt(0)
        writeVec3d(Vec3d(x, 64.0, 0.5))
        writeFloat(yaw)
        writeFloat(0.0f)
        writeFloat(0.0f)
        writeBoolean(false)
    }).handle(this)

    private fun PlaySession.relative(blocks: Int) = RelativeMoveS2CP(buffer {
        writeVarInt(100)
        writeVarInt(0)
        writeShort(blocks * 4096)
        writeShort(0)
        writeShort(0)
    }).handle(this)

    private fun PlaySession.teleport(x: Double, flags: Int = 0) = TeleportS2CP(buffer {
        writeVarInt(100)
        writeVec3d(Vec3d(x, 64.0, 0.5))
        writeVec3d(Vec3d.EMPTY)
        writeFloat(0.0f)
        writeFloat(0.0f)
        writeInt(flags)
        writeBoolean(false)
    }).handle(this)

    private fun PlaySession.moveVehicle(x: Double) = MoveVehicleS2CP(buffer {
        writeVec3d(Vec3d(x, 64.0, 0.5))
        writeFloat(0.0f)
        writeFloat(0.0f)
    }).handle(this)

    private fun PlaySession.tick() {
        world.entities.tick()
        player.physics().sendMovement()
    }

    private fun Entity.drawn(partial: Float): Double {
        var x = 0.0
        session.ticker.timer.withResidual(partial) {
            renderInfo.draw()
            x = renderInfo.position.x
        }
        return x
    }

    private fun Entity.previous(position: Vec3d) {
        physics.setOld(position, physics.rotation)
        renderInfo.sync()
    }

    private val Entity.x get() = physics.position.x

    fun `a stopped boat replays its last step`() {
        val session = world()
        val boat = session.entity("oak_boat", 16.2)
        boat.previous(Vec3d(15.8, 64.0, 0.5))
        repeat(2) {
            session.tick()
            assertEquals(boat.drawn(0.0f), 15.8, 1.0E-5)
            assertEquals(boat.drawn(0.5f), 16.0, 1.0E-5)
            assertEquals(boat.drawn(0.99f), 16.196, 1.0E-5)
        }
        assertEquals(boat.age, 5)
    }

    fun `turning shows at once while nothing ticks`() {
        val session = world()
        val boat = session.entity("oak_boat", 16.2)
        val player = session.rider(boat)
        val yaw = { CameraPlacement.rotation(0.3f, player.physics.oldRotation, player.physics.rotation).yaw }
        val head = player.physics.headYaw
        val before = yaw()
        PersonView.turn(player, 10.0 / 0.15, 0.0)
        assertEquals(yaw() - before, 10.0f, 1.0E-4f)
        assertEquals(player.physics.headYaw, head)
        assertEquals(player.bodyYaw, boat.physics.rotation.yaw)
        PersonView.turn(player, 100.0 / 0.15, 0.0)
        assertEquals(yaw(), 105.0f, 1.0E-4f)
        assertEquals(boat.physics.rotation.yaw, 0.0f)
    }

    fun `the hand drifts by a tenth of the turn`() {
        val session = world()
        val player = session.rider(session.entity("oak_boat", 16.2))
        PersonView.turn(player, 90.0 / 0.15, 0.0)
        val yaw = CameraPlacement.rotation(0.3f, player.physics.oldRotation, player.physics.rotation).yaw
        assertEquals(player.hands.swayYaw(yaw, 0.3f), 9.0f, 1.0E-4f)
        assertEquals(player.hands.swayPitch(0.0f, 0.3f), 0.0f)
    }

    fun `keys wait for the chunk, the rotation and the vehicle are sent every tick`() {
        val session = world()
        val boat = session.entity("oak_boat", 16.2)
        val player = session.rider(boat)
        val age = player.age
        player.pressed = PlayerMovementInput(forward = true)
        player.physics.forceSetRotation(EntityRotation(20.0f, 5.0f))
        repeat(3) {
            session.tick()
            val sent = session.packets()
            assertEquals(sent.map { it::class }, listOf(RotationC2SP::class, MoveVehicleC2SP::class))
            assertEquals((sent[0] as RotationC2SP).rotation, EntityRotation(20.0f, 5.0f))
            assertEquals((sent[1] as MoveVehicleC2SP).position.x, 16.2)
        }
        assertEquals(player.age, age)
        session.world.chunks.enableTicking(ChunkPosition(1, 0))
        session.tick()
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().size, 1)
        assertEquals(player.age, age + 1)
    }

    fun `a rider of a stopped minecart sends its rotation only`() {
        val session = world()
        val player = session.rider(session.entity("minecart", 16.2))
        player.isSprinting = true
        session.tick()
        assertEquals(session.packets().map { it::class }, listOf(RotationC2SP::class))
    }

    fun `the sprint command goes out for a vehicle of the client`() {
        val session = world()
        val player = session.rider(session.entity("oak_boat", 16.2))
        player.isSprinting = true
        repeat(2) { session.tick() }
        assertEquals(session.packets().filterIsInstance<EntityActionC2SP>().map { it.action }, listOf(EntityActionC2SP.EntityActions.START_SPRINTING))
    }

    fun `a sync carries cart and player on`() {
        val session = world()
        val cart = session.entity("minecart", 16.0)
        cart.previous(Vec3d(15.5, 64.0, 0.5))
        val player = session.rider(cart)
        session.sync(19.0)
        for (partial in floatArrayOf(0.0f, 0.5f, 0.99f)) {
            assertEquals(cart.drawn(partial), 19.0, 1.0E-9)
            session.ticker.timer.withResidual(partial) { player._draw() }
            assertEquals(player.renderInfo.position.x, 19.0, 1.0E-9)
        }
    }

    fun `a sync leaves a waiting interpolation and its player alone`() {
        val session = world()
        val cart = session.entity("minecart", 16.0)
        val player = session.rider(cart)
        session.relative(3)
        assertTrue(cart.interpolator!!.interpolating)
        assertEquals(cart.x, 16.0)
        session.sync(17.0)
        assertTrue(cart.interpolator!!.interpolating)
        assertEquals(cart.drawn(0.0f), 17.0)
        assertEquals(player.x, 16.0, 1.0E-9)
        session.world.chunks.enableTicking(ChunkPosition(1, 0))
        session.tick()
        // the target moved from 19 to 20 with the write, one of three steps done
        assertEquals(cart.x, 18.0, 1.0E-6)
        assertEquals(cart.physics.oldPosition.x, 17.0)
        assertEquals(player.x, cart.x, 1.0E-6)
    }

    fun `a player riding a passenger is not moved but stops replaying`() {
        val session = world()
        val cart = session.entity("minecart", 16.0)
        val pig = session.entity("pig", 16.0, id = 101)
        pig.attachment.vehicle = cart
        val player = session.rider(pig)
        player.physics.setOld(Vec3d(15.0, 64.0, 0.5), player.physics.rotation)
        val position = player.physics.position
        session.sync(19.0)
        assertEquals(player.physics.position, position)
        assertEquals(player.physics.oldPosition, position)
        assertEquals(pig.x, 16.0)
    }

    fun `a teleport of a stopped minecart waits within 64 blocks and is written beyond`() {
        val session = world()
        val cart = session.entity("minecart", 16.0)
        val player = session.rider(cart)
        session.teleport(20.0)
        assertTrue(cart.interpolator!!.interpolating)
        assertEquals(cart.x, 16.0)
        session.teleport(100.0)
        assertEquals(cart.x, 100.0)
        assertEquals(player.x, 100.0, 1.0E-9)
        assertEquals(player.physics.oldPosition.x, 100.0, 1.0E-9)
        assertEquals(session.packets(), emptyList<Any>())
    }

    fun `a teleport of the player's boat is written at once unless it is relative`() {
        val session = world()
        val boat = session.entity("oak_boat", 18.0)
        val player = session.rider(boat)
        session.teleport(20.0)
        assertEquals(boat.x, 20.0)
        assertEquals(player.x, 20.0, 1.0E-9)
        assertEquals(session.packets().filterIsInstance<MoveVehicleC2SP>().single().position.x, 20.0)
        session.teleport(2.0, flags = 0x01)
        assertTrue(boat.interpolator!!.interpolating)
        assertEquals(boat.x, 20.0)
        session.tick()
        assertEquals(session.packets().filterIsInstance<MoveVehicleC2SP>().single().position.x, 22.0)
    }

    fun `a vehicle correction is replayed and leaves the player behind`() {
        val session = world()
        val boat = session.entity("oak_boat", 26.0)
        val player = session.rider(boat)
        session.moveVehicle(28.0)
        assertEquals(session.packets().filterIsInstance<MoveVehicleC2SP>().single().position.x, 28.0)
        repeat(2) {
            session.tick()
            assertEquals(boat.drawn(0.0f), 26.0)
            assertEquals(boat.drawn(0.5f), 27.0, 1.0E-5)
        }
        assertEquals(player.x, 26.0, 1.0E-9)
        assertEquals(player.physics.oldPosition.x, 26.0, 1.0E-9)
    }

    fun `a relative move of a type without interpolation is replayed once the entity ticked`() {
        val session = world()
        val fresh = session.entity("item", 16.0, age = 0)
        session.relative(3)
        for (partial in floatArrayOf(0.0f, 0.5f, 0.99f)) assertEquals(fresh.drawn(partial), 19.0)

        session.world.entities.remove(fresh)
        val ticked = session.entity("item", 16.0, age = 1)
        session.relative(3)
        repeat(2) {
            assertEquals(ticked.drawn(0.0f), 16.0)
            assertEquals(ticked.drawn(0.5f), 17.5, 1.0E-5)
        }
    }

    private fun display(session: PlaySession, steps: Int) = session.entity("block_display", 16.0, age = 1).apply {
        val registries = session.registries
        data[registries.getEntityDataIndex(DisplayEntity.POSITION_ROTATION_DURATION) ?: 100.also { registries.entityDataIndexMap[DisplayEntity.POSITION_ROTATION_DURATION] = it }] = steps
    }

    fun `a relative move of a display follows its interpolation length`() {
        var session = world()
        var display = display(session, 0)
        val player = session.rider(display)
        session.relative(3)
        for (partial in floatArrayOf(0.0f, 0.5f)) assertEquals(display.drawn(partial), 19.0)
        assertEquals(player.x, 16.0, 1.0E-9)

        session = world()
        display = display(session, 3)
        session.relative(3)
        repeat(3) { session.world.entities.tick() }
        for (partial in floatArrayOf(0.0f, 0.5f)) assertEquals(display.drawn(partial), 16.0)
        session.world.chunks.enableTicking(ChunkPosition(1, 0))
        session.world.entities.tick()
        assertEquals(display.x, 17.0, 1.0E-9)

        session = world()
        display = display(session, -1)
        session.relative(3)
        assertFalse(display.interpolator!!.interpolating)
        session.world.chunks.enableTicking(ChunkPosition(1, 0))
        session.world.entities.tick()
        assertEquals(display.x, 16.0)
    }

    fun `a frozen zombie stands at its current state`() {
        val session = world()
        val zombie = session.entity("zombie", 0.2, age = 40)
        zombie.previous(Vec3d(0.0, 64.0, 0.5))
        session.world.ticks.state(20.0f, true)
        session.world.ticks.tick()
        val timer = session.ticker.timer
        timer.withResidual(0.25f) {
            zombie.renderInfo.draw()
            assertEquals(zombie.renderInfo.position.x, 0.05, 1.0E-6)
            timer.frozen = true
            zombie.renderInfo.draw()
            assertEquals(zombie.renderInfo.position.x, 0.2)
            assertEquals(zombie.age + zombie.renderInfo.partial, 41.0f)
        }
    }

    fun `a zombie goes back to the live partial tick in the first frame after the freeze`() {
        val session = world()
        val zombie = session.entity("zombie", 0.2, age = 40)
        zombie.physics.setOld(Vec3d(0.0, 64.0, 0.5), EntityRotation(-20.0f, 0.0f))
        zombie.renderInfo.sync()
        val timer = session.ticker.timer
        timer.withResidual(0.25f) {
            session.world.ticks.state(20.0f, true)
            session.world.ticks.tick()
            timer.frozen = true
            zombie.renderInfo.draw()
            assertEquals(zombie.renderInfo.position.x, 0.2)
            session.world.ticks.state(20.0f, false)
            session.world.ticks.tick()
            zombie.renderInfo.draw()
            assertEquals(zombie.renderInfo.position.x, 0.05, 1.0E-6)
            assertEquals(zombie.renderInfo.rotation.yaw, -15.0f, 1.0E-4f)
        }
    }

    fun `a damage event on a frozen entity shows the full swing`() {
        val session = world()
        val zombie = session.entity("zombie", 0.2, age = 40) as LivingEntity
        zombie.onDamageEvent()
        assertEquals(zombie.walk.speed(1.0f), 1.0f)
        assertTrue(zombie.redOverlay)
    }
}
