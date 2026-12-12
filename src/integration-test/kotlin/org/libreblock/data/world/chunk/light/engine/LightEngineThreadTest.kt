/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.DIMENSION
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.STONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.data
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.key
import org.libreblock.data.world.chunk.update.block.ProposedBlockChange
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.fail
import org.testng.annotations.Test
import java.lang.management.ManagementFactory
import java.util.BitSet
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.LockSupport

/** Light state written off the engine thread, spec `light/engine` 2.1 and 7: block changes and chunk packets land between two runs, never inside one. */
@Test(groups = ["light"])
class LightEngineThreadTest {
    private val origin = ChunkPosition(0, 0)

    /** Holds the engine lock as a running engine does, starts [change] on another thread and runs [during] once that thread waits for the engine. */
    private fun World.whileRunning(change: () -> Unit, during: () -> Unit) {
        val thread = Thread(change, "light change")
        synchronized(light) {
            thread.start()
            awaitEngine(thread)
            during()
        }
        thread.join(10000)
        assertFalse(thread.isAlive)
    }

    private fun World.awaitEngine(thread: Thread) {
        val threads = ManagementFactory.getThreadMXBean()
        val engine = System.identityHashCode(light)
        val deadline = System.nanoTime() + 10_000_000_000L
        while (threads.getThreadInfo(thread.threadId())?.lockInfo?.identityHashCode != engine) {
            if (!thread.isAlive) fail("the change finished while the engine was running")
            if (System.nanoTime() > deadline) fail("the change never waited for the engine")
            Thread.sleep(1)
        }
    }

    private fun World.height(x: Int, z: Int) = chunks[origin]!!.light.sources[x, z]

    fun `block change waits for a running engine`() {
        val world = w()
        world.whileRunning({ world[8, 10, 8] = STONE }) {
            assertEquals(world.height(8, 8), 1)
        }
        assertEquals(world.height(8, 8), 11)
        world.light.run()
        assertEquals(world.light.sky(8, 10, 8), 0)
        assertEquals(world.light.sky(8, 9, 8), 14)
        assertEquals(world.light.sky(8, 11, 8), 15)
    }

    fun `chunk packet waits for a running engine`() {
        val world = w()
        val layer = Array(256) { Triple(it and 0x0F, 0, it shr 4) to STONE }
        world.whileRunning({ world.chunks[origin] = data(*layer, Triple(8, 10, 8) to STONE) }) {
            assertEquals(world.height(8, 8), 1)
        }
        assertEquals(world.height(8, 8), 11)
        assertEquals(world.height(7, 8), 1)
    }

    fun `block state is written between two engine runs`() {
        val world = w()
        world.whileRunning({ world[8, 10, 8] = STONE }) {
            assertNull(world[BlockPosition(8, 10, 8)])
        }
        assertEquals(world[BlockPosition(8, 10, 8)], STONE)
    }

    fun `block states of a chunk packet are replaced between two engine runs`() {
        val world = w()
        world.whileRunning({ world.chunks[origin] = data(Triple(8, 10, 8) to STONE) }) {
            assertEquals(world[BlockPosition(8, 0, 8)], STONE)
            assertNull(world[BlockPosition(8, 10, 8)])
        }
        assertNull(world[BlockPosition(8, 0, 8)])
        assertEquals(world[BlockPosition(8, 10, 8)], STONE)
    }

    fun `block changes of one packet are written between two engine runs`() {
        val world = w()
        val chunk = world.chunks[origin]!!
        val changes = arrayOf(ProposedBlockChange(InChunkPosition(8, 10, 8), STONE), ProposedBlockChange(InChunkPosition(8, 11, 8), STONE))
        world.whileRunning({ chunk.apply(*changes) }) {
            assertNull(world[BlockPosition(8, 10, 8)])
            assertEquals(world.height(8, 8), 1)
        }
        assertEquals(world[BlockPosition(8, 11, 8)], STONE)
        assertEquals(world.height(8, 8), 12)
    }

    /** A running engine looks chunks up, so an unload that waits for it must not keep them from it. */
    fun `chunk unload waits for a running engine`() {
        val world = w()
        var error: Throwable? = null
        val engine = Thread({
            try {
                world.whileRunning({ world.chunks.unload(origin) }) {
                    assertNotNull(world.chunks[origin])
                    assertTrue(world.light.isLit(0, 0))
                }
            } catch (thrown: Throwable) {
                error = thrown
            }
        }, "light engine")
        engine.isDaemon = true
        engine.start()
        engine.join(20000)
        assertFalse(engine.isAlive, "chunk unload and the light engine deadlock")
        error?.let { throw it }
        assertNull(world.chunks[origin])
        assertFalse(world.light.isLit(0, 0))
    }

    /** Block changes and chunk packets from other threads while the engine runs: the light ends as if they had been made between runs. */
    fun `light after concurrent block changes equals light after the same changes in order`() {
        val cells = (0 until 64).map { Triple(2 + it % 12, 1 + it % 9, 2 + (it * 7) % 12) }
        val expected = w().also { world ->
            for ((x, y, z) in cells) world[x, y, z] = STONE
            world.light.run()
        }
        repeat(20) {
            val world = w()
            val running = AtomicBoolean(true)
            val engine = Thread({ while (running.get()) world.light.run() }, "light engine")
            engine.start()
            val writers = cells.chunked(16).map { part -> Thread { for ((x, y, z) in part) world[x, y, z] = STONE } }
            writers.forEach(Thread::start)
            writers.forEach(Thread::join)
            running.set(false)
            engine.join()
            world.light.run()
            for (x in 0 until 16) for (y in 0 until 16) for (z in 0 until 16) {
                assertEquals(world.light.sky(x, y, z), expected.light.sky(x, y, z), "sky light at $x $y $z")
                assertEquals(world.height(x, z), expected.height(x, z), "source height at $x $z")
            }
        }
    }

    /** A chunk light task sets each section's status from its blocks (protocol/chunk-format 8.8) while block changes of another thread set it too (light/engine 3.1): a task never writes a status it read before such a change. */
    fun `section status of a light task and of block changes on another thread ends as the blocks are`() {
        val world = w()
        val heights = (DIMENSION.minSection..DIMENSION.maxSection).filter { it != 0 }
        val data = LightData(BitSet(), BitSet(), BitSet(), BitSet(), emptyList(), emptyList())
        val random = Random(1)
        repeat(300) { round ->
            val place = round % 2 == 0
            world.lightTasks.chunk(origin, data)
            val task = Thread({ world.lightTasks.frame() }, "light task")
            task.start()
            LockSupport.parkNanos(random.nextLong(300_000L))
            synchronized(world.light) {
                for (height in heights) world[8, height * 16 + 8, 8] = if (place) STONE else null
            }
            task.join()
            for (height in heights) assertEquals(world.light.block.nonEmpty(key(0, height, 0)), place, "status of section $height in round $round")
        }
    }

    /** A running engine looks chunks up, so clearing the world must not keep it from them while it waits for the engine. */
    fun `world clear waits for a running engine without the world lock`() {
        val world = w()
        var error: Throwable? = null
        val engine = Thread({
            try {
                world.whileRunning({ world.clear() }) { world.chunks[origin] }
            } catch (thrown: Throwable) {
                error = thrown
            }
        }, "light engine")
        engine.isDaemon = true
        engine.start()
        engine.join(20000)
        assertFalse(engine.isAlive, "world clear and the light engine deadlock")
        error?.let { throw it }
        assertNull(world.chunks[origin])
        assertFalse(world.light.isLit(0, 0))
    }
}
