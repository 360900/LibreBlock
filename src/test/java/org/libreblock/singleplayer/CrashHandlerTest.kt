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

package org.libreblock.singleplayer

import com.sun.jna.LastErrorException
import com.sun.jna.NativeLibrary
import com.sun.jna.Platform
import com.sun.jna.platform.win32.Kernel32Util
import org.junit.jupiter.api.Test
import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class CrashHandlerTest {
    @Test
    fun `classifies known failure logs`() {
        assertEquals(CrashKind.BIND_CONFLICT, CrashHandler.classify(listOf("Address already in use"), 1))
        assertEquals(CrashKind.OUT_OF_MEMORY, CrashHandler.classify(listOf("java.lang.OutOfMemoryError: Java heap space"), 1))
        assertEquals(CrashKind.PANIC, CrashHandler.classify(listOf("[12:00:00] [Server thread/FATAL]: Encountered an unexpected exception"), 1))
        assertEquals(CrashKind.PANIC, CrashHandler.classify(listOf("Exception in thread \"main\" java.lang.RuntimeException: Failed to setup fabric server"), 1))
        assertEquals(CrashKind.EXIT_WITHOUT_STOP, CrashHandler.classify(emptyList(), 0))
        assertEquals(CrashKind.UNKNOWN, CrashHandler.classify(emptyList(), 1))
    }

    @Test
    fun `a data pack failure is not retried`() {
        val lines = listOf(
            "[13:36:41] [ServerMain/WARN]: Failed to load datapacks, can't proceed with server load. You can either fix your datapacks or reset to vanilla with --safeMode",
            "java.util.concurrent.ExecutionException: registry loading failed",
        )
        assertEquals(CrashKind.DATA_PACKS, CrashHandler.classify(lines, 1))
        assertEquals(false, CrashKind.DATA_PACKS.retryable)
        assertEquals(false, CrashKind.UPGRADE.retryable)
    }

    @Test
    fun `disk-full errors are identified from their native cause`() {
        val reason = DiskSpaceFailure.reasons.first()
        val failure = IOException("Could not copy a file", FileSystemException("world/part", null, reason))
        assertEquals(CrashKind.DISK_SPACE, CrashHandler.classify(emptyList(), 1, failure))
        assertEquals(CrashKind.DISK_SPACE, CrashHandler.classify(listOf("[server] Caused by: java.nio.file.FileSystemException: world/part: $reason"), 1))
        assertEquals(CrashKind.DISK_SPACE, CrashHandler.classify(listOf("java.io.IOException: $reason"), 1))
        assertEquals(CrashKind.UNKNOWN, CrashHandler.classify(listOf("An unrelated log line says $reason"), 1))
        assertEquals(CrashKind.UNKNOWN, CrashHandler.classify(listOf("[server] [12:00:00] [Server thread/INFO]: System chat: java.io.IOException: $reason"), 1))
        assertEquals(CrashKind.UNKNOWN, CrashHandler.classify(listOf("java.nio.file.FileSystemException: $reason: Permission denied"), 1))
        assertEquals("server ran out of disk space", CrashKind.DISK_SPACE.text.english)
        assertEquals("Free some space before retrying.", CrashKind.DISK_SPACE.hint.english)
        assertEquals(false, CrashKind.DISK_SPACE.retryable)
    }

    @Test
    fun `an exhausted disk quota is a disk space failure in both processes`() {
        val quota = when {
            Platform.isWindows() -> 1295
            Platform.isMac() -> 69
            else -> 122
        }
        val reason = if (Platform.isWindows()) Kernel32Util.formatMessage(quota)
        else NativeLibrary.getInstance(Platform.C_LIBRARY_NAME).getFunction("strerror").invokeString(arrayOf(quota), false)
        assertEquals(CrashKind.DISK_SPACE, CrashHandler.classify(emptyList(), 1, LastErrorException(quota)))
        assertEquals(CrashKind.DISK_SPACE, CrashHandler.classify(emptyList(), 1, FileSystemException("world/part", null, reason)))
        assertEquals(CrashKind.DISK_SPACE, CrashHandler.classify(listOf("Caused by: java.nio.file.FileSystemException: world/part: ${reason.trim()}"), 1))
    }

    @Test
    fun `writes the last log lines and diagnostics`() {
        val root = Files.createTempDirectory("libreblock-crash")
        try {
            val time = Instant.fromEpochMilliseconds(1700000000000)
            val handler = CrashHandler(clock = { time })
            val lines = (1..250).map { "line $it" }

            val report = handler.capture(
                directory = root,
                world = WORLD,
                component = "server",
                exitCode = 7,
                uptime = 12.seconds,
                sourceLog = root.resolve("logs/server.log"),
                lines = lines,
                kind = CrashKind.PANIC,
            )

            assertEquals(CrashKind.PANIC, report.kind)
            assertEquals(7, report.exitCode)
            assertEquals(200, report.tail.size)
            assertEquals("line 51", report.tail.first())
            assertEquals("line 250", report.tail.last())
            assertTrue(Files.isRegularFile(report.logFile))
            val content = Files.readString(report.logFile)
            assertTrue(content.contains("world=$WORLD"))
            assertTrue(content.contains("kind=PANIC"))
            assertTrue(content.contains("exit=7"))
            assertTrue(content.contains("line 250"))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `keeps only the newest crash logs`() {
        val root = Files.createTempDirectory("libreblock-crash")
        try {
            var now = 1700000000000
            val handler = CrashHandler(clock = { Instant.fromEpochMilliseconds(now) }, retain = 2)
            repeat(4) {
                handler.capture(root, WORLD, "server", 1, 1.seconds, null, emptyList(), CrashKind.PANIC)
                now += 1000
            }

            val files = Files.newDirectoryStream(root.resolve(CrashHandler.CRASH_DIR), "*.log").use { it.toList() }
            assertEquals(2, files.size)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    companion object {
        private val WORLD = UUID.randomUUID()
    }
}
