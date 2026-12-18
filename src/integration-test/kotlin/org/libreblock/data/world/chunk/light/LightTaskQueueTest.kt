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

package org.libreblock.data.world.chunk.light

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.update.SectionMarkEvent
import org.libreblock.data.world.particle.ExplosionParticles
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.management.ManagementFactory
import java.util.BitSet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@Test(groups = ["chunk-format"])
class LightTaskQueueTest {
    private val small = DimensionProperties(minY = 0, height = 16)
    private val tall = DimensionProperties(minY = 0, height = 32)
    private val tasks = LightTaskQueue::class.java.getDeclaredField("tasks").apply { isAccessible = true }

    private fun queue(): LightTaskQueue = ChunkFormatTestUtil.session(small).world.lightTasks

    private fun LightTaskQueue.add(count: Int) {
        repeat(count) {
            chunk(ChunkPosition(it, 0), LightData(BitSet(), BitSet(), BitSet(), BitSet(), emptyList(), emptyList()))
        }
    }

    private fun LightTaskQueue.queued(): Int = (tasks.get(this) as ArrayDeque<*>).size

    fun `ten tasks run when ten are queued`() {
        val queue = queue()
        queue.add(10)
        queue.frame()

        assertEquals(queue.queued(), 0)
    }

    fun `one tenth runs below one thousand`() {
        val queue = queue()
        queue.add(999)
        queue.frame()

        assertEquals(queue.queued(), 900)
    }

    fun `all tasks run at one thousand`() {
        val queue = queue()
        queue.add(1000)
        queue.frame()

        assertEquals(queue.queued(), 0)
    }

    private fun marks(session: PlaySession): MutableList<SectionPosition> {
        val marks = ArrayList<SectionPosition>()
        session.events.listen<SectionMarkEvent> { marks += it.sections }
        return marks
    }

    private fun columns(center: ChunkPosition, ys: IntRange) = HashSet<SectionPosition>().apply { for (x in -1..1) for (z in -1..1) for (y in ys) add(SectionPosition(center.x + x, y, center.z + z)) }

    fun `chunk light task marks every layer of the 3 x 3 columns, sections or not`() {
        val session = ChunkFormatTestUtil.session(tall)
        val position = ChunkPosition(4, -2)
        session.world.chunks.update(position, ChunkData(), false)
        val marks = marks(session)
        session.world.lightTasks.chunk(position, LightData(BitSet(), BitSet(), BitSet(), BitSet(), emptyList(), emptyList()))
        session.world.lightTasks.frame()

        assertEquals(marks.toSet(), columns(position, 0..1))
        assertEquals(marks.size, 18)
    }

    fun `light update task marks each listed light section with its 26 neighbours, loaded or not`() {
        val session = ChunkFormatTestUtil.session(tall)
        val marks = marks(session)
        val position = ChunkPosition(7, 3)
        session.world.lightTasks.update(position, LightData(BitSet(), BitSet(), BitSet().apply { set(0) }, BitSet().apply { set(3) }, emptyList(), emptyList()))
        session.world.lightTasks.frame()

        assertEquals(marks.toSet(), columns(position, -2..0) + columns(position, 1..3))
    }

    fun `chunk biomes mark every layer of the 3 x 3 columns`() {
        val session = ChunkFormatTestUtil.session(tall)
        val marks = marks(session)
        session.world.chunks.markForRender(ChunkPosition(0, 0))

        assertEquals(marks.toSet(), columns(ChunkPosition(0, 0), 0..1))
    }

    fun `world tick leaves tasks for the frame even before any frame`() {
        val world = ChunkFormatTestUtil.session(small).world
        world.lightTasks.add(15)
        world::explosions.forceSet(ExplosionParticles())
        world.tick()

        assertEquals(world.lightTasks.queued(), 15)
    }

    fun `world clear waits for a running light task`() {
        val session = ChunkFormatTestUtil.session(tall)
        val world = session.world
        val position = ChunkPosition(7, 3)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        // An update task marks sections between its handoff and setting the column lit.
        session.events.listen<SectionMarkEvent> {
            entered.countDown()
            check(release.await(10, TimeUnit.SECONDS))
        }
        world.lightTasks.update(position, LightData(BitSet(), BitSet(), BitSet().apply { set(0) }, BitSet(), emptyList(), emptyList()))
        val frame = FutureTask { world.lightTasks.frame() }
        val render = Thread(frame, "light frame").apply { isDaemon = true; start() }
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        val clear = FutureTask { world.clear() }
        val clearing = Thread(clear, "world clear").apply { isDaemon = true; start() }
        val threads = ManagementFactory.getThreadMXBean()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!clear.isDone && threads.getThreadInfo(clearing.threadId())?.lockOwnerId != render.threadId()) {
            check(System.nanoTime() < deadline) { "World.clear neither finished nor waited for the light frame" }
            Thread.onSpinWait()
        }
        release.countDown()
        frame.get(10, TimeUnit.SECONDS)
        clear.get(10, TimeUnit.SECONDS)
        assertFalse(world.light.isLit(position.x, position.z))
    }
}
