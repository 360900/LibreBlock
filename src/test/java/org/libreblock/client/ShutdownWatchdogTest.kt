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

package org.libreblock.client

import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShutdownWatchdogTest {

    @Test
    fun `watchdog constants`() {
        assertEquals(15000L, ShutdownWatchdog.TIMEOUT_MS)
        assertEquals(-8, ShutdownWatchdog.EXIT_CODE)
    }

    @Test
    fun `watchdog runs its action on a daemon thread after the delay`() {
        val done = CountDownLatch(1)
        val thread = ShutdownWatchdog.start("test watchdog", 10) { done.countDown() }
        assertTrue(thread.isDaemon)
        assertTrue(done.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun `an interrupted watchdog does nothing`() {
        val done = CountDownLatch(1)
        val thread = ShutdownWatchdog.start("test watchdog", 60000) { done.countDown() }
        thread.interrupt()
        thread.join(5000)
        assertFalse(thread.isAlive)
        assertEquals(1L, done.count)
    }

    @Test
    fun `the shutdown watchdog writes a crash report`(@TempDir folder: File) {
        val report = ShutdownWatchdog.report(folder)!!
        assertEquals(folder, report.parentFile)
        assertTrue(report.name.startsWith("crash-"))
        assertTrue(ShutdownWatchdog.NOT_EXITED in report.readText())
    }

    @Test
    fun `a closed client exits the process under the watchdog`() {
        assertEquals(null, ShutdownWatchdog.closed { error("disabled watchdogs do not exit") })
        var exited = false
        ShutdownWatchdog.enabled = true
        try {
            val watchdog = ShutdownWatchdog.closed { exited = true }!!
            assertTrue(watchdog.isAlive)
            watchdog.interrupt()
            watchdog.join(5000)
        } finally {
            ShutdownWatchdog.enabled = false
        }
        assertTrue(exited)
    }

    @Test
    fun `a closed client lets a queued io write finish before it exits`() {
        val written = AtomicBoolean()
        var exited: Boolean? = null
        ShutdownWatchdog.enabled = true
        try {
            DefaultIOPool += ThreadPoolRunnable(forcePool = true) {
                Thread.sleep(300)
                written.set(true)
            }
            val watchdog = ShutdownWatchdog.closed { exited = written.get() }!!
            watchdog.interrupt()
            watchdog.join(5000)
        } finally {
            ShutdownWatchdog.enabled = false
        }
        assertEquals(true, exited)
    }

    @Test
    fun `the halt watchdog already runs while the pools finish their tasks`() {
        val watching = AtomicBoolean()
        ShutdownWatchdog.enabled = true
        try {
            DefaultIOPool += ThreadPoolRunnable(forcePool = true) {
                Thread.sleep(300)
                watching.set(Thread.getAllStackTraces().keys.any { it.name == "Shutdown watchdog" && it.isAlive })
            }
            val watchdog = ShutdownWatchdog.closed {}!!
            watchdog.interrupt()
            watchdog.join(5000)
        } finally {
            ShutdownWatchdog.enabled = false
        }
        assertTrue(watching.get())
    }

    @Test
    fun `tests and tools never start the watchdogs`() {
        assertFalse(ShutdownWatchdog.enabled)
    }
}
