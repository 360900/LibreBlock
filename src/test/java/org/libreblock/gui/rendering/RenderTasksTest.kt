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

package org.libreblock.gui.rendering

import de.bixilon.kutil.concurrent.queue.Queue
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RenderTasksTest {
    private val queue = Queue()
    private val tasks = RenderTasks(queue)

    private fun submit(action: () -> Unit): CompletableFuture<Boolean> {
        val result = CompletableFuture.supplyAsync { tasks.run(action) }
        while (queue.size == 0 && !result.isDone) Thread.onSpinWait()
        return result
    }

    @Test
    fun `runs the action when the loop works the queue`() {
        var ran = 0
        val result = submit { ran++ }
        queue.work()
        assertTrue(result.get(10, TimeUnit.SECONDS))
        assertEquals(1, ran)
    }

    @Test
    fun `stopping releases a waiting caller without running its action`() {
        var ran = 0
        val result = submit { ran++ }
        tasks.stop()
        assertFalse(result.get(10, TimeUnit.SECONDS))
        queue.work()
        assertEquals(0, ran)
    }

    @Test
    fun `refuses actions after the loop stopped`() {
        tasks.stop()
        var ran = 0
        assertTrue(tasks.isStopped)
        assertFalse(tasks.run { ran++ })
        assertEquals(0, queue.size)
        assertEquals(0, ran)
    }

    @Test
    fun `rethrows what the action threw`() {
        val result = submit { throw IllegalArgumentException("attach failed") }
        queue.work()
        val error = assertFailsWith<ExecutionException> { result.get(10, TimeUnit.SECONDS) }
        assertTrue(error.cause is IllegalArgumentException)
    }
}
