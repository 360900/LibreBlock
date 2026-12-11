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
import org.libreblock.physics.parts.EntityPushPhysics.pushByEntities
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test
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

    fun `forbid removing local player`() {
        val entities = create()
        val player = player()
        entities.add(2, UUID(1, 2), player)
        entities.remove(player)
        assertNull(entities.getId(player))
        assertNull(entities.getUUID(player))
        assertTrue(player in entities.entities)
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

    fun `entity tick and pushByEntities with concurrent spawns does not throw or deadlock`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        val entities = session.world.entities
        val player = session.player
        player.forceTeleport(Vec3d(0.5, 1.0, 0.5))
        entities.add(1, player.uuid, player)
        val pigType = session.registries.entityType[Pig]!!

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
                player.physics().pushByEntities()
            }
        } finally {
            running.set(false)
            writer.join(5000)
        }
        assertFalse(writer.isAlive)
        assertNull(failure.get())
    }
}
