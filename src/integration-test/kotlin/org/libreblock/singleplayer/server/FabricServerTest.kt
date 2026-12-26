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
import org.libreblock.singleplayer.management.ManagementSchema.Notification
import org.libreblock.singleplayer.process.ChunkFailure
import org.libreblock.singleplayer.process.FakeServer
import org.libreblock.singleplayer.process.ProcessState
import org.libreblock.singleplayer.process.RpcSignals
import org.libreblock.singleplayer.process.ServerStartException
import org.libreblock.singleplayer.runtime.InstalledLibrary
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeAsset
import org.libreblock.singleplayer.runtime.RuntimeManifest
import org.libreblock.test.LogCapture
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
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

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
            fabric = RuntimeManifest.Fabric("0.20.1", "net.fabricmc.loader.impl.launch.knot.KnotServer"),
        )
        val unpacked = runtimes.resolve("server/26.4/unpacked")
        Files.createDirectories(unpacked.resolve("libraries/com/example"))
        Files.writeString(unpacked.resolve("libraries/com/example/lib.jar"), "game library")
        Files.createDirectories(unpacked.resolve("versions/26.4"))
        Files.writeString(unpacked.resolve("versions/26.4/server-26.4.jar"), "game")
        runtime = InstalledRuntime(
            manifest,
            Files.writeString(runtimes.resolve("server.jar"), "server"),
            unpacked,
            listOf(InstalledLibrary("net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar", Files.writeString(runtimes.resolve("loader.jar"), "loader"))),
            listOf(Files.writeString(runtimes.resolve("lithium.jar"), "lithium")),
        )
    }

    @AfterMethod
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun command(vararg options: String) = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), FakeServer::class.java.name, *options)

    private fun server(port: Int = PortAllocator.allocate(), allowCommands: Boolean = true, vararg options: String, readyTimeout: Duration = 30.seconds) = FabricServer(
        root.resolve("world"),
        ServerConfig(port = port, managementPort = PortAllocator.allocate(excluded = setOf(port)), player = "Player", allowCommands = allowCommands),
        runtime,
        command = command(*options),
        readyTimeout = readyTimeout,
    )

    private fun failure(block: () -> Unit): ServerStartException {
        try {
            block()
        } catch (error: ServerStartException) {
            return error
        }
        throw AssertionError("Expected the server to fail to start")
    }

    private fun await(timeout: Duration = 10.seconds, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (System.nanoTime() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        assertTrue(condition(), "Timed out")
    }

    fun `host notices only follow server error log lines`() {
        val server = server()
        val notices = CopyOnWriteArrayList<ChunkFailure>()
        server.notices { notices += it }
        try {
            server.start()
            server.console("emit [19:13:08] [Server thread/INFO]: <Guest> x]: Failed to load chunk 1,2")
            server.console("emit [19:13:07] [Server thread/ERROR]: Failed to load chunk 3,-7")
            await { notices.any { it == ChunkFailure(true, 3, -7) } }
            assertEquals(notices.toList(), listOf(ChunkFailure(true, 3, -7)))
            server.console("emit [19:16:48] [IO-Worker-1/ERROR]: Failed to save chunk 0,12")
            await { notices.any { it == ChunkFailure(false, 0, 12) } }
            assertEquals(notices.toList(), listOf(ChunkFailure(true, 3, -7), ChunkFailure(false, 0, 12)))

            server.console("emit [08:06:25] [IO-Worker-5/ERROR]: Failed to store chunk [2, -6]")
            await { notices.size == 3 }
            assertEquals(ChunkFailure(false, 2, -6), notices.last())
        } finally {
            server.stop()
            server.close()
        }
    }

    fun `prepares the world folder, waits for the ready line and stops on stdin`() {
        val server = server()
        val directory = root.resolve("world")
        Files.createDirectories(directory)
        Files.writeString(directory.resolve(ServerFiles.LEFTOVERS), "[old]")
        try {
            server.start()

            assertTrue(server.isAlive)
            assertEquals("eula=true\n", Files.readString(directory.resolve("eula.txt")))
            assertEquals(server.port.toString(), ServerFiles.read(directory)["server-port"])
            assertEquals("true", ServerFiles.read(directory)["management-server-enabled"])
            assertTrue(Files.readString(directory.resolve("ops.json")).contains("\"level\" : 4"))
            assertEquals("lithium", Files.readString(directory.resolve("mods/lithium.jar")))
            assertEquals("server", Files.readString(directory.resolve(".fabric/server/26.4-server.jar")))
            assertTrue(Files.isSameFile(runtime.unpacked.resolve("libraries/com/example/lib.jar"), directory.resolve("libraries/com/example/lib.jar")))
            assertTrue(Files.isSameFile(runtime.unpacked.resolve("versions/26.4/server-26.4.jar"), directory.resolve("versions/26.4/server-26.4.jar")))
            assertTrue(Files.isSameFile(runtime.libraries.single().file, directory.resolve("libraries/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar")))
            assertFalse(Files.exists(directory.resolve(ServerFiles.LEFTOVERS)))
            assertEquals(null, server.management)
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
            command = command("--silent"),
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

    fun `starts and stops through the management api`() {
        val server = server(options = arrayOf("--management"))
        try {
            server.start()

            assertTrue(server.management!!.client.isOpen)
            assertTrue(server.management!!.status().started)

            server.stop()

            assertFalse(server.isAlive)
            assertEquals(0, server.exitCode)
            assertTrue(server.logTail.any { it.contains("Management minecraft:server/stop") })
            assertFalse(server.logTail.any { it.contains("Console: ") })
        } finally {
            server.close()
        }
    }

    @Test(timeOut = 30_000)
    fun `waits for readiness after a file upgrade and a silent startup phase`() {
        val server = server(options = arrayOf("--management", "--upgrade=ok", "--startup-delay=5000"), readyTimeout = 4.seconds)
        val events = CopyOnWriteArrayList<Notification>()
        server.listen { Notification[it.name]?.let(events::add) }
        try {
            server.start()

            assertTrue(server.isAlive)
            await { Notification.SERVER_STARTED in events }
            assertEquals(events.toList(), listOf(
                Notification.WORLD_UPGRADE_STARTED,
                Notification.WORLD_UPGRADE_PROGRESS,
                Notification.WORLD_UPGRADE_FINISHED,
                Notification.SERVER_STARTED,
            ))
        } finally {
            server.close()
        }
    }

    @Test(timeOut = 15_000)
    fun `management closing without started fails the start`() {
        val server = server(options = arrayOf("--management", "--silent", "--disconnect-before-ready"), readyTimeout = 4.seconds)
        try {
            val error = failure { server.start() }

            assertTrue(error.message!!.contains("management connection closed before becoming ready"), error.message)
            assertTrue(server.isAlive)
        } finally {
            server.close()
        }
    }

    @Test(timeOut = 15_000)
    fun `an acknowledged stop waits through the save and until process exit`() {
        val server = server(options = arrayOf("--management", "--startup-delay=100", "--stop-delay=600"))
        val events = CopyOnWriteArrayList<Notification>()
        server.listen { Notification[it.name]?.let(events::add) }
        try {
            server.start()
            server.stop()

            assertFalse(server.isAlive)
            assertEquals(server.exitCode, 0)
            await { Notification.SERVER_SAVED in events }
            assertEquals(events.toList(), listOf(Notification.SERVER_STARTED, Notification.SERVER_STOPPING, Notification.SERVER_SAVING, Notification.SERVER_SAVED))
        } finally {
            server.close()
        }
    }

    @Test(timeOut = 15_000)
    fun `an acknowledged stop honours the explicit grace period even if the save hangs`() {
        RpcSignals().use { signals ->
            val server = server(options = arrayOf("--management", signals.option, "--gate=${FakeServer.SAVING}"))
            try {
                server.start()
                val grace = 750.milliseconds
                val start = TimeSource.Monotonic.markNow()
                server.stop(graceful = grace)

                assertTrue(signals.await(FakeServer.SAVING))
                assertTrue(start.elapsedNow() >= grace)
                assertFalse(server.isAlive)
                assertTrue(server.exitCode != 0)
            } finally {
                server.close()
            }
        }
    }

    /** A server that still starts knows no stop there. */
    @Test(timeOut = 30_000)
    fun `a stop during the start uses the console without a warning`() {
        val server = server(options = arrayOf("--management", "--startup-delay=1500", "--refuse-early"))
        val start = thread { runCatching { server.start() } }
        try {
            await { server.management != null }
            val warnings = LogCapture.warnings("Singleplayer") { server.stop() }

            assertEquals(warnings, emptyList<String>())
            assertFalse(server.isAlive)
            assertEquals(server.exitCode, 0)
            assertTrue(server.logTail.any { it.contains("Management minecraft:server/stop") })
        } finally {
            server.close()
            start.join()
        }
    }

    fun `falls back to the console when the api refuses the secret`() {
        val server = server(options = arrayOf("--management=reject"))
        try {
            server.start()

            assertEquals(null, server.management)
            server.console("say hello")
            server.stop()

            assertFalse(server.isAlive)
            assertTrue(server.logTail.any { it.contains("Console: say hello") })
            assertTrue(server.logTail.any { it.contains("Stopping the server") })
            assertFalse(server.logTail.any { it.contains("Management minecraft:server/stop") })
        } finally {
            server.close()
        }
    }

    /** The last file can not be written, as on a full disk. */
    fun `a preparation that fails removes what it wrote and nothing older`() {
        val directory = Files.createDirectories(root.resolve("world"))
        val old = listOf("libraries/com/example/old.jar", "mods/own.jar", "world/level.dat", "ops.json", "server.properties").map { directory.resolve(it) }
        for (file in old) {
            Files.createDirectories(file.parent)
            Files.writeString(file, if (file.fileName.toString() == "ops.json") "[]" else "motd=old")
        }
        Files.createDirectories(directory.resolve(".fabric"))
        Files.writeString(directory.resolve(".fabric/server"), "in the way")
        fun files() = Files.walk(directory).use { paths -> paths.map { directory.relativize(it).toString() }.toList().toSortedSet() }
        val before = files()

        try {
            server().prepare()
            throw AssertionError("The server was prepared")
        } catch (_: java.io.IOException) {
        }

        assertEquals(files(), before)
        for (file in old.take(3)) assertEquals(Files.readString(file), "motd=old")

        Files.delete(directory.resolve(".fabric/server"))
        server().prepare()
        assertTrue(Files.exists(directory.resolve("libraries/com/example/lib.jar")))
        assertTrue(Files.exists(directory.resolve("libraries/com/example/old.jar")))
    }
}
