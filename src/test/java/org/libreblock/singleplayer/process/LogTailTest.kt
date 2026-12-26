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

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LogTailTest {
    @Test
    fun `keeps only the newest lines in the ring buffer`() {
        val root = Files.createTempDirectory("libreblock-log-tail")
        try {
            val file = root.resolve("session.log")
            val log = LogTail("server", file, capacity = 3)
            try {
                for (line in listOf("one", "two", "three", "four", "five")) log.append(line)

                assertEquals(listOf("[server] three", "[server] four", "[server] five"), log.lines())
                assertEquals(
                    listOf("[server] one", "[server] two", "[server] three", "[server] four", "[server] five"),
                    Files.readAllLines(file),
                )
            } finally {
                log.close()
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `creates parent directories and prefixes every line`() {
        val root = Files.createTempDirectory("libreblock-log-tail")
        try {
            val file = root.resolve("nested").resolve("session.log")
            val log = LogTail("launcher", file)
            log.append("ready")
            log.close()

            assertTrue(Files.readString(file).contains("[launcher] ready"))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a full disk does not stop capturing server output`(@TempDir root: Path) {
        var full = false
        val output = object : ByteArrayOutputStream() {
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                if (full) throw IOException("No space left on device")
                super.write(bytes, offset, length)
            }
        }
        LogTail("server", root.resolve("server.log"), 2) { output }.use { log ->
            log.append("ready")
            full = true
            log.append("chunk failed")
            assertEquals(listOf("[server] ready", "[server] chunk failed"), log.lines())

            full = false
            log.append("saved")
            assertEquals(listOf("[server] chunk failed", "[server] saved"), log.lines())
            assertEquals(listOf("[server] ready", "[server] saved"), output.toString(Charsets.UTF_8).lineSequence().filter(String::isNotEmpty).toList())
        }
    }
}
