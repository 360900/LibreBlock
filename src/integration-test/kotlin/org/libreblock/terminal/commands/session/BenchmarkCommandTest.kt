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

package org.libreblock.terminal.commands.session

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.exception.Broken
import org.libreblock.commands.nodes.RootNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.stack.print.StringPrintTarget
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds

@Test(groups = ["entities"])
class BenchmarkCommandTest {

    private fun await(condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            assertTrue(System.nanoTime() < end, "timed out")
            Thread.sleep(1)
        }
    }

    fun `benchmark entities join between frames under free ids`() {
        val session = createSession(1)
        val existing = List(3) { index -> DummyEntity(session).apply { init(); session.world.entities.add(100000 + index, null, this) } }
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val frame = thread { session.ticker.exclusive { started.countDown(); release.await(10, TimeUnit.SECONDS) } }
        val print = StringPrintTarget()
        try {
            assertTrue(started.await(10, TimeUnit.SECONDS))
            // Returns at once, even while a frame runs: chat runs it on the render thread.
            RootNode().addChild(BenchmarkCommand.node).execute(CommandReader("benchmark tnt $COUNT"), CommandStack(session, print))
            assertEquals(session.world.entities.size, existing.size, "benchmark entities joined during a frame")
            await { (FRAME.get(session.ticker) as ReentrantLock).hasQueuedThreads() }
            assertEquals(session.world.entities.size, existing.size, "benchmark entities joined during a frame")
        } finally {
            release.countDown()
            frame.join(10_000)
        }
        assertTrue(DefaultThreadPool.awaitIdle(10.seconds), "the benchmark entities were not added")
        assertEquals(print.toString(), "")

        assertEquals(session.world.entities.size, existing.size + COUNT)
        for ((index, entity) in existing.withIndex()) assertSame(session.world.entities[100000 + index], entity)
        val added = session.world.entities.filter { it !in existing }
        assertEquals(added.size, COUNT)
        assertTrue(added.all { it is PrimedTNT }, added.toString())
        val ids = added.map { it.id }
        assertEquals(ids.toSet().size, COUNT)
        assertTrue(ids.all { it != null && it >= 100000 + existing.size }, ids.toString())
    }

    private class DummyEntity(session: PlaySession) : Entity(session, EntityType(Companion.identifier, null, 1.0f, 1.0f, factory = Companion), EntityData(session), Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY) {
        companion object : EntityFactory<DummyEntity> {
            override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) = Broken()
            override val identifier = libreblock("benchmark_dummy")
        }
    }

    private companion object {
        /** Enough that ids drawn at random from 100000 values collide for certain. */
        const val COUNT = 2000
        val FRAME = SessionTicker::class.java.getDeclaredField("frame").apply { isAccessible = true }
    }
}
