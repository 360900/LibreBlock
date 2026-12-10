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

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.singleplayer.bridge.ViaProxyConfig
import org.libreblock.singleplayer.bridge.ViaProxyServer
import org.libreblock.singleplayer.process.FakeStatusServer
import org.libreblock.singleplayer.process.ProcessTestChild
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.process.StatusProbe
import org.libreblock.singleplayer.pumpkin.PumpkinConfig
import org.libreblock.singleplayer.pumpkin.PumpkinServer
import org.libreblock.singleplayer.runtime.Compatibility
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@Test(groups = ["singleplayer"])
class SingleplayerManagerTest {
    private lateinit var previousPath: Path
    private var previousHotReloading = false
    private var previousSaving = true
    private lateinit var config: Path
    private lateinit var data: Path

    @BeforeMethod
    fun setup() {
        previousPath = ProfileOptions.path
        previousHotReloading = ProfileOptions.hotReloading
        previousSaving = ProfileOptions.saving
        ProfileOptions.hotReloading = false
        ProfileOptions.saving = false
        config = Files.createTempDirectory("libreblock-singleplayer-config")
        data = Files.createTempDirectory("libreblock-singleplayer-data")
        ProfileOptions.path = config
    }

    @AfterMethod
    fun teardown() {
        ProfileOptions.path = previousPath
        ProfileOptions.hotReloading = previousHotReloading
        ProfileOptions.saving = previousSaving
        config.toFile().deleteRecursively()
        data.toFile().deleteRecursively()
    }

    private fun java(): Path = Path.of(System.getProperty("java.home"), "bin", if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java")

    private fun store(): WorldStore {
        val manager = object : StorageProfileManager<SingleplayerProfile>() {
            override val type get() = SingleplayerProfile
            override val latestVersion get() = 1
        }
        return WorldStore(data, manager).also { it.load() }
    }

    private fun fake(port: Int, motd: String, vararg options: String): List<String> {
        return listOf(
            java().toString(), "-cp", System.getProperty("java.class.path"),
            FakeStatusServer::class.java.name, port.toString(), "777", motd, *options,
        )
    }

    private fun fake264(port: Int, motd: String): List<String> {
        return listOf(
            java().toString(), "-cp", System.getProperty("java.class.path"),
            FakeStatusServer::class.java.name, port.toString(), "778", motd,
        )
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

    fun `starts the direct stack and stops without leaving children`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Direct", seed = "42"))
        val runtime = TestRuntime({ port -> fake(port, "Direct world", "--level") }, { port -> fake(port, "Bridge") })
        val manager = SingleplayerManager(store, runtime)
        try {
            val endpoint = manager.start(world, 777)

            assertEquals(SingleplayerState.CONNECTING, manager.state)
            assertEquals(1, runtime.pumpkinInstalls)
            assertEquals(0, runtime.bridgeInstalls)
            assertNull(runtime.bridge)
            assertEquals(runtime.pumpkinConfig!!.port, endpoint.port)
            assertEquals("Direct world", StatusProbe.ping(endpoint.port, 777).motd)
            assertTrue(Files.isRegularFile(store.directory(world).resolve("world/level.dat")))
            assertTrue(alive(runtime.pumpkin!!.pid))
            assertEquals("test-pumpkin", world.pumpkinVersion)
            assertNull(world.bridgeVersion)
            assertEquals(777, world.clientProtocol)
            assertNotNull(world.lastPlayed)
            assertEquals(1, StaleProcesses.read(store.directory(world)).size)
        } finally {
            manager.stop()
        }

        assertEquals(SingleplayerState.STOPPED, manager.state)
        assertFalse(alive(runtime.pumpkin!!.pid))
        assertEquals(true, world.lastExit?.expected)
        assertTrue(StaleProcesses.read(store.directory(world)).isEmpty())
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `starts a 26_4 runtime directly without the bridge`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Direct 26.4"))
        val runtime = TestRuntime({ port -> fake264(port, "Pumpkin 26.4") }, { port -> fake(port, "Unused") }, protocol = 778)
        val manager = SingleplayerManager(store, runtime)
        try {
            val endpoint = manager.start(world)

            assertEquals(SingleplayerState.CONNECTING, manager.state)
            assertEquals(1, runtime.pumpkinInstalls)
            assertEquals(0, runtime.bridgeInstalls)
            assertNull(runtime.bridge)
            assertEquals(778, StatusProbe.ping(endpoint.port, 778).protocol)
            assertEquals(778, world.clientProtocol)
        } finally {
            manager.stop()
        }
    }

    fun `starts the bridge when the protocols differ`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Bridged"))
        val runtime = TestRuntime({ port -> fake(port, "Pumpkin world") }, { port -> fake(port, "Bridge world", "--echo") })
        val manager = SingleplayerManager(store, runtime, compatibilityCheck = { Compatibility(it, 777, 778) })
        try {
            val endpoint = manager.start(world, 778)

            assertEquals(1, runtime.pumpkinInstalls)
            assertEquals(1, runtime.bridgeInstalls)
            assertEquals(runtime.pumpkinConfig!!.port, runtime.bridgeConfig!!.targetPort)
            assertEquals(runtime.bridgeConfig!!.bindPort, endpoint.port)
            assertEquals(778, StatusProbe.ping(endpoint.port, 778).protocol)
            assertEquals("test-bridge", world.bridgeVersion)
            assertTrue(alive(runtime.pumpkin!!.pid))
            assertTrue(alive(runtime.bridge!!.pid))
        } finally {
            manager.stop()
        }

        assertFalse(alive(runtime.pumpkin!!.pid))
        assertFalse(alive(runtime.bridge!!.pid))
    }

    fun `rejects an unsupported client before starting anything`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Unsupported"))
        val runtime = TestRuntime({ port -> fake(port, "Unused") }, { port -> fake(port, "Unused") })
        val manager = SingleplayerManager(store, runtime)

        val failure = try {
            manager.start(world)
            throw AssertionError("The unsupported world started")
        } catch (error: SingleplayerUnsupportedException) {
            error
        }

        assertEquals(SingleplayerState.FAILED, manager.state)
        assertTrue(failure.message!!.contains("778"))
        assertTrue(failure.hint!!.contains("778"))
        assertEquals(failure.message, manager.error?.message)
        assertEquals(false, manager.error?.retryable)
        assertEquals(0, runtime.pumpkinInstalls)
        assertEquals(0, runtime.bridgeInstalls)
        assertNull(runtime.pumpkin)
        assertFalse(Files.exists(store.directory(world).resolve(WorldLock.FILE)))
        assertFalse(Files.exists(store.directory(world).resolve(StaleProcesses.FILE)))
    }

    fun `classifies a startup crash and retries once`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Crash"))
        val runtime = TestRuntime({ port -> fake(port, "Crash", "--crash") }, { port -> fake(port, "Unused") })
        val manager = SingleplayerManager(store, runtime, retries = RetryPolicy(maxRestarts = 1, delays = listOf(Duration.ZERO)))

        val failure = try {
            manager.start(world, 777)
            throw AssertionError("The crashing world started")
        } catch (error: SingleplayerCrashException) {
            error
        }

        assertEquals(CrashKind.PANIC, failure.crashReport.kind)
        assertEquals(SingleplayerState.CRASHED, manager.state)
        assertEquals(2, runtime.pumpkinAttempts)
        assertEquals(false, manager.error?.retryable)
        assertTrue(Files.isRegularFile(failure.crashReport.logFile))
        WorldLock.acquire(store.directory(world)).close()
        assertTrue(StaleProcesses.read(store.directory(world)).isEmpty())
    }

    fun `detects a crash after readiness`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Crash later"))
        val runtime = TestRuntime({ port -> fake(port, "Crash later", "--crash-after=300") }, { port -> fake(port, "Unused") })
        val manager = SingleplayerManager(store, runtime)
        try {
            manager.start(world, 777)
            assertTrue(await { manager.state == SingleplayerState.CRASHED })

            assertEquals(CrashKind.PANIC, manager.crash?.kind)
            assertEquals(true, manager.error?.retryable)
            assertEquals(false, world.lastExit?.expected)
            assertNotNull(world.lastExit?.log)
            assertFalse(alive(runtime.pumpkin!!.pid))
        } finally {
            manager.stop()
        }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `classifies a clean unexpected exit`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Clean exit"))
        val runtime = TestRuntime({ port -> fake(port, "Clean exit", "--exit-after=300") }, { port -> fake(port, "Unused") })
        val manager = SingleplayerManager(store, runtime)
        try {
            manager.start(world, 777)
            assertTrue(await { manager.state == SingleplayerState.CRASHED })

            assertEquals(CrashKind.EXIT_WITHOUT_STOP, manager.crash?.kind)
            assertEquals(true, manager.error?.retryable)
            assertEquals(false, world.lastExit?.expected)
        } finally {
            manager.stop()
        }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `kills a stale process before starting`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Stale"))
        val stale = ProcessBuilder(
            listOf(java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "hang"),
        ).start()
        try {
            val info = ProcessHandle.of(stale.pid()).orElseThrow().info()
            StaleProcesses.write(
                store.directory(world),
                listOf(
                    RecordedProcess(
                        component = "pumpkin",
                        pid = stale.pid(),
                        port = 0,
                        command = info.command().orElseThrow(),
                        started = Instant.fromEpochMilliseconds(info.startInstant().orElseThrow().toEpochMilli()),
                    ),
                ),
            )

            val runtime = TestRuntime({ port -> fake(port, "Fresh") }, { port -> fake(port, "Unused") })
            val manager = SingleplayerManager(store, runtime)
            try {
                manager.start(world, 777)
                assertTrue(await { !stale.isAlive })
            } finally {
                manager.stop()
            }
        } finally {
            if (stale.isAlive) stale.destroyForcibly()
            stale.waitFor()
        }
    }

    fun `retries a bind conflict with new ports`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Bind conflict"))
        ServerSocket(0, 1, PortAllocator.LOOPBACK).use { occupied ->
            var first = true
            val runtime = TestRuntime(
                { port ->
                    if (first) {
                        first = false
                        fake(occupied.localPort, "Occupied")
                    } else {
                        fake(port, "Recovered")
                    }
                },
                { port -> fake(port, "Unused") },
            )
            val manager = SingleplayerManager(store, runtime, retries = RetryPolicy(delays = listOf(Duration.ZERO, Duration.ZERO)))
            try {
                val endpoint = manager.start(world, 777)

                assertEquals(2, runtime.pumpkinAttempts)
                assertEquals("Recovered", StatusProbe.ping(endpoint.port, 777).motd)
            } finally {
                manager.stop()
            }
        }
    }

    private class TestRuntime(
        private val pumpkinCommand: (Int) -> List<String>,
        private val bridgeCommand: (Int) -> List<String>,
        override val protocol: Int = 777,
    ) : SingleplayerRuntime {
        override val pumpkinVersion = "test-pumpkin"
        override val bridgeVersion = "test-bridge"
        var pumpkinInstalls = 0
        var bridgeInstalls = 0
        var pumpkinAttempts = 0
        var pumpkinConfig: PumpkinConfig? = null
        var bridgeConfig: ViaProxyConfig? = null
        var pumpkin: ServerHandle? = null
        var bridge: ServerHandle? = null

        override fun installPumpkin() {
            pumpkinInstalls++
        }

        override fun installBridge() {
            bridgeInstalls++
        }

        override fun pumpkin(directory: Path, config: PumpkinConfig): ServerHandle {
            pumpkinAttempts++
            pumpkinConfig = config
            return PumpkinServer(directory, config, pumpkinCommand(config.port)).also { pumpkin = it }
        }

        override fun bridge(directory: Path, config: ViaProxyConfig): ServerHandle {
            bridgeConfig = config
            return ViaProxyServer(directory, config, bridgeCommand(config.bindPort)).also { bridge = it }
        }
    }
}
