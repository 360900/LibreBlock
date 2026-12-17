/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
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
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.observer.set.SetObserver.Companion.observeSet
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.attributes.container.AttributeContainerUpdate
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.parts.EntityPushPhysics.pushBy
import org.libreblock.physics.parts.EntityPushPhysics.pushEntities
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test
import java.lang.management.ManagementFactory
import java.util.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread


@Test(groups = ["world"])
class WorldEntitiesTest {

    private fun create() = WorldEntities()
    private fun entity(): Entity {
        return Pig::class.java.allocate()
    }

    private fun player(): Entity {
        return LocalPlayerEntity::class.java.allocate()
    }

    fun setup() {
        create()
    }

    fun `properly observe`() {
        val entities = create()
        var notified = 0
        entities::entities.observeSet(this) { notified++ }
        val entity = entity()
        entities.add(12, UUID(0L, 0L), entity)
        assertEquals(notified, 1)
    }

    fun `id adding and removing`() {
        val entities = create()
        val entity = entity()
        entities.add(12, null, entity)
        assertEquals(entities.getId(entity), 12)
        entities.remove(entity)
        assertEquals(entities.getId(entity), null)
    }

    fun `uuid adding and removing`() {
        val entities = create()
        val entity = entity()
        entities.add(null, UUID(1, 1), entity)
        assertEquals(entities.getUUID(entity), UUID(1, 1))
        entities.remove(entity)
        assertEquals(entities.getUUID(entity), null)
    }

    fun `removing the local player takes it out of the level and keeps its id`() {
        val entities = create()
        val player = player()
        entities.add(2, UUID(1, 2), player)
        entities.remove(2)
        assertNull(entities[2])
        assertNull(entities[UUID(1, 2)])
        assertNull(entities.getId(player))
        assertNull(entities.getUUID(player))
        assertFalse(player in entities.entities)
        assertFalse(player in entities)
        assertTrue(player.removed)
        assertEquals(player._id, 2)
        assertEquals(player._uuid, UUID(1, 2))
    }

    fun `clear with local player`() {
        val entities = create()
        val entity = entity()
        val player = player()

        entities::entities.observeSet(this) { if (player in it.removes) Broken() }
        entities.add(1, UUID(1, 1), entity)
        entities.add(2, UUID(1, 2), player)
        entities.clear(PlaySession::class.java.allocate().apply { this::player.forceSet(player) }, true)

        assertNull(entities.getId(player))
        assertNull(entities.getId(entity))
        assertNull(entities.getUUID(player))
        assertNull(entities.getUUID(entity))
        assertTrue(player in entities.entities)
        assertFalse(entity in entities.entities)
    }

    fun `clear but not local player`() {
        val entities = create()
        val entity = entity()
        val player = player()

        entities::entities.observeSet(this) { if (player in it.removes) Broken() }
        entities.add(1, UUID(1, 1), entity)
        entities.add(2, UUID(1, 2), player)
        entities.clear(PlaySession::class.java.allocate().apply { this::player.forceSet(player) }, false)

        assertEquals(entities.getId(player), 2)
        assertNull(entities.getId(entity))
        assertEquals(entities.getUUID(player), UUID(1, 2))
        assertNull(entities.getUUID(entity))
        assertTrue(player in entities.entities)
        assertFalse(entity in entities.entities)
    }

    fun `iteration shares one snapshot until the entities change`() {
        val entities = create()
        val first = entity()
        entities.add(1, null, first)
        val snapshot = entities.snapshot()
        assertTrue(entities.snapshot() === snapshot)

        entities.add(2, null, entity())
        val second = entities.snapshot()
        assertTrue(second !== snapshot)
        assertEquals(snapshot.size, 1)
        assertEquals(second.size, 2)

        entities.remove(first)
        assertEquals(entities.snapshot().size, 1)
        assertFalse(first in entities.snapshot())
    }

    fun `per entity iteration does not copy the entities`() {
        val entities = create()
        repeat(ENTITIES) { entities.add(it, null, entity()) }
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val thread = Thread.currentThread().threadId()
        var pairs = 0
        fun tick() {
            for (entity in entities) for (other in entities) if (other !== entity) pairs++
        }
        repeat(20) { tick() }
        val start = threads.getThreadAllocatedBytes(thread)
        val time = System.nanoTime()
        repeat(10) { tick() }
        val perTick = (threads.getThreadAllocatedBytes(thread) - start) / 10
        println("WorldEntities: $ENTITIES entities iterating each other allocate $perTick bytes per tick, ${(System.nanoTime() - time) / 10_000} µs per tick ($pairs pairs)")
        assertTrue(perTick < ENTITIES * ENTITIES, "$perTick bytes per tick")
    }

    fun `concurrent iteration and mutation does not throw`() {
        val entities = create()
        val running = AtomicBoolean(true)
        val failure = AtomicReference<Throwable?>()
        val started = CountDownLatch(1)

        val writer = thread {
            started.countDown()
            var id = 1
            try {
                while (running.get()) {
                    val spawned = List(16) { entity() }
                    for (entry in spawned) entities.add(id++, null, entry)
                    for (entry in spawned) entities.remove(entry)
                }
            } catch (error: Throwable) {
                failure.compareAndSet(null, error)
            }
        }

        assertTrue(started.await(5, TimeUnit.SECONDS))
        try {
            repeat(500) {
                var count = 0
                for (entry in entities) count++
                assertTrue(count >= 0)
                assertTrue(entities.size >= 0)
            }
        } finally {
            running.set(false)
            writer.join(5000)
        }
        assertFalse(writer.isAlive)
        assertNull(failure.get())
    }

    fun `every client tick ticks the entities, also several in one frame`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        val entities = session.world.entities
        val player = session.player
        player.forceTeleport(Vec3d(0.5, 1.0, 0.5))
        entities.add(1, player.uuid, player)
        val age = player.age
        repeat(3) { entities.tick() }
        assertEquals(player.age, age + 3)
    }

    fun `entity tick and push scan with concurrent spawns does not throw or deadlock`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        val entities = session.world.entities
        val player = session.player
        player.forceTeleport(Vec3d(0.5, 1.0, 0.5))
        entities.add(1, player.uuid, player)
        val pigType = session.registries.entityType[Pig]!!
        val boat = Boat(session, (session.registries.entityType[minecraft("oak_boat")] ?: session.registries.entityType[Boat])!!, EntityData(session), Vec3d(0.4, 1.0, 0.5), EntityRotation.EMPTY).apply { init() }

        val running = AtomicBoolean(true)
        val failure = AtomicReference<Throwable?>()
        val started = CountDownLatch(1)

        val writer = thread {
            started.countDown()
            var id = 10
            try {
                while (running.get()) {
                    val batch = List(8) {
                        Pig(session, pigType, EntityData(session), Vec3d(0.8, 1.0, 0.5), EntityRotation.EMPTY).apply { init() }
                    }
                    for (mob in batch) entities.add(id++, null, mob)
                    for (mob in batch) entities.remove(mob)
                }
            } catch (error: Throwable) {
                failure.compareAndSet(null, error)
            }
        }

        assertTrue(started.await(5, TimeUnit.SECONDS))
        try {
            repeat(200) {
                player.lastTickTime = TimeUtil.NULL
                entities.tick()
                boat.pushEntities()
            }
        } finally {
            running.set(false)
            writer.join(5000)
        }
        assertFalse(writer.isAlive)
        assertNull(failure.get())
    }

    private fun <T> race(write: () -> Unit, read: () -> T) {
        val running = AtomicBoolean(true)
        val failure = AtomicReference<Throwable?>()
        val started = CountDownLatch(1)
        val writer = thread {
            started.countDown()
            try {
                while (running.get()) write()
            } catch (error: Throwable) {
                failure.compareAndSet(null, error)
            }
        }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        try {
            repeat(20000) { read() }
        } finally {
            running.set(false)
            writer.join(5000)
        }
        assertFalse(writer.isAlive)
        assertNull(failure.get())
    }

    fun `push while a pusher's attributes update does not throw`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        val player = session.player
        player.forceTeleport(Vec3d(0.5, 1.0, 0.5))
        session.world.entities.add(1, player.uuid, player)
        val pig = Pig(session, session.registries.entityType[Pig]!!, EntityData(session), Vec3d(0.8, 1.0, 0.5), EntityRotation.EMPTY).apply { init() }
        session.world.entities.add(2, null, pig)
        val modifiers = List(16) { AttributeModifier(id = minecraft("test_$it"), amount = 1.0, operation = AttributeOperations.ADD) }
        val update = AttributeContainerUpdate(10.0).apply { for (modifier in modifiers) this.modifier[modifier.id] = modifier }

        race({
            pig.attributes.update(mapOf(MinecraftAttributes.MAX_HEALTH to update, MinecraftAttributes.SCALE to update))
            for (modifier in modifiers) pig.attributes.remove(MinecraftAttributes.MAX_HEALTH, modifier)
        }) { player.physics().pushBy(pig) }
        assertEquals(pig.attributes[MinecraftAttributes.MAX_HEALTH], 10.0)
    }

    fun `passenger reads while riders mount and dismount do not throw`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        val type = session.registries.entityType[Pig]!!
        fun pig() = Pig(session, type, EntityData(session), Vec3d(0.5, 1.0, 0.5), EntityRotation.EMPTY).apply { init() }
        val vehicle = pig()
        val riders = List(16) { pig() }
        session.world.ticks.state(20.0f, true)
        session.world.ticks.tick()

        race({
            for (rider in riders) rider.attachment.vehicle = vehicle
            for (rider in riders) rider.attachment.vehicle = null
        }) {
            vehicle.attachment.passengerList.size
            vehicle.attachment.firstPassenger
            vehicle.attachment.indexOf(riders.last())
            session.world.ticks.isFrozen(vehicle)
        }
    }

    private companion object {
        const val ENTITIES = 300
    }
}
