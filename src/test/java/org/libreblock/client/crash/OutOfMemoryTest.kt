/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.crash

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalWorker
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.ObserverReference
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.RenderUtil
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.PrintStream
import java.lang.ref.Reference
import java.lang.ref.WeakReference
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Out-of-memory handling: the memory reserve and the release order (other/client-lifecycle-telemetry 8, other/gaps-9 statement 7) and the thread routing (other/gaps-9 statements 1.1, 1.3 and 1.8). */
class OutOfMemoryTest {

    @AfterEach
    fun clear() {
        ClientCrashes.enabled = false
        ClientCrashes.clear()
        ClientCrashes.release()
    }

    private fun enabled(block: () -> Unit) {
        ClientCrashes.enabled = true
        try {
            block()
        } finally {
            ClientCrashes.enabled = false
        }
    }

    private fun thrown() = runCatching { ClientCrashes.check() }.exceptionOrNull()

    @Test
    fun `recovery releases the reserve first, then halts the server, disconnects, collects and opens the screen`() {
        ClientCrashes.reserve()
        val steps = ArrayList<String>()
        RenderLoop.emergency(
            halt = { steps += "halt reserved=${ClientCrashes.reserved}" },
            disconnect = { steps += "disconnect" },
            gc = { steps += "gc" },
            open = { steps += "open" },
        )
        assertEquals(listOf("halt reserved=false", "disconnect", "gc", "open"), steps)
    }

    @Test
    fun `crash sequence releases the reserve before filling, then saves and stops`(@TempDir folder: File) {
        ClientCrashes.reserve()
        val steps = ArrayList<String>()
        val out = ByteArrayOutputStream()
        val report = CrashReport("Unexpected error", OutOfMemoryError("Java heap space"))
        val code = ClientCrashes.sequence(report, PrintStream(out), { steps += "fill reserved=${ClientCrashes.reserved}" }, { steps += "stop" }, folder)
        assertEquals(listOf("fill reserved=false", "stop"), steps)
        assertEquals(-1, code)
        assertTrue(report.file!!.readText().startsWith("---- LibreBlock Crash Report ----"))
        assertTrue(out.toString().contains("#@!@# Game crashed! Crash report saved to: #@!@# ${report.file!!.absolutePath}"))
    }

    @Test
    fun `crash sequence survives running out of memory in each step`(@TempDir folder: File) {
        val broken = PrintStream(object : OutputStream() {
            override fun write(b: Int) = throw OutOfMemoryError()
        })
        val report = CrashReport("Unexpected error", OutOfMemoryError())
        assertEquals(-1, ClientCrashes.sequence(report, broken, { throw OutOfMemoryError() }, { throw OutOfMemoryError() }, folder))
        assertEquals(-2, ClientCrashes.sequence(CrashReport("Unexpected error", OutOfMemoryError()), broken, {}, {}, File(folder, report.file!!.name)))
    }

    @Test
    fun `report text is bounded and keeps every section heading`(@TempDir folder: File) {
        val error = OutOfMemoryError("x".repeat(CrashReport.MAX_TRACE * 2))
        val report = CrashReport("Unexpected error", error)
        val value = "😀".repeat(32 * 1024)
        repeat(64) { report.section("Big $it")["Value"] = value }
        assertTrue(CrashReport.stackTrace(error, "Unexpected error").length <= CrashReport.MAX_TRACE)
        val text = report.text()
        assertTrue(text.length <= CrashReport.MAX_TEXT)
        assertTrue("java.lang.OutOfMemoryError" in text)
        for (index in 0 until 64) assertTrue("-- Big $index --\nDetails:" in text)
        assertTrue("-- System Details --\nDetails:" in text)
        assertTrue(ClientCrashes.save(report, folder)?.isFile == true)
    }

    @Test
    fun `details that fill the report leave room for the main trace`() {
        val error = OutOfMemoryError("Java heap space")
        val report = CrashReport("Unexpected error", error)
        repeat(64) { report.section("Big $it")["Value"] = "x".repeat(32 * 1024) }
        val text = report.text()
        assertTrue(text.length <= CrashReport.MAX_TEXT)
        for (frame in error.stackTrace) assertTrue("\tat $frame" in text)
        for (index in 0 until 64) assertTrue("-- Big $index --\nDetails:" in text)
    }

    @Test
    fun `long traces are shortened before later section details are lost`() {
        val error = OutOfMemoryError("Java heap space")
        val report = CrashReport("Unexpected error", error)
        val frame = StackTraceElement("LongClass".repeat(1024), "method", "File.kt", 42)
        val frames = Array(128) { frame }
        error.stackTrace = frames
        repeat(8) { index ->
            report.section("Section $index").apply {
                this.frames = frames
                this["Value"] = "Section detail $index"
            }
        }
        val text = report.text()
        assertTrue(text.length <= CrashReport.MAX_TEXT)
        assertTrue("java.lang.OutOfMemoryError: Java heap space" in text)
        for (index in 0 until 8) assertTrue("-- Section $index --\nDetails:\n\tValue: Section detail $index" in text)
        assertTrue(text.endsWith("-- System Details --\nDetails:\n\tLibreBlock Version: ${report.system["LibreBlock Version"]}\n\tLibreBlock Version ID: ${report.system["LibreBlock Version ID"]}"))
    }

    @Test
    fun `first out-of-memory error in the main loop recovers, a second one or any other error crashes`() {
        assertTrue(RenderLoop.recovers(OutOfMemoryError(), recovering = false))
        assertFalse(RenderLoop.recovers(OutOfMemoryError(), recovering = true))
        assertFalse(RenderLoop.recovers(StackOverflowError(), recovering = false))
        assertFalse(RenderLoop.recovers(ReportedException(CrashReport("Exception in world tick", OutOfMemoryError())), recovering = false))
    }

    @Test
    fun `fatal error on a network thread reaches the main loop as it is`() = enabled {
        val oom = OutOfMemoryError("Java heap space")
        assertFalse(ClientCrashes.forward(RuntimeException(oom)))
        assertTrue(ClientCrashes.forward(oom))
        assertTrue(ClientCrashes.forward(OutOfMemoryError("later")))
        val thrown = thrown()
        assertSame(oom, thrown)
        assertTrue(RenderLoop.recovers(thrown!!, recovering = false))
        assertNull(thrown())
    }

    @Test
    fun `while recovering only a forwarded fatal error is thrown, a stored crash waits for the next task run`() = enabled {
        ClientCrashes.relayWorker(Thread("Worker#1"), OutOfMemoryError("worker"))
        assertNull(runCatching { ClientCrashes.check(tasks = false) }.exceptionOrNull())
        val second = OutOfMemoryError("second")
        ClientCrashes.forward(second)
        val thrown = runCatching { ClientCrashes.check(tasks = false) }.exceptionOrNull()
        assertSame(second, thrown)
        assertFalse(RenderLoop.recovers(thrown!!, recovering = true))
        assertEquals("Exception on worker thread", (thrown() as ReportedException).report.title)
    }

    @Test
    fun `a forwarded error of the session the recovery left is dropped`() = enabled {
        ClientCrashes.forward(OutOfMemoryError("same exhaustion, network thread"))
        ClientCrashes.dropForwarded()
        assertNull(runCatching { ClientCrashes.check(tasks = false) }.exceptionOrNull())
    }

    @Test
    fun `only fatal error kinds are handed to the main loop`() = enabled {
        assertTrue(ClientCrashes.fatalKind(OutOfMemoryError()))
        assertTrue(ClientCrashes.fatalKind(StackOverflowError()))
        assertFalse(ClientCrashes.fatalKind(IllegalStateException()))
        assertFalse(ClientCrashes.forward(IllegalStateException()))
        assertNull(thrown())
    }

    @Test
    fun `network errors stay on the connection outside the real client`() {
        assertFalse(ClientCrashes.forward(OutOfMemoryError()))
        assertNull(thrown())
    }

    @Test
    fun `any error on a worker thread is relayed as a crash`() = enabled {
        val thread = Thread("Worker#3")
        val ordinary = IllegalStateException("ordinary")
        ClientCrashes.poolError(thread, ordinary)
        val relayed = (thrown() as ReportedException).report
        assertEquals("Exception on worker thread", relayed.title)
        assertSame(ordinary, relayed.error)
        assertEquals("Worker#3", relayed.sections.single { it.title == "ThreadInfo" }["Name"])
        ClientCrashes.clear()
        val oom = OutOfMemoryError("Java heap space")
        ClientCrashes.poolError(thread, oom)
        val report = (thrown() as ReportedException).report
        assertEquals("Exception on worker thread", report.title)
        assertSame(oom, report.error)
        assertEquals("Worker#3", report.sections.single { it.title == "ThreadInfo" }["Name"])
        assertFalse(RenderLoop.recovers(thrown()!!, recovering = false))
    }

    @Test
    fun `worker pool routes its uncaught out-of-memory error`() = enabled {
        val previous = DefaultThreadPool.errorHandler
        DefaultThreadPool.errorHandler = ClientCrashes::poolError
        try {
            val oom = OutOfMemoryError("worker")
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { throw oom }
            var thrown: Throwable? = null
            val end = System.nanoTime() + 10_000_000_000
            while (thrown == null && System.nanoTime() < end) {
                Thread.sleep(5)
                thrown = thrown()
            }
            val report = (thrown as ReportedException).report
            assertSame(oom, report.error)
            assertTrue(report.sections.single { it.title == "ThreadInfo" }["Name"]!!.startsWith("Worker#"))
        } finally {
            DefaultThreadPool.errorHandler = previous
        }
    }

    @Test
    fun `frame work failing on the pool never leaves the frame waiting and its fatal error reaches the main loop`() = enabled {
        val oom = OutOfMemoryError("prepare")
        val latch = SimpleLatch(1)
        Thread { runCatching { RenderUtil.handOver({ latch.dec() }) { throw oom } } }.start()
        val thrown = assertTimeoutPreemptively<Throwable?>(Duration.ofSeconds(10)) { runCatching { RenderUtil.awaitAsync(latch) }.exceptionOrNull() }
        assertSame(oom, thrown)
        assertTrue(RenderLoop.recovers(thrown!!, recovering = false))
    }

    @Test
    fun `frame work hands its fatal error over once, not again after the main loop took it`() = enabled {
        val oom = OutOfMemoryError("prepare")
        var taken: Throwable? = null
        val again = runCatching { RenderUtil.handOver({ taken = thrown() }) { throw oom } }.exceptionOrNull()
        assertSame(oom, taken)
        assertNull(again) // the pool task would forward it a second time
    }

    @Test
    fun `only one of two threads takes a forwarded error`() = enabled {
        val rounds = 200000
        val oom = OutOfMemoryError("frame")
        val arrived = AtomicInteger()
        val taken = AtomicInteger()
        fun meet(count: Int) { // spinning: a barrier wakes the threads too far apart
            arrived.incrementAndGet()
            while (arrived.get() < count) Thread.onSpinWait()
        }
        val threads = List(2) { index ->
            Thread {
                for (round in 0 until rounds) {
                    if (index == 0) ClientCrashes.forward(oom)
                    meet(round * 4 + 2)
                    if (runCatching { ClientCrashes.check(tasks = false) }.isFailure) taken.incrementAndGet()
                    meet(round * 4 + 4)
                }
            }.apply { start() }
        }
        for (thread in threads) thread.join()
        assertEquals(rounds, taken.get())
    }

    @Test
    fun `frame work failing with an ordinary exception releases the frame and keeps it running`() = enabled {
        val latch = SimpleLatch(1)
        Thread { runCatching { RenderUtil.handOver({ latch.dec() }) { throw IllegalStateException() } } }.start()
        assertTimeoutPreemptively(Duration.ofSeconds(10)) { RenderUtil.awaitAsync(latch) }
    }

    @Test
    fun `a thread ended by a fatal error hands it to the main loop`() = enabled {
        val oom = OutOfMemoryError("event loop")
        val thread = Thread { throw oom }
        thread.setUncaughtExceptionHandler(ClientCrashes::uncaught)
        thread.start()
        thread.join()
        val thrown = runCatching { ClientCrashes.check(tasks = false) }.exceptionOrNull()
        assertSame(oom, thrown)
        assertTrue(RenderLoop.recovers(thrown!!, recovering = false))
    }

    @Test
    fun `a worker whose error handler runs out of memory still finishes`() {
        val worker = UnconditionalWorker(errorHandler = { throw OutOfMemoryError("handler") })
        worker.add { _: AbstractLatch? -> throw OutOfMemoryError("task") }
        worker.add { _: AbstractLatch? -> }
        assertTimeoutPreemptively(Duration.ofSeconds(10)) { worker.work() }
    }

    @Test
    fun `an observer failing while memory is exhausted leaves its property usable`() {
        val owner = Any()
        val property = DataObserver(0)
        property += ObserverReference<(Int) -> Unit>(WeakReference(owner), 0) { throw object : Error() { override fun printStackTrace() = throw OutOfMemoryError() } }
        assertTrue(runCatching { property.set(1) }.exceptionOrNull() is OutOfMemoryError)
        assertTimeoutPreemptively(Duration.ofSeconds(10)) {
            property.minusAssign(0)
            property.set(2)
        }
        assertEquals(2, property.get())
        Reference.reachabilityFence(owner)
    }

    @Test
    fun `relayed errors keep a bounded number of suppressed errors`() {
        val first = OutOfMemoryError("first")
        ClientCrashes.relayWorker(Thread("Worker#0"), first)
        repeat(20) { ClientCrashes.relayWorker(Thread("Worker#1"), OutOfMemoryError("$it")) }
        assertEquals(ClientCrashes.MAX_SUPPRESSED, first.suppressed.size)
        assertEquals((0 until ClientCrashes.MAX_SUPPRESSED).map { "$it" }, first.suppressed.map { it.message })
    }

    @Test
    fun `relaying the same error twice keeps it once`() = enabled {
        val error = OutOfMemoryError("same")
        ClientCrashes.relay(CrashReport("first", error))
        ClientCrashes.relay(CrashReport("second", error))
        val report = (thrown() as ReportedException).report
        assertSame(error, report.error)
        assertTrue(error.suppressed.isEmpty())
    }
}
