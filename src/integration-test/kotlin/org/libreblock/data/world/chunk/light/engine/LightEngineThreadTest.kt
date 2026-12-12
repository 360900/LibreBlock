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
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.STONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.data
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.libreblock.data.world.positions.ChunkPosition
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.fail
import org.testng.annotations.Test
import java.lang.management.ManagementFactory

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

    /** Before a server view distance, a running engine looks chunks up through the world lock, so clearing the world must not hold it while it waits for the engine. */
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
