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

package org.libreblock.client.resourcepack

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Collections
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ReloadPipelineTest {
    @Test
    fun `prepares run in parallel off the main thread and apply sequentially in order`() {
        val pipeline = ReloadPipeline()
        val barrier = CyclicBarrier(2)
        val prepared = Collections.synchronizedList(mutableListOf<String>())
        val applied = mutableListOf<String>()
        val main = Thread.currentThread()
        val steps = listOf(
            pipeline.step({
                barrier.await(10, TimeUnit.SECONDS)
                assertTrue(Thread.currentThread() !== main)
                prepared += "a"
                "a"
            }) { applied += "a:$it" },
            pipeline.step({
                barrier.await(10, TimeUnit.SECONDS)
                assertTrue(Thread.currentThread() !== main)
                prepared += "b"
                "b"
            }) { applied += "b:$it" },
        )
        pipeline.prepare(steps)
        pipeline.apply(steps)
        assertEquals(setOf("a", "b"), prepared.toSet())
        assertEquals(listOf("a:a", "b:b"), applied)
        assertEquals(main, Thread.currentThread())
    }

    @Test
    fun `a failed preparation or apply fails the whole reload`() {
        val pipeline = ReloadPipeline()
        var applied = 0
        val prepare: () -> Unit = { throw IllegalStateException("prepare") }
        val failingPrepare = listOf(pipeline.step(prepare) { applied++ })
        assertThrows(IllegalStateException::class.java) { pipeline.prepare(failingPrepare) }
        assertEquals(0, applied)

        val failingApply = listOf(
            pipeline.step({ Unit }) { throw IllegalStateException("apply") },
            pipeline.step({ Unit }) { applied++ },
        )
        pipeline.prepare(failingApply)
        assertThrows(IllegalStateException::class.java) { pipeline.apply(failingApply) }
        assertEquals(0, applied)
    }

    @Test
    fun `every prepared and applied step is reported`() {
        val pipeline = ReloadPipeline()
        val prepared = AtomicInteger()
        val events = mutableListOf<String>()
        val steps = List(3) { index -> pipeline.step({ index }) { events += "apply $it" } }
        pipeline.prepare(steps) { prepared.incrementAndGet() }
        assertEquals(3, prepared.get())
        pipeline.apply(steps) { events += "start"; it(); events += "end" }
        assertEquals(List(3) { listOf("start", "apply $it", "end") }.flatten(), events)
    }

    private class Resource(private val name: String, private val closed: MutableList<String>) : AutoCloseable {
        override fun close() {
            closed += name
        }
    }

    @Test
    fun `failed steps discard prepared values without applying them`() {
        val pipeline = ReloadPipeline()
        val closed = Collections.synchronizedList(mutableListOf<String>())
        val applied = mutableListOf<String>()
        val failingPrepare: () -> Unit = { throw IllegalStateException("prepare") }
        val prepareSteps = listOf(
            pipeline.step({ Resource("first", closed) }) { applied += "first" },
            pipeline.step(failingPrepare) { applied += "failed" },
        )
        assertThrows(IllegalStateException::class.java) { pipeline.prepare(prepareSteps) }
        assertEquals(emptyList<String>(), applied)
        assertEquals(listOf("first"), closed)

        closed.clear()
        val applySteps = listOf(
            pipeline.step({ Resource("applied", closed) }) { applied += "applied" },
            pipeline.step({ Resource("failing", closed) }) { throw IllegalStateException("apply") },
            pipeline.step({ Resource("remaining", closed) }) { applied += "remaining" },
        )
        pipeline.prepare(applySteps)
        assertThrows(IllegalStateException::class.java) { pipeline.apply(applySteps) }
        assertEquals(listOf("applied"), applied)
        assertEquals(setOf("failing", "remaining"), closed.toSet())
    }
}
