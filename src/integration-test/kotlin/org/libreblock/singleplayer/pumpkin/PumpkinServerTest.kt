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

package org.libreblock.singleplayer.pumpkin

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.singleplayer.PortAllocator
import org.libreblock.singleplayer.process.FakeStatusServer
import org.libreblock.singleplayer.process.ProcessState
import org.libreblock.singleplayer.process.ServerStartException
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Test(groups = ["singleplayer"])
class PumpkinServerTest {
    private fun java(): Path = Path.of(System.getProperty("java.home"), "bin", if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java")

    private fun command(port: Int, motd: String, vararg options: String): List<String> {
        return listOf(
            java().toString(), "-cp", System.getProperty("java.class.path"),
            FakeStatusServer::class.java.name, port.toString(), "777", motd, *options,
        )
    }

    private fun failure(block: () -> Unit): ServerStartException {
        try {
            block()
        } catch (error: ServerStartException) {
            return error
        }
        throw AssertionError("Expected the server to fail to start")
    }

    fun `prepares the world, waits for a status ping and stops cleanly`() {
        val root = Files.createTempDirectory("libreblock-pumpkin")
        val port = PortAllocator.allocate()
        val config = PumpkinConfig(port = port, seed = "42", motd = "LibreBlock test")
        val server = PumpkinServer(root, config, command(port, config.motd, "--level"))
        try {
            val status = server.start()

            assertEquals(777, status.protocol)
            assertEquals("LibreBlock test", status.motd)
            assertEquals(port, server.port)
            assertTrue(Files.isRegularFile(root.resolve(PumpkinConfig.FILE)))
            assertTrue(Files.readString(root.resolve(PumpkinConfig.FILE)).contains("127.0.0.1:$port"))
            assertTrue(Files.isRegularFile(root.resolve("world/level.dat")))
            assertTrue(server.logTail.any { it.contains("Started server") })
            assertFalse(server.isCrashed)

            server.stop()

            assertEquals(ProcessState.STOPPED, server.state)
            assertEquals(0, server.exitCode)
            assertTrue(server.logTail.any { it.contains("Stopping server") })
            assertTrue(Files.readString(server.logPath).contains("[pumpkin]"))
        } finally {
            server.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `stops with a signal when stdin is ignored`() {
        val root = Files.createTempDirectory("libreblock-pumpkin")
        val port = PortAllocator.allocate()
        val server = PumpkinServer(root, PumpkinConfig(port = port), command(port, "Fake world", "--ignore-stop"))
        try {
            server.start()

            server.stop(graceful = 100.milliseconds, terminate = 10.seconds)

            assertFalse(server.isAlive)
            assertEquals(ProcessState.STOPPED, server.state)
            assertTrue(server.logTail.any { it.contains("Ignoring stop") })
        } finally {
            server.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `reports a crash before readiness with the log tail`() {
        val root = Files.createTempDirectory("libreblock-pumpkin")
        val port = PortAllocator.allocate()
        val server = PumpkinServer(root, PumpkinConfig(port = port), command(port, "Fake world", "--crash"))
        try {
            val error = failure { server.start() }
            assertTrue(server.awaitExit(5.seconds))

            assertEquals(ProcessState.CRASHED, server.state)
            assertEquals(1, error.exitCode)
            assertTrue(error.message!!.contains("exited before becoming ready"))
            assertTrue(error.logTail.any { it.contains("panicked") })
        } finally {
            server.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `detects a crash after readiness`() {
        val root = Files.createTempDirectory("libreblock-pumpkin")
        val port = PortAllocator.allocate()
        val server = PumpkinServer(root, PumpkinConfig(port = port), command(port, "Fake world", "--crash-after=300"))
        try {
            server.start()

            assertTrue(server.awaitExit(5.seconds))

            assertEquals(ProcessState.CRASHED, server.state)
            assertEquals(1, server.exitCode)
            assertTrue(server.logTail.any { it.contains("panicked") })
        } finally {
            server.close()
            root.toFile().deleteRecursively()
        }
    }

    fun `reports a bind conflict with the captured log`() {
        val root = Files.createTempDirectory("libreblock-pumpkin")
        ServerSocket(0, 1, PortAllocator.LOOPBACK).use { occupied ->
            val port = occupied.localPort
            val server = PumpkinServer(root, PumpkinConfig(port = port), command(port, "Fake world"))
            try {
                val error = failure { server.start() }

                assertEquals(1, error.exitCode)
                assertTrue(error.logTail.any { it.contains("Address already in use") })
            } finally {
                server.close()
                root.toFile().deleteRecursively()
            }
        }
    }

    fun `times out when the process stays alive without answering`() {
        val root = Files.createTempDirectory("libreblock-pumpkin")
        val port = PortAllocator.allocate()
        val server = PumpkinServer(
            root,
            PumpkinConfig(port = port),
            command(port, "Fake world", "--silent"),
            readyTimeout = 500.milliseconds,
        )
        try {
            val error = failure { server.start() }

            assertTrue(error.message!!.contains("did not answer a status ping"))
            assertTrue(server.isAlive)
        } finally {
            server.close()
            root.toFile().deleteRecursively()
        }
    }
}
