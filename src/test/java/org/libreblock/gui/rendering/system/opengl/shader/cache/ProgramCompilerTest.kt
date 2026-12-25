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

package org.libreblock.gui.rendering.system.opengl.shader.cache

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.libreblock.gui.rendering.system.window.SharedContext
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Timeout(10)
class ProgramCompilerTest {
    private class Context : SharedContext {
        @Volatile var bound: Thread? = null
        @Volatile var user: Thread? = null
        @Volatile var destroyed = false

        override fun bind() {
            bound = Thread.currentThread()
            user = bound
        }

        override fun unbind() {
            assertEquals(bound, Thread.currentThread())
            bound = null
        }

        override fun destroy() {
            assertNull(bound)
            destroyed = true
        }
    }

    private fun source(code: String) = ProgramSource(listOf(ProgramSource.Stage(1, code)))
    private fun await(condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            assertTrue(System.nanoTime() < end, "not reached in time")
            Thread.sleep(1)
        }
    }

    @Test
    fun `programs link on the thread of a shared context`() {
        val context = Context()
        var attached: Thread? = null
        var built: Thread? = null
        val compiler = ProgramCompiler(listOf(context), { attached = Thread.currentThread() }, { built = Thread.currentThread(); it.stages.single().code.length }, { error("deleted $it") })
        try {
            val job = compiler.submit(source("abc"))
            await { job.done }
            assertEquals(3, compiler.take(job))
            assertNotEquals(Thread.currentThread(), assertNotNull(built))
            assertEquals(built, attached)
            assertEquals(built, context.user)
        } finally {
            compiler.close()
        }
        assertTrue(context.destroyed)
    }

    @Test
    fun `another object is made on a thread of the compiler before the programs that wait`() {
        val resume = CountDownLatch(1)
        val order = Collections.synchronizedList(ArrayList<String>())
        val compiler = ProgramCompiler(listOf(Context()), { resume.await() }, { order += it.stages.single().code; 1 }, {})
        try {
            val job = compiler.submit(source("program"))
            var made: Int? = null
            val waiting = Thread { made = compiler.run { order += "object"; 7 } }.apply { start() }
            await { waiting.state == Thread.State.WAITING }
            resume.countDown()
            waiting.join()
            await { job.done }
            assertEquals(7, made)
            assertEquals(listOf("object", "program"), order.toList())
            assertNull(compiler.run { throw IllegalStateException("synthetic") })
        } finally {
            compiler.close()
        }
    }

    @Test
    fun `without a usable context no other object is made`() {
        val compiler = ProgramCompiler(listOf(Context()), { throw IllegalStateException("synthetic") }, { 1 }, {})
        try {
            assertNull(compiler.run { 7 })
        } finally {
            compiler.close()
        }
    }

    @Test
    fun `a failed program is null and the thread goes on`() {
        val compiler = ProgramCompiler(listOf(Context()), {}, { if (it.stages.single().code == "bad") throw IllegalStateException("synthetic") else 5 }, {})
        try {
            val bad = compiler.submit(source("bad"))
            val good = compiler.submit(source("good"))
            await { good.done }
            assertNull(compiler.take(bad))
            assertTrue(bad.started)
            assertEquals(5, compiler.take(good))
        } finally {
            compiler.close()
        }
    }

    /** Mesa can create a context that can not be made current */
    @Test
    fun `without a usable context every job ends without a program`() {
        for (threads in 1..3) {
            val resume = CountDownLatch(1)
            val contexts = List(threads) { Context() }
            val compiler = ProgramCompiler(contexts, { resume.await(); throw IllegalStateException("synthetic") }, { error("built") }, { error("deleted $it") })
            try {
                val queued = List(5) { compiler.submit(source("queued $it")) } + assertNotNull(compiler.start { error("made") })
                assertTrue(queued.none { it.done })
                resume.countDown()
                await { queued.all { it.done } }
                for (job in queued) assertNull(compiler.take(job))
                assertTrue(queued.none { it.started }) // not refused by the GPU
                val later = compiler.submit(source("later"))
                assertTrue(later.done)
                assertNull(compiler.take(later))
            } finally {
                compiler.close()
            }
            assertTrue(contexts.all { it.destroyed })
        }
    }

    @Test
    fun `the other threads go on without one that has no context`() {
        val attached = AtomicInteger()
        val compiler = ProgramCompiler(List(3) { Context() }, { if (attached.getAndIncrement() < 2) throw UnsatisfiedLinkError("synthetic") }, { it.stages.single().code.length }, {})
        try {
            await { attached.get() == 3 }
            val jobs = List(5) { compiler.submit(source("a".repeat(it + 1))) }
            await { jobs.all { it.done } }
            assertEquals(listOf(1, 2, 3, 4, 5), jobs.map { compiler.take(it) })
        } finally {
            compiler.close()
        }
    }

    @Test
    fun `other objects are made before the queued programs`() {
        val hold = CountDownLatch(1)
        val order = Collections.synchronizedList(ArrayList<String>())
        val compiler = ProgramCompiler(listOf(Context()), {}, { order += it.stages.single().code; if (it.stages.single().code == "first") hold.await(); 1 }, {})
        try {
            compiler.submit(source("first"))
            await { order.size == 1 }
            val program = compiler.submit(source("second"))
            val started = assertNotNull(compiler.start { order += "object"; 7 })
            assertTrue(!started.done)
            hold.countDown()
            await { program.done }
            assertEquals(listOf("first", "object", "second"), order.toList())
            assertEquals(7, compiler.take(started))
        } finally {
            compiler.close()
        }
        assertNull(ProgramCompiler(emptyList(), {}, { 1 }, {}).start { 1 })
    }

    @Test
    fun `an error in a link does not end the thread`() {
        val compiler = ProgramCompiler(listOf(Context()), {}, { if (it.stages.single().code == "bad") throw StackOverflowError("synthetic") else 5 }, {})
        try {
            val bad = compiler.submit(source("bad"))
            val good = compiler.submit(source("good"))
            await { good.done }
            assertNull(compiler.take(bad))
            assertEquals(5, compiler.take(good))
        } finally {
            compiler.close()
        }
    }

    @Test
    fun `closing leaves the context of a link that does not end`() {
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val contexts = List(2) { Context() }
        val compiler = ProgramCompiler(contexts, {}, { entered.countDown(); while (resume.count > 0) Thread.onSpinWait(); 5 }, {})
        val stuck = compiler.submit(source("stuck"))
        entered.await()
        compiler.close()
        assertEquals(1, contexts.count { it.destroyed })
        assertNotNull(contexts.single { !it.destroyed }.bound)
        resume.countDown()
        await { stuck.done && contexts.all { it.bound == null } }
    }

    @Test
    fun `a program nobody wants is deleted or never starts`() {
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val built = AtomicInteger()
        val deleted = Collections.synchronizedList(ArrayList<Int>())
        val compiler = ProgramCompiler(listOf(Context()), {}, { entered.countDown(); resume.await(); built.incrementAndGet() }, { deleted += it })
        try {
            val running = compiler.submit(source("running"))
            val waiting = compiler.submit(source("waiting"))
            val taken = compiler.submit(source("taken"))
            entered.await()
            compiler.discard(running)
            compiler.discard(waiting)
            assertNull(compiler.take(taken), "links on the caller instead of waiting for a turn")
            resume.countDown()
            await { deleted.isNotEmpty() }
            val last = compiler.submit(source("last"))
            await { last.done }
            compiler.discard(last)
            assertEquals(listOf(1, 2), deleted.toList())
            assertEquals(2, built.get())
        } finally {
            compiler.close()
        }
    }
}
