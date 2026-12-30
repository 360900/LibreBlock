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

package org.libreblock.gui.rendering.profiling

import de.bixilon.kutil.concurrent.queue.Queue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProfilingSourcesTest {
    @Test
    fun `single thread executor lets its core thread time out`() {
        val executor = ProfilingSources.newSingleThreadExecutor("Core timeout probe") { Thread(it, "Core timeout probe").apply { isDaemon = true } }
        try {
            val pool = executor as ThreadPoolExecutor
            assertTrue(pool.allowsCoreThreadTimeOut())
            pool.setKeepAliveTime(50, TimeUnit.MILLISECONDS)
            val started = CountDownLatch(1)
            val thread = AtomicReference<Thread>()
            executor.execute {
                thread.set(Thread.currentThread())
                started.countDown()
            }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            val worker = assertNotNull(thread.get())
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (worker.isAlive && System.nanoTime() < deadline) Thread.sleep(10)
            assertFalse(worker.isAlive)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `snapshot prunes dead sources`() {
        var queue: Queue? = Queue()
        val weakSource = ProfilingSources.taskLoop("Weak probe", queue!!)
        assertTrue(ProfilingSources.snapshot().any { it === weakSource })
        queue = null
        for (attempt in 0 until 50) {
            if (ProfilingSources.snapshot().none { it === weakSource }) break
            System.gc()
            Thread.sleep(20)
        }
        assertFalse(ProfilingSources.snapshot().any { it === weakSource })

        val executor = ProfilingSources.newSingleThreadExecutor("Prune probe") { Thread(it, "Prune probe").apply { isDaemon = true } }
        val shutdownSource = ProfilingSources.snapshot().single { it.column == "Prune probe-queue-size" }
        executor.shutdownNow()
        assertFalse(ProfilingSources.snapshot().any { it === shutdownSource })
        val sources = ProfilingSources::class.java.getDeclaredField("sources").apply { isAccessible = true }.get(ProfilingSources) as List<*>
        assertFalse(sources.any { it === shutdownSource })
    }

    @Test
    fun `a new source drops those that ended`() {
        val field = ProfilingSources::class.java.getDeclaredField("sources").apply { isAccessible = true }
        repeat(20) { ProfilingSources.newSingleThreadExecutor("Ended probe") { Thread(it) }.shutdownNow() }
        val last = ProfilingSources.newSingleThreadExecutor("Last probe") { Thread(it) }
        try {
            val columns = (field.get(ProfilingSources) as List<*>).map { (it as ProfilingSources.Source).column }
            assertFalse("Ended probe-queue-size" in columns)
            assertTrue("Last probe-queue-size" in columns)
        } finally {
            last.shutdownNow()
        }
    }
}
