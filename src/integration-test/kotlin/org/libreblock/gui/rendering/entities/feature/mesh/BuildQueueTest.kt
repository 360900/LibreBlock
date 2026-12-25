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
package org.libreblock.gui.rendering.entities.feature.mesh

import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

@Test(groups = ["entity_renderer", "rendering"])
class BuildQueueTest {
    private val time = TestTimeSource()

    private fun queue() = BuildQueue(10.milliseconds, 1, time)

    /** One frame in which everything [waiting] asks and each build takes 1 ms. */
    private fun BuildQueue.frame(waiting: Collection<Int>, urgent: (Int) -> Boolean = { true }): List<Int> {
        val built = ArrayList<Int>()
        collect()
        for (entry in waiting) submit(entry.toDouble(), urgent(entry)) { built += entry; time += 1.milliseconds }
        assertEquals(work(), built.size)
        return built
    }

    fun `the nearest are built first, from the first frame on`() {
        val queue = queue()
        val waiting = (0 until 35).map { it * 17 % 35 }.toMutableList()
        val frames = ArrayList<List<Int>>()
        while (waiting.isNotEmpty()) {
            val built = queue.frame(waiting)
            waiting -= built.toSet()
            frames += built
        }
        assertEquals(frames, (0 until 35).chunked(10))
    }

    fun `a slow build still comes through`() {
        val queue = queue()
        val built = ArrayList<Int>()
        queue.collect()
        for (entry in 0..1) queue.submit(entry.toDouble(), true) { built += entry; time += 50.milliseconds }
        queue.work()
        assertEquals(built, listOf(0))
    }

    fun `animations never hold back what is missing`() {
        val built = queue().frame((0 until 40).toList()) { it >= 35 }
        assertEquals(built, listOf(35, 36, 37, 38, 39, 0, 1, 2, 3, 4))
    }

    fun `builds outside of a frame run at once`() {
        val queue = queue()
        var built = 0
        queue.submit(0.0, true) { built++ }
        assertEquals(built, 1)
        queue.collect()
        queue.submit(0.0, true) { built++ }
        assertEquals(built, 1)
        queue.work()
        assertEquals(built, 2)
        queue.submit(0.0, true) { built++ }
        assertEquals(built, 3)
        assertEquals(queue.work(), 0)
    }

    fun `workers build everything once`() {
        val queue = BuildQueue(1.hours)
        val built = List(2000) { AtomicInteger() }
        queue.collect()
        for ((index, count) in built.withIndex()) queue.submit(index.toDouble(), true) { count.incrementAndGet() }
        assertEquals(queue.work(), built.size)
        assertTrue(built.all { it.get() == 1 })
    }
}
