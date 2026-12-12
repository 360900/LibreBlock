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

package org.libreblock.singleplayer.server

import org.libreblock.singleplayer.PortAllocator
import org.libreblock.singleplayer.process.FakeServer
import org.libreblock.singleplayer.process.ProcessState
import org.libreblock.singleplayer.process.ServerStartException
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeAsset
import org.libreblock.singleplayer.runtime.RuntimeManifest
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Test(groups = ["singleplayer"])
class FabricServerTest {
    private lateinit var root: Path
    private lateinit var runtime: InstalledRuntime

    @BeforeMethod
    fun setup() {
        root = Files.createTempDirectory("libreblock-fabric-server")
        val runtimes = Files.createDirectories(root.resolve("runtimes"))
        val manifest = RuntimeManifest(
            gameVersion = "26.4",
            java = 25,
            server = RuntimeAsset("server.jar", "https://example.org/server.jar"),
            fabric = RuntimeManifest.Fabric("0.20.1", "1.1.2", RuntimeAsset("launcher.jar", "https://example.org/launcher.jar")),
        )
        runtime = InstalledRuntime(
            manifest,
            Files.writeString(runtimes.resolve("server.jar"), "server"),
            Files.writeString(runtimes.resolve("launcher.jar"), "launcher"),
            listOf(Files.writeString(runtimes.resolve("lithium.jar"), "lithium")),
        )
    }

    @AfterMethod
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun command(vararg options: String) = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), FakeServer::class.java.name, *options)

    private fun server(port: Int = PortAllocator.allocate(), allowCommands: Boolean = true, vararg options: String) = FabricServer(
        root.resolve("world"),
        ServerConfig(port = port, managementPort = PortAllocator.allocate(excluded = setOf(port)), player = "Player", allowCommands = allowCommands),
        runtime,
        command(*options),
        readyTimeout = 30.seconds,
    )

    private fun failure(block: () -> Unit): ServerStartException {
        try {
            block()
        } catch (error: ServerStartException) {
            return error
        }
        throw AssertionError("Expected the server to fail to start")
    }

    fun `prepares the world folder, waits for the ready line and stops on stdin`() {
        val server = server()
        val directory = root.resolve("world")
        try {
            server.start()

            assertTrue(server.isAlive)
            assertEquals("eula=true\n", Files.readString(directory.resolve("eula.txt")))
            assertEquals(server.port.toString(), ServerFiles.read(directory)["server-port"])
            assertEquals("true", ServerFiles.read(directory)["management-server-enabled"])
            assertTrue(Files.readString(directory.resolve("ops.json")).contains("\"level\" : 4"))
            assertEquals("lithium", Files.readString(directory.resolve("mods/lithium.jar")))
            assertEquals("server", Files.readString(directory.resolve(".fabric/server/26.4-server.jar")))
            Socket().use { it.connect(InetSocketAddress("127.0.0.1", server.port), 1000) }
            assertTrue(server.logTail.any { it.contains("Done (") })

            server.stop()

            assertFalse(server.isAlive)
            assertEquals(ProcessState.STOPPED, server.state)
            assertEquals(0, server.exitCode)
            assertTrue(server.logTail.any { it.contains("Stopping the server") })
            assertTrue(Files.readString(server.logPath).contains("[server] "))
            assertEquals(directory.resolve("logs/server.log"), server.logPath)
        } finally {
            server.close()
        }
    }

    fun `ends the process when stdin is ignored`() {
        val server = server(options = arrayOf("--ignore-stop"))
        try {
            server.start()

            server.stop(graceful = 200.milliseconds, terminate = 10.seconds)

            assertFalse(server.isAlive)
            assertTrue(server.logTail.any { it.contains("Ignoring stop") })
        } finally {
            server.close()
        }
    }

    fun `reports a crash before readiness with the log tail`() {
        val server = server(options = arrayOf("--crash"))
        try {
            val error = failure { server.start() }

            assertEquals(1, error.exitCode)
            assertTrue(error.message!!.contains("exited before becoming ready"))
            assertTrue(error.logTail.any { it.contains("Exception in thread") })
        } finally {
            server.close()
        }
    }

    fun `reports a bind conflict`() {
        ServerSocket(0, 1, PortAllocator.LOOPBACK).use { occupied ->
            val server = server(occupied.localPort)
            try {
                val error = failure { server.start() }

                assertTrue(error.logTail.any { it.contains("Address already in use") })
            } finally {
                server.close()
            }
        }
    }

    fun `times out without the ready line`() {
        val port = PortAllocator.allocate()
        val server = FabricServer(
            root.resolve("world"),
            ServerConfig(port = port, managementPort = PortAllocator.allocate(excluded = setOf(port)), player = "Player"),
            runtime,
            command("--silent"),
            readyTimeout = 500.milliseconds,
        )
        try {
            val error = failure { server.start() }

            assertTrue(error.message!!.contains("did not become ready"))
            assertTrue(server.isAlive)
        } finally {
            server.close()
        }
        assertFalse(server.isAlive)
    }

    fun `builds the launcher command with the client's java`() {
        val command = FabricServer.command(Path.of("/runtimes/fabric/launcher.jar"), Path.of("/java/bin/java"))

        assertEquals(listOf("/java/bin/java", FabricServer.MAX_MEMORY, "-jar", "/runtimes/fabric/launcher.jar", "nogui"), command)
    }
}
