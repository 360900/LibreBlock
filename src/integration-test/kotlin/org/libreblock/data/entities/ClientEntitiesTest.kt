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
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.exception.Broken
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.WalkAnimation
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.data.entities.interpolation.LinearInterpolator
import org.libreblock.data.entities.interpolation.SteppedInterpolator
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.model.code.cos
import org.libreblock.gui.rendering.entities.model.code.sin
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.play.EntityMoveStep
import org.libreblock.protocol.protocol.buffers.play.EntityMovement
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.test.IT
import org.testng.Assert.*
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*
import kotlin.time.Duration.Companion.seconds

/** entity/client-entities, test vectors and behaviors. */
@Test(groups = ["entities"])
class ClientEntitiesTest {

    private fun <T : Entity> spawn(session: PlaySession, id: String, position: Vec3d = Vec3d.EMPTY, rotation: EntityRotation = EntityRotation.EMPTY): T {
        val identifier = minecraft(id)
        val type = session.registries.entityType[identifier] ?: EntityType(identifier, null, 0.6f, 1.8f, factory = DefaultEntityFactories[identifier] ?: throw IllegalArgumentException("No entity $id"))
        val entity = type.build(session, position, rotation, null, UUID.randomUUID())!!
        entity.init()
        session.world.entities.add(null, null, entity)
        @Suppress("UNCHECKED_CAST")
        return entity as T
    }

    private fun remotePlayer(session: PlaySession): RemotePlayerEntity {
        return RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("Dummy")).apply { init() }
    }

    private fun Entity.step() = interpolator!!.tick(1.0f)

    fun `handlers per type`() {
        val session = createSession()
        assertTrue(spawn<Entity>(session, "oak_boat").interpolator is LinearInterpolator)
        assertTrue(spawn<Entity>(session, "experience_orb").interpolator is LinearInterpolator)
        assertTrue(spawn<Entity>(session, "minecart").interpolator is LinearInterpolator)
        assertNull(spawn<Entity>(session, "shulker").interpolator)
        assertNull(spawn<Entity>(session, "item").interpolator)
        assertNull(spawn<Entity>(session, "tnt").interpolator)
        val zombie = spawn<Entity>(session, "zombie").interpolator as SteppedInterpolator
        assertEquals(zombie.steps, zombie.weight)
        val player = remotePlayer(session).interpolator as SteppedInterpolator
        assertEquals(player.steps, 3)
        assertEquals(player.weight, 2)
        assertEquals(spawn<Entity>(session, "block_display").interpolator!!.steps, 0)
    }

    fun `vector 1 linear boat`() {
        val session = createSession()
        val boat = spawn<Entity>(session, "oak_boat", rotation = EntityRotation(350.0f, 0.0f))
        boat.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 0.0, 0.0)), 10.0f, 0.0f)
        val x = doubleArrayOf(1.0, 2.0, 3.0)
        val yaw = floatArrayOf(356.666656494140625f, 3.33331298828125f, 10.0f)
        for (i in 0 until 3) {
            boat.step()
            assertEquals(boat.physics.position.x, x[i])
            assertEquals(boat.physics.rotation.yaw, yaw[i])
        }
        assertFalse(boat.interpolator!!.interpolating)
    }

    fun `vector 2 remote player stepped`() {
        val session = createSession()
        val player = remotePlayer(session)
        val handler = player.interpolator as SteppedInterpolator
        player.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 0.0, 0.0)), null, null)
        player.step()
        assertEquals(player.physics.position.x, 1.0000000298023224)
        assertEquals(handler.totalWeight, 2.0f - 0.6666667f)
        player.step()
        assertEquals(player.physics.position.x, 2.0000000149011612)
        player.step()
        assertEquals(player.physics.position.x, 3.0)
        assertFalse(handler.interpolating)
    }

    fun `vector 3 stepped path`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie")
        zombie.moveOrInterpolate(InterpolationPath(listOf(InterpolationPath.Step(Vec3d(1.0, 0.0, 0.0), 1), InterpolationPath.Step(Vec3d(3.0, 0.0, 0.0), 2)), true), null, null)
        for (x in listOf(1.0, 2.0, 3.0)) {
            zombie.step()
            assertEquals(zombie.physics.position.x, x)
        }
    }

    fun `vector 4 stepped rotation`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie")
        zombie.moveOrInterpolate(InterpolationPath(listOf(InterpolationPath.Step(Vec3d(1.0, 0.0, 0.0), 1), InterpolationPath.Step(Vec3d(3.0, 0.0, 0.0), 2)), true), 90.0f, 0.0f)
        assertEquals((zombie.interpolator as SteppedInterpolator).queued.map { it.second }, listOf(30.0f, 90.0f))
    }

    fun `stepped path to stale target collapses`() {
        val session = createSession()
        val zombie = spawn<Entity>(session, "zombie", Vec3d(5.0, 0.0, 0.0))
        zombie.moveOrInterpolate(InterpolationPath(listOf(InterpolationPath.Step(Vec3d(1.0, 0.0, 0.0), 1), InterpolationPath.Step(Vec3d(0.0, 0.0, 0.0), 2)), true), null, null)
        assertEquals((zombie.interpolator as SteppedInterpolator).queued.map { it.first }, listOf(Vec3d(0.0, 0.0, 0.0)))
    }

    fun `rotation only update keeps target position`() {
        val session = createSession()
        val boat = spawn<Entity>(session, "oak_boat")
        boat.moveOrInterpolate(InterpolationPath.linear(Vec3d(3.0, 0.0, 0.0)), null, null)
        boat.moveOrInterpolate(null, 90.0f, 0.0f)
        assertEquals(boat.interpolator!!.targetPosition, Vec3d(3.0, 0.0, 0.0))
        assertEquals(boat.interpolator!!.targetYaw, 90.0f)
    }

    fun `no handler sets directly`() {
        val session = createSession()
        val item = spawn<Entity>(session, "item")
        item.moveOrInterpolate(InterpolationPath.linear(Vec3d(1.0, 2.0, 3.0)), 370.0f, 100.0f)
        assertEquals(item.physics.position, Vec3d(1.0, 2.0, 3.0))
        assertEquals(item.physics.rotation, EntityRotation(10.0f, 90.0f))
        item.physics.setRotation(Float.NaN, 10.0f)
        assertEquals(item.physics.rotation, EntityRotation(10.0f, 10.0f))
    }

    fun `display with zero steps snaps`() {
        val session = createSession()
        val display = spawn<Entity>(session, "block_display")
        display.moveOrInterpolate(InterpolationPath.linear(Vec3d(4.0, 0.0, 0.0)), 0.0f, 0.0f)
        assertEquals(display.physics.position.x, 4.0)
        assertEquals(display.physics.oldPosition.x, 4.0)
        assertFalse(display.interpolator!!.interpolating)
    }

    fun `vectors 5 and 6 head lerp`() {
        val session = createSession()
        val zombie = spawn<LivingEntity>(session, "zombie")
        zombie.setHeadRotation(170.0f)
        zombie.lerpHeadTo(-170.0f)
        for (expected in listOf(176.66667175292969f, 183.33334350585938f, 190.0f)) {
            zombie.tickHeadLerp()
            assertEquals(zombie.physics.headYaw, expected)
        }
        zombie.setHeadRotation(0.0f)
        zombie.lerpHeadTo(90.0f)
        for (expected in listOf(30.0f, 60.0f, 90.0f)) {
            zombie.tickHeadLerp()
            assertEquals(zombie.physics.headYaw, expected)
        }
    }

    fun `vectors 7 to 9 decode`() {
        val base = Vec3d(10.0, 6.0, 7.0)
        val decoded = EntityMoveStep(0, 4096, 0, 0).decode(base)
        assertEquals(decoded.x, 11.0)
        assertEquals(decoded.y, 6.0)
        assertEquals(decoded.z, 7.0)
        assertEquals(EntityMoveStep(0, 1, 0, 0).decode(Vec3d(0.1, 0.0, 0.0)).x, 0.100341796875)
        val same = Vec3d(5.0, 6.0, 7.0)
        assertEquals(EntityMoveStep(0, 0, 0, 0).decode(same), same)
        val path = EntityMovement(false, false, listOf(EntityMoveStep(1, 4096, 0, 0), EntityMoveStep(2, 4096, 0, 0)), true).decode(Vec3d.EMPTY)
        assertEquals(path.steps.map { it.position.x }, listOf(1.0, 2.0))
        assertEquals(path.end.x, 2.0)
    }

    fun `vector 10 angle bytes`() {
        val session = createSession()
        val buffer = PlayInByteBuffer(byteArrayOf(0x80.toByte(), 0x40), session)
        assertEquals(buffer.readAngle(), -180.0f)
        assertEquals(buffer.readAngle(), 90.0f)
    }

    fun `vectors 11 and 12 walk animation`() {
        val walk = WalkAnimation()
        val speeds = floatArrayOf(0.16f, 0.256f, 0.3136f, 0.34816f, 0.368896f)
        val positions = floatArrayOf(0.16f, 0.416f, 0.7296f, 1.07776f, 1.446656f)
        for (i in 0 until 5) {
            walk.update(minOf(4.0f * 0.1f, 1.0f), 0.4f, 1.0f)
            assertEquals(walk.speed, speeds[i], 1.0E-6f)
            assertEquals(walk.position, positions[i], 1.0E-6f)
            if (i != 2) continue
            assertEquals(walk.speed(0.5f), 0.2848f, 1.0E-6f)
            assertEquals(walk.position(0.5f), 0.5728f, 1.0E-6f)
            val baby = WalkAnimation()
            repeat(3) { baby.update(0.4f, 0.4f, 3.0f) }
            assertEquals(baby.position(0.5f), 1.7184f, 1.0E-5f)
        }
    }

    fun `vector 13 damage`() {
        val session = createSession()
        val zombie = spawn<LivingEntity>(session, "zombie")
        repeat(3) { zombie.walk.update(0.4f, 0.4f, 1.0f) }
        zombie.onDamageEvent()
        assertEquals(zombie.walk.speed, 1.5f)
        assertEquals(zombie.walk.oldSpeed, 0.256f, 1.0E-6f)
        assertEquals(zombie.walk.speed(0.5f), 0.878f, 1.0E-6f)
        assertEquals(zombie.walk.speed(1.0f), 1.0f)
        assertEquals(zombie.damageCooldown, 20)
        assertEquals(zombie.hurtTime, 10)
    }

    fun `a damage event repairs only the current speed of a broken swing`() {
        val walk = WalkAnimation()
        walk.update(Float.NaN, 0.4f, 1.0f)
        walk.update(0.0f, 0.4f, 1.0f)
        assertTrue(walk.speed.isNaN())
        walk.hurt()
        for (partial in floatArrayOf(0.0f, 0.5f, 1.0f)) assertTrue(walk.speed(partial).isNaN(), "speed at $partial")
        walk.update(0.0f, 0.4f, 1.0f)
        assertEquals(walk.oldSpeed, 1.5f)
        assertEquals(walk.speed, 0.9f, 1.0E-6f)
        for ((partial, speed) in listOf(0.0f to 1.0f, 0.5f to 1.0f, 0.9f to 0.96f, 1.0f to 0.9f)) assertEquals(walk.speed(partial), speed, 1.0E-6f)
        assertTrue(walk.position.isNaN())
        assertEquals(cos(walk.position), 0.0f)
        assertEquals(sin(walk.position), 0.0f)
    }

    fun `vector 14 creaking walk`() {
        val session = createSession()
        val creaking = spawn<LivingEntity>(session, "creaking")
        creaking.physics.storeOld()
        creaking.forceTeleport(Vec3d(0.1, 0.0, 0.0))
        creaking.updateWalkAnimation()
        assertEquals(creaking.walk.speed, 1.0f, 1.0E-6f)
        assertEquals(creaking.walk.position, 1.0f, 1.0E-6f)
    }

    fun `vector 15 passenger stops walk`() {
        val session = createSession()
        val zombie = spawn<LivingEntity>(session, "zombie")
        repeat(3) { zombie.walk.update(0.4f, 0.4f, 1.0f) }
        zombie.attachment.vehicle = spawn(session, "oak_boat")
        zombie.updateWalkAnimation()
        assertEquals(zombie.walk.oldSpeed, 0.0f)
        assertEquals(zombie.walk.speed, 0.0f)
        assertEquals(zombie.walk.position, 0.0f)
    }

    fun `vectors 16 and 17 mob body control`() {
        val session = createSession()
        val zombie = spawn<Mob>(session, "zombie")
        zombie.physics.storeOld()
        zombie.setHeadRotation(100.0f)
        zombie.tick()
        assertEquals(zombie.lastStableHead, 100.0f)
        assertEquals(zombie.bodyYaw, 25.0f)

        val moving = spawn<Mob>(session, "zombie", rotation = EntityRotation(40.0f, 0.0f))
        moving.setHeadRotation(150.0f)
        moving.physics.storeOld()
        moving.forceTeleport(Vec3d(0.0, 0.0, 0.01))
        moving.tick()
        assertEquals(moving.bodyYaw, 40.0f)
        assertEquals(moving.physics.headYaw, 115.0f)
    }

    fun `vectors 18 and 19 default turning`() {
        val session = createSession()
        val mannequin = spawn<LivingEntity>(session, "mannequin")
        mannequin.turnBody(90.0f)
        assertEquals(mannequin.bodyYaw, 27.0f, 1.0E-5f)
        val player = remotePlayer(session)
        player.turnBody(90.0f)
        assertEquals(player.bodyYaw, 27.0f, 1.0E-5f)
        player.bodyYaw = 0.0f
        player.turnBody(200.0f)
        assertEquals(player.bodyYaw, -48.0f, 1.0E-5f)
    }

    fun `armor stand body follows yaw`() {
        val session = createSession()
        val stand = spawn<LivingEntity>(session, "armor_stand", rotation = EntityRotation(45.0f, 0.0f))
        stand.turnBody(90.0f)
        assertEquals(stand.bodyYaw, 45.0f)
    }

    fun `vector 30 phantom`() {
        val session = createSession()
        val phantom = spawn<LivingEntity>(session, "phantom", rotation = EntityRotation(90.0f, 0.0f))
        phantom.bodyYaw = 30.0f
        phantom.setHeadRotation(10.0f)
        phantom.turnBody(0.0f)
        assertEquals(phantom.physics.headYaw, 30.0f)
        assertEquals(phantom.bodyYaw, 90.0f)
    }

    fun `catch-up client ticks each tick every entity`() {
        val session = createSession()
        val player = remotePlayer(session)
        session.world.entities.add(null, null, player)
        val age = player.age
        repeat(3) { session.world.entities.tick() }
        assertEquals(player.age, age + 3)
    }

    fun `world tick runs every entity in order on the ticking thread`() {
        val session = createSession(1)
        val ticks = Collections.synchronizedList(ArrayList<RecordingEntity.Tick>())
        val entities = List(64) { RecordingEntity(session, ticks).apply { init(); session.world.entities.add(null, null, this) } }
        // An idle worker would take part of an iteration spread over the pool.
        assertTrue(DefaultThreadPool.awaitIdle(10.seconds), "the pool stayed busy")
        session.world.entities.tick()
        assertEquals(ticks.map { it.entity }, entities)
        assertTrue(ticks.all { it.thread === Thread.currentThread() }, ticks.toString())
    }

    fun `a vehicle discarded in its tick drops its rider at once and leaves the world after the traversal`() {
        val session = createSession(1)
        val ticks = Collections.synchronizedList(ArrayList<RecordingEntity.Tick>())
        val vehicle = RecordingEntity(session, ticks) { discard() }.apply { init(); session.world.entities.add(1, null, this) }
        val seen = mutableListOf<Boolean>()
        val middle = RecordingEntity(session, ticks) { seen += vehicle in session.world.entities }.apply { init(); session.world.entities.add(2, null, this) }
        val rider = RecordingEntity(session, ticks).apply { init(); session.world.entities.add(3, null, this) }
        assertTrue(rider.attachment.mount(vehicle))
        assertTrue(DefaultThreadPool.awaitIdle(10.seconds), "the pool stayed busy")

        session.world.entities.tick()

        assertEquals(ticks.map { it.entity to it.riding }, listOf(vehicle to false, middle to false, rider to false))
        assertEquals(seen, listOf(true))
        assertNull(rider.attachment.vehicle)
        assertFalse(vehicle in session.world.entities)
        assertTrue(vehicle.removed)
        assertNull(session.world.entities[1])
    }

    fun `discard outside a traversal removes at once`() {
        val session = createSession(1)
        val entity = RecordingEntity(session, ArrayList()).apply { init(); session.world.entities.add(1, null, this) }
        entity.discard()
        assertFalse(entity in session.world.entities)
    }

    private class RecordingEntity(session: PlaySession, private val ticks: MutableList<Tick>, position: Vec3d = Vec3d(0.5, 64.0, 0.5), private val onTick: RecordingEntity.() -> Unit = {}) : Entity(session, EntityType(Companion.identifier, null, 1.0f, 1.0f, factory = Companion), EntityData(session), position, EntityRotation.EMPTY) {
        private var riding = false

        data class Tick(val entity: Entity, val thread: Thread, val riding: Boolean)

        override fun tickRiding() {
            riding = true
            try {
                super.tickRiding()
            } finally {
                riding = false
            }
        }

        override fun tick() {
            ticks += Tick(this, Thread.currentThread(), riding)
            super.tick()
            onTick()
        }

        companion object : EntityFactory<RecordingEntity> {
            override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) = Broken()
            override val identifier = libreblock("recording")
        }
    }
}
