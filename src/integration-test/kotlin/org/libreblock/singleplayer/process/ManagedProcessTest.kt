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

package org.libreblock.singleplayer.process

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Test(groups = ["singleplayer"])
class ManagedProcessTest {
    private fun java(): Path {
        return Path.of(System.getProperty("java.home"), "bin", if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java")
    }

    private fun start(root: Path, mode: String): ManagedProcess {
        val command = listOf(java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, mode)
        return ManagedProcess("child", command, root, root.resolve("session.log")).start()
    }

    private fun await(timeout: Duration = 10.seconds, condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            Thread.sleep(20)
        }
        return condition()
    }

    private fun alive(pid: Long): Boolean = ProcessHandle.of(pid).map { it.isAlive }.orElse(false)

    fun `writes stdin, tails the log and stops gracefully`() {
        val root = Files.createTempDirectory("libreblock-process")
        val process = start(root, "echo")
        try {
            assertNotNull(process.awaitLine(10.seconds) { it.contains("ready") })

            process.writeLine("hello")
            assertNotNull(process.awaitLine(10.seconds) { it.contains("line:hello") })

            process.stop("stop")

            assertEquals(ProcessState.STOPPED, process.state)
            assertEquals(0, process.exitCode)
            assertTrue(process.lines().any { it.contains("stopped") })
            val log = Files.readString(root.resolve("session.log"))
            assertTrue(log.contains("[child] ready"))
            assertTrue(log.contains("[child] line:hello"))
        } finally {
            process.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `a process that must not be killed outlives stop, kill and close`() {
        val root = Files.createTempDirectory("libreblock-process")
        val command = listOf(java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "hang")
        val unkillable = AtomicBoolean(true)
        val process = ManagedProcess("child", command, root, root.resolve("session.log"), unkillable = unkillable::get).start()
        try {
            assertNotNull(process.awaitLine(30.seconds) { it.contains("ready") })
            process.stop("stop", graceful = 100.milliseconds, terminate = 100.milliseconds, force = 100.milliseconds)
            process.kill()
            process.close()
            assertFalse(process.awaitExit(1.seconds))

            unkillable.set(false)
            process.close()
            assertFalse(process.isAlive)
        } finally {
            unkillable.set(false)
            process.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `asking a process that just ended prints no error`() {
        val root = Files.createTempDirectory("libreblock-process")
        val process = start(root, "crash")
        val previous = System.err
        val printed = ByteArrayOutputStream()
        try {
            assertTrue(process.awaitExit(10.seconds))
            System.setErr(PrintStream(printed, true))
            process.ask("stop")
            assertEquals(printed.toString(), "")
        } finally {
            System.setErr(previous)
            process.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `reports a crash`() {
        val root = Files.createTempDirectory("libreblock-process")
        val process = start(root, "crash")
        try {
            assertTrue(process.awaitExit(10.seconds))

            assertEquals(ProcessState.CRASHED, process.state)
            assertEquals(7, process.exitCode)
            assertTrue(process.lines().any { it.contains("simulated crash") })
        } finally {
            process.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `stops on a terminate signal when stdin is not used`() {
        val root = Files.createTempDirectory("libreblock-process")
        val process = start(root, "echo")
        try {
            assertNotNull(process.awaitLine(10.seconds) { it.contains("ready") })

            process.stop(input = null, graceful = 100.milliseconds, terminate = 10.seconds)

            assertFalse(process.isAlive)
            assertEquals(ProcessState.STOPPED, process.state)
        } finally {
            process.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `forced kill leaves no process behind`() {
        val root = Files.createTempDirectory("libreblock-process")
        val process = start(root, "hang")
        try {
            assertNotNull(process.awaitLine(10.seconds) { it.contains("ready") })
            val pid = process.pid
            assertTrue(alive(pid))

            process.kill()

            assertFalse(process.isAlive)
            assertTrue(await { !alive(pid) })
            assertEquals(ProcessState.STOPPED, process.state)
        } finally {
            process.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `kills descendants on a graceful stop`() {
        val root = Files.createTempDirectory("libreblock-process")
        val process = start(root, "tree")
        var descendant = -1L
        try {
            val line = process.awaitLine(10.seconds) { it.contains("descendant:") }
            descendant = requireNotNull(line).substringAfter("descendant:").trim().toLong()
            assertTrue(await { alive(descendant) })

            process.stop("stop", graceful = 10.seconds)

            assertFalse(process.isAlive)
            assertTrue(await { !alive(descendant) })
        } finally {
            process.close()
            if (descendant > 0 && alive(descendant)) ProcessHandle.of(descendant).ifPresent { it.destroyForcibly() }
            root.toFile().deleteRecursively()
        }
    }

    fun `await exit reports the timeout`() {
        val root = Files.createTempDirectory("libreblock-process")
        val process = start(root, "hang")
        try {
            assertNotNull(process.awaitLine(10.seconds) { it.contains("ready") })

            assertFalse(process.awaitExit(100.milliseconds))
            assertTrue(process.isAlive)
        } finally {
            process.close()
            root.toFile().deleteRecursively()
        }
    }
}
