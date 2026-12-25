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


package org.libreblock.gui.rendering.chunk.sections

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksCompileTest {
    private val camera = Vec3d(8.0, 72.0, 8.0)
    private val block = BlockPosition(8, 72, 8)

    private fun tracker(): SectionDirtyTracker {
        val tracker = SectionDirtyTracker(2, -4, 24)
        tracker.recenter(ChunkPosition(0, 0)) { }
        return tracker
    }

    fun `selection needs stored and lit neighbours without a mesh`() {
        val tracker = tracker()
        val section = SectionPosition(0, 4, 0)
        val lit = HashSet<ChunkPosition>()
        for (x in -1..1) for (z in -1..1) if (x != 1 || z != 1) lit += ChunkPosition(x, z)
        val ready = { position: SectionPosition -> (-1..1).all { x -> (-1..1).all { z -> (x == 0 && z == 0) || ChunkPosition(position.x + x, position.z + z) in lit } } }

        assertEquals(SectionSelection.select(listOf(section), tracker, { false }, ready), emptyList<SectionSelection.Selected>())
        assertTrue(tracker.isDirty(section))

        lit += ChunkPosition(1, 1)
        assertEquals(SectionSelection.select(listOf(section), tracker, { false }, ready), listOf(SectionSelection.Selected(section, false)))
        assertFalse(tracker.isDirty(section))
    }

    fun `selection with a mesh ignores neighbours and keeps list order`() {
        val tracker = tracker()
        val a = SectionPosition(1, 4, 0)
        val b = SectionPosition(0, 4, 0)
        val clean = SectionPosition(0, 5, 0)
        tracker.clean(clean)
        tracker.mark(a, true)
        val selected = SectionSelection.select(listOf(a, clean, b), tracker, { true }, { false })
        assertEquals(selected, listOf(SectionSelection.Selected(a, true), SectionSelection.Selected(b, false)))
    }

    fun `snapshot copies selection blocks and block entities and reads missing sections as air`() {
        val session = SessionTestUtil.createSession(worldSize = 1, light = true)
        val position = BlockPosition(8, 72, 8)
        val section = position.sectionPosition
        session.world[position] = TestBlockStates.MODEL1
        val entityPosition = BlockPosition.of(section) + BlockPosition(2, 3, 4)
        session.world[entityPosition] = TestBlockStates.ENTITY1
        val entity = session.world.getBlockEntity(entityPosition)!!

        val snapshot = SectionSnapshot.of(session.world, section)
        session.world[position] = null
        session.world[entityPosition] = null

        assertEquals(snapshot.state(position.x, position.y, position.z), TestBlockStates.MODEL1)
        assertNull(snapshot.state(position.x + 16, position.y, position.z))
        assertSame(snapshot.section!!.entities[entityPosition.inSectionPosition], entity)
    }

    fun `nearby builds at once below 768`() {
        assertFalse(ChunkUpdatePriority.NEARBY.buildsNow(SectionPosition(1, 5, 1), false, block))
        assertTrue(ChunkUpdatePriority.NEARBY.buildsNow(SectionPosition(1, 4, 0), false, block))
        assertTrue(ChunkUpdatePriority.NEARBY.buildsNow(SectionPosition(5, 5, 1), true, block))
    }

    fun `player affected builds at once only when player-caused`() {
        assertFalse(ChunkUpdatePriority.PLAYER_AFFECTED.buildsNow(SectionPosition(0, 4, 0), false, block))
        assertTrue(ChunkUpdatePriority.PLAYER_AFFECTED.buildsNow(SectionPosition(0, 4, 0), true, block))
        assertFalse(ChunkUpdatePriority.NONE.buildsNow(SectionPosition(0, 4, 0), true, block))
    }

    fun `priority ids wrap modulo 3`() {
        assertEquals(ChunkUpdatePriority.of(0), ChunkUpdatePriority.NONE)
        assertEquals(ChunkUpdatePriority.of(2), ChunkUpdatePriority.NEARBY)
        assertEquals(ChunkUpdatePriority.of(4), ChunkUpdatePriority.PLAYER_AFFECTED)
        assertEquals(ChunkUpdatePriority.of(-1), ChunkUpdatePriority.NEARBY)
    }

    fun `nearer rebuild goes before initial`() {
        val queue = SectionCompileQueue<Unit>()
        queue.add(SectionPosition(1, 4, 0), true, Unit)
        queue.add(SectionPosition(0, 4, 0), false, Unit)
        assertEquals(queue.poll(camera)!!.position, SectionPosition(0, 4, 0))
        assertEquals(queue.quota, 1)
        assertEquals(SectionCompileQueue.Task(SectionPosition(1, 4, 0), true, Unit, 0).distance2(camera), 184.75)
        assertEquals(SectionCompileQueue.Task(SectionPosition(0, 4, 0), true, Unit, 0).distance2(camera), 168.75)
    }

    fun `quota lets an initial build through after two rebuilds`() {
        val queue = SectionCompileQueue<String>()
        val origin = Vec3d(0.5, 0.5, 0.5)
        fun at(distance: Int) = SectionPosition(distance, 0, 0)
        queue.add(at(100), true, "initial")
        queue.add(at(10), false, "10")
        queue.add(at(20), false, "20")
        queue.add(at(30), false, "30")
        assertEquals(queue.poll(origin)!!.payload, "10"); assertEquals(queue.quota, 1)
        assertEquals(queue.poll(origin)!!.payload, "20"); assertEquals(queue.quota, 0)
        assertEquals(queue.poll(origin)!!.payload, "initial"); assertEquals(queue.quota, 2)
        assertEquals(queue.poll(origin)!!.payload, "30"); assertEquals(queue.quota, 1)
    }

    fun `only accepted builds are taken and the others keep their place`() {
        val queue = SectionCompileQueue<Unit>()
        val far = SectionPosition(9, 4, 0)
        queue.add(SectionPosition(1, 4, 0), true, Unit)
        queue.add(far, false, Unit)
        queue.add(SectionPosition(2, 4, 0), true, Unit)
        assertEquals(queue.count { !it.initial }, 1)
        assertEquals(queue.poll(camera) { !it.initial }!!.position, far)
        assertNull(queue.poll(camera) { !it.initial })
        assertEquals(queue.size, 2)
        assertEquals(queue.poll(camera)!!.position, SectionPosition(1, 4, 0))
    }

    fun `empty queue resets the quota`() {
        val queue = SectionCompileQueue<Unit>()
        queue.add(SectionPosition(1, 0, 0), false, Unit)
        queue.add(SectionPosition(2, 0, 0), false, Unit)
        queue.poll(camera)
        queue.poll(camera)
        assertEquals(queue.quota, 0)
        assertNull(queue.poll(camera))
        assertEquals(queue.quota, 2)
    }

    fun `equal distance initial builds go in queue order`() {
        val queue = SectionCompileQueue<String>()
        queue.add(SectionPosition(1, 4, 0), true, "first")
        queue.add(SectionPosition(0, 4, 1), true, "second")
        assertEquals(queue.poll(camera)!!.payload, "first")
    }

    fun `a section queued again after its column was dropped builds once`() {
        val queue = SectionCompileQueue<String>()
        val left = SectionPosition(1, 4, 0)
        val other = SectionPosition(3, 4, 0)
        val dropped = queue.add(left, true, "dropped")
        queue.resort(left, "dropped sort") {}
        queue.add(other, true, "other")
        queue.cancelIf { it == left }
        assertTrue(dropped.cancelled)
        queue.add(left, true, "again")
        queue.resort(left, "sort") {}
        assertEquals(List(3) { queue.poll(camera)!!.payload }.toSet(), setOf("again", "sort", "other"))
        assertNull(queue.poll(camera))
        assertNotNull(queue.resort(left, "next sort") {}) // the last one was taken
    }

    fun `a cancelled build never commits`() {
        val queue = SectionCompileQueue<Unit>()
        val old = queue.add(SectionPosition(1, 4, 0), false, Unit)
        val commits = ArrayList<String>()
        queue.add(SectionPosition(1, 4, 0), false, Unit).also { assertTrue(queue.commit(it) { commits += "new" }) }
        assertFalse(queue.commit(old) { commits += "old" })
        assertEquals(commits, listOf("new"))
    }

    fun `adding a build cancels the pending one`() {
        val queue = SectionCompileQueue<String>()
        queue.add(SectionPosition(1, 4, 0), true, "old")
        queue.add(SectionPosition(1, 4, 0), false, "new")
        assertEquals(queue.poll(camera)!!.payload, "new")
        assertNull(queue.poll(camera))
    }

    fun `resorts are taken like rebuilds and count against the quota`() {
        val queue = SectionCompileQueue<String>()
        val origin = Vec3d(0.5, 0.5, 0.5)
        fun at(distance: Int) = SectionPosition(distance, 0, 0)
        queue.add(at(100), true, "initial")
        queue.resort(at(30), "resort 30") {}
        queue.add(at(20), false, "rebuild 20")
        queue.resort(at(10), "resort 10") {}
        assertEquals(queue.poll(origin)!!.payload, "resort 10"); assertEquals(queue.quota, 1)
        assertEquals(queue.poll(origin)!!.payload, "rebuild 20"); assertEquals(queue.quota, 0)
        assertEquals(queue.poll(origin)!!.payload, "initial"); assertEquals(queue.quota, 2)
        assertEquals(queue.poll(origin)!!.payload, "resort 30")
    }

    fun `creating a build cancels the pending resort`() {
        val queue = SectionCompileQueue<String>()
        queue.resort(SectionPosition(1, 4, 0), "resort") {}
        queue.add(SectionPosition(1, 4, 0), false, "build")
        assertEquals(queue.poll(camera)!!.payload, "build")
        assertNull(queue.poll(camera))
    }

    fun `a section with a pending resort skips a new one and keeps the pending build`() {
        val queue = SectionCompileQueue<String>()
        queue.add(SectionPosition(1, 4, 0), false, "build")
        queue.resort(SectionPosition(1, 4, 0), "old") {}
        assertNull(queue.resort(SectionPosition(1, 4, 0), "new") {})
        assertEquals(listOf(queue.poll(camera)!!.payload, queue.poll(camera)!!.payload), listOf("build", "old"))
        assertNull(queue.poll(camera))
        assertNotNull(queue.resort(SectionPosition(1, 4, 0), "next") {})
    }

    private fun awaitBlocked(thread: Thread) {
        val end = System.nanoTime() + 10_000_000_000L
        while (thread.state != Thread.State.BLOCKED) {
            assertTrue(thread.isAlive, "the thread did not wait")
            assertTrue(System.nanoTime() < end, "the thread never waited")
            Thread.sleep(1)
        }
    }

    /** A commit that reached the queue while builds are being cancelled waits for the cancellation and then drops; one in progress finishes before the cancellation runs. */
    fun `commits are paused while builds are cancelled`() {
        val queue = SectionCompileQueue<Unit>()
        val task = queue.add(SectionPosition(1, 4, 0), false, Unit)
        val commits = java.util.Collections.synchronizedList(ArrayList<String>())
        val paused = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val canceller = Thread {
            queue.paused {
                paused.countDown()
                release.await()
                task.cancelled = true
                commits += "cancelled"
            }
        }.apply { start() }
        paused.await()
        var committed: Boolean? = null
        val worker = Thread { committed = queue.commit(task) { commits += "commit" } }.apply { start() }
        awaitBlocked(worker)
        assertTrue(worker.isAlive)
        assertEquals(commits.toList(), emptyList<String>())
        release.countDown()
        canceller.join(5000)
        worker.join(5000)
        assertEquals(committed, false)
        assertEquals(commits.toList(), listOf("cancelled"))

        val next = queue.add(SectionPosition(1, 4, 0), false, Unit)
        val entered = java.util.concurrent.CountDownLatch(1)
        val finish = java.util.concurrent.CountDownLatch(1)
        val running = Thread { queue.commit(next) { entered.countDown(); finish.await(); commits += "commit" } }.apply { start() }
        entered.await()
        val cancel = Thread { queue.paused { next.cancelled = true; commits += "cancelled" } }.apply { start() }
        awaitBlocked(cancel)
        assertTrue(cancel.isAlive)
        finish.countDown()
        running.join(5000)
        cancel.join(5000)
        assertEquals(commits.toList(), listOf("cancelled", "commit", "cancelled"))
    }
}
