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

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.management.TypedGameRule
import org.libreblock.singleplayer.process.FakeServer
import org.libreblock.singleplayer.process.ProcessTestChild
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeAsset
import org.libreblock.singleplayer.runtime.RuntimeManifest
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.terminal.RunConfiguration
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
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

    private fun java(): Path = FabricServer.java()

    private fun store(): WorldStore {
        val manager = object : StorageProfileManager<SingleplayerProfile>() {
            override val type get() = SingleplayerProfile
            override val latestVersion get() = 1
        }
        return WorldStore(data, manager).also { it.load() }
    }

    private fun fake(vararg options: String): List<String> {
        return listOf(java().toString(), "-cp", System.getProperty("java.class.path"), FakeServer::class.java.name, *options)
    }

    private fun manager(store: WorldStore, runtime: TestRuntime, retries: RetryPolicy = RetryPolicy(), accepted: Boolean = true, java: Int = 25) =
        SingleplayerManager(store, runtime, retries = retries, accepted = { accepted }, javaVersion = java, gameVersion = "26.4")

    private fun await(timeout: Duration = 10.seconds, condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            Thread.sleep(20)
        }
        return condition()
    }

    private fun alive(pid: Long): Boolean = ProcessHandle.of(pid).map { it.isAlive }.orElse(false)

    private fun listening(port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 1000) }
        true
    } catch (_: Exception) {
        false
    }

    fun `starts the server and stops it without leaving processes`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Direct", seed = "42", allowCommands = true))
        val runtime = TestRuntime { fake("--level") }
        val manager = manager(store, runtime)
        try {
            val endpoint = manager.start(world, "Player")

            assertEquals(SingleplayerState.CONNECTING, manager.state)
            assertEquals(listOf("resolve 26.4", "install"), runtime.calls)
            assertEquals(runtime.config!!.port, endpoint.port)
            assertEquals("127.0.0.1", endpoint.host)
            assertTrue(listening(endpoint.port))
            val directory = store.directory(world)
            assertTrue(Files.isRegularFile(directory.resolve("world/level.dat")))
            assertEquals("42", ServerFiles.read(directory)["level-seed"])
            assertEquals("Player", runtime.config!!.player)
            assertTrue(runtime.config!!.allowCommands)
            assertTrue(alive(runtime.server!!.pid))
            assertEquals("26.4+fabric.0.20.1", world.serverVersion)
            assertNotNull(world.lastPlayed)
            assertEquals(1, StaleProcesses.read(directory).size)
            assertTrue(manager.progress.detail!!.isNotEmpty())
        } finally {
            manager.stop()
        }

        assertEquals(SingleplayerState.STOPPED, manager.state)
        assertFalse(alive(runtime.server!!.pid))
        assertEquals(true, world.lastExit?.expected)
        assertEquals(0, world.lastExit?.code)
        assertTrue(runtime.server!!.logTail.any { it.contains("Stopping the server") })
        assertTrue(StaleProcesses.read(store.directory(world)).isEmpty())
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `copies the save's game mode and difficulty into the properties and the world list`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Saved", gameMode = "Creative", difficulty = "Peaceful", seed = "42"))
        val level = Files.createDirectories(store.directory(world).resolve(ServerConfig.WORLD))
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("GameType" to 2, "difficulty_settings" to mapOf("difficulty" to "hard", "hardcore" to 0.toByte(), "locked" to 1.toByte()))), false, true)
        GZIPOutputStream(Files.newOutputStream(LevelData.file(level))).use { it.write(buffer.toArray()) }
        val runtime = TestRuntime { fake() }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")

            val properties = ServerFiles.read(store.directory(world))
            assertEquals("adventure", properties["gamemode"])
            assertEquals("hard", properties["difficulty"])
            assertNull(properties["level-seed"])
            assertNull(properties["level-name"])
            assertEquals("Adventure", world.gameMode)
            assertEquals("Hard", world.difficulty)
        } finally {
            manager.stop()
        }
    }

    fun `writes the creation values on the first start`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "New", gameMode = "Creative", difficulty = "Peaceful", hardcore = true))
        val runtime = TestRuntime { fake() }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")

            val properties = ServerFiles.read(store.directory(world))
            assertEquals("creative", properties["gamemode"])
            assertEquals("peaceful", properties["difficulty"])
            assertEquals("New", properties["level-name"])
            assertEquals("true", properties["hardcore"])
        } finally {
            manager.stop()
        }
    }

    fun `changes difficulty and game rules through the api`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Api"))
        val runtime = TestRuntime { fake("--management") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            manager.difficulty("hard")
            manager.gameRule("keep_inventory", true)
            manager.save()

            assertEquals(listOf(TypedGameRule("minecraft:keep_inventory", true, "boolean")), manager.gameRules())
            val log = runtime.server!!.logTail
            assertTrue(log.any { it.contains("""Management minecraft:serversettings/difficulty/set {"difficulty":"hard"}""") })
            assertTrue(log.any { it.contains("""Management minecraft:gamerules/update {"gamerule":{"key":"keep_inventory","value":true}}""") })
            assertTrue(log.any { it.contains("""Management minecraft:server/save {"flush":true}""") })
        } finally {
            manager.stop()
        }
        assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:server/stop") })
        assertFalse(alive(runtime.server!!.pid))
    }

    fun `the view distance follows the render distance option, at least 2`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "View"))
        val runtime = TestRuntime { fake("--management") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            manager.followViewDistance(8)
            manager.followViewDistance(12)
            manager.followViewDistance(12)
            manager.followViewDistance(1)
            val log = runtime.server!!.logTail.filter { it.contains("Management minecraft:serversettings/view_distance/set") }
            assertEquals(listOf("""{"distance":12}""", """{"distance":2}"""), log.map { it.substringAfter("view_distance/set ") })
        } finally {
            manager.stop()
        }
    }

    fun `falls back to the console when the api answers an error`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Rule"))
        val runtime = TestRuntime { fake("--management", "--rule-error") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            manager.gameRule("max_minecart_speed", 20)
            assertTrue(await { runtime.server!!.logTail.any { it.contains("Console: gamerule max_minecart_speed 20") } })
            assertTrue(runtime.server!!.logTail.any { it.contains("""Management minecraft:gamerules/update {"gamerule":{"key":"max_minecart_speed","value":20}}""") })
        } finally {
            manager.stop()
        }
    }

    fun `forced game mode starts on and the client enforces it`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Force")); val runtime = TestRuntime { fake("--management", "--existing-operator") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertTrue(manager.forcedGameMode)
            manager.setDefaultGameMode(Gamemodes.ADVENTURE)
            assertTrue(await { runtime.server!!.logTail.any { it.contains("Console: gamemode adventure Guest") } })
            val log = runtime.server!!.logTail
            assertTrue(log.any { it.contains("Console: gamemode adventure Player") })
            assertTrue(log.none { it.contains("Console: gamemode adventure Operator") || it.contains("force_game_mode/set") })
            manager.setForcedGameMode(false); assertFalse(manager.forcedGameMode)
            manager.setDefaultGameMode(Gamemodes.CREATIVE)
            assertTrue(await { runtime.server!!.logTail.any { it.contains("Console: defaultgamemode creative") } })
            assertTrue(runtime.server!!.logTail.none { it.contains("Console: gamemode creative") })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `a guest joining a published world gets the default game mode while forced`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Join")); val runtime = TestRuntime { fake("--management", "--join-on-save") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            manager.save()
            assertTrue(await { runtime.server!!.logTail.any { it.contains("Console: gamemode survival Guest") } })
            assertTrue(runtime.server!!.logTail.none { it.contains("Console: gamemode survival Player") })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `guest command access starts off whatever the operator list holds`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Guests", allowCommands = true)); val runtime = TestRuntime { fake("--management", "--guest-access") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertFalse(manager.commandAccess)
            manager::published.forceSet(true)
            manager.setCommandAccess(false)
            assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:operators/remove") && it.contains(FakeServer.GUEST) })
        } finally { manager.stop() }
        val log = runtime.server!!.logTail
        assertTrue(log.last { it.contains("Management minecraft:operators/") }.let { it.contains("operators/add") && it.contains(FakeServer.GUEST) && it.contains(""""permissionLevel":2""") })
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `promotes guests without operator entries to level 2`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Promote", allowCommands = true))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertFalse(manager.commandAccess)
            manager::published.forceSet(true)
            manager.setCommandAccess(true)
            assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:operators/add") && it.contains(FakeServer.GUEST) && it.contains(""""permissionLevel":2""") })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `command access gives listed guests exactly level 2`() {
        for ((options, id) in listOf(listOf("--guest-access", "--guest-level=3") to FakeServer.GUEST, listOf("--guest-access", "--guest-level=none") to FakeServer.GUEST, listOf("--existing-operator", "--operator-level=1") to FakeServer.OPERATOR)) {
            val store = store(); val world = store.create(SingleplayerWorld(name = "Guest${options.last().substringAfter('=')}", allowCommands = true))
            val runtime = TestRuntime { fake("--management", *options.toTypedArray()) }; val manager = manager(store, runtime)
            try {
                manager.start(world, "Player"); manager::published.forceSet(true)
                manager.setCommandAccess(true)
                assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:operators/add") && it.contains(id) && it.contains(""""permissionLevel":2""") }, options.toString())
            } finally { manager.stop() }
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `a guest already at the wanted level keeps its operator entry on join`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Kept", allowCommands = true))
        val runtime = TestRuntime { fake("--management", "--guest-access", "--join-on-save") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            manager.setCommandAccess(true)
            manager.save()
            assertTrue(await { runtime.server!!.logTail.dropWhile { !it.contains("Management minecraft:server/save") }.count { it.contains("Management minecraft:players ") } >= 2 })
            assertTrue(runtime.server!!.logTail.none { it.contains("Management minecraft:operators/") && it.contains(FakeServer.GUEST) })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `command access off leaves every guest at level 0 until unpublished`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Demote", allowCommands = true))
        val runtime = TestRuntime { fake("--management", "--existing-operator") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            manager.setCommandAccess(true)
            manager.setCommandAccess(false)
            val log = runtime.server!!.logTail
            assertTrue(log.any { it.contains("Management minecraft:operators/remove") && it.contains(FakeServer.GUEST) })
            assertTrue(log.any { it.contains("Management minecraft:operators/remove") && it.contains(FakeServer.OPERATOR) })
        } finally { manager.stop() }
        val restored = runtime.server!!.logTail.last { it.contains("Management minecraft:operators/add") }
        assertTrue(restored.contains(FakeServer.OPERATOR) && restored.contains(""""permissionLevel":4""") && !restored.contains(FakeServer.GUEST))
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `demotes promoted guests when commands are disabled`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Disable", allowCommands = true))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            manager.setCommandAccess(true)
            assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:operators/add") && it.contains(FakeServer.GUEST) })
            manager.setAllowCommands(false)
            assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:operators/remove") && it.contains(FakeServer.GUEST) })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `guest promotion requires a published world`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Unpublished", allowCommands = true))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager.setCommandAccess(true)
            assertTrue(runtime.server!!.logTail.none { it.contains("Management minecraft:operators/add") && it.contains(FakeServer.GUEST) })
            manager::published.forceSet(true)
            manager.setCommandAccess(true)
            assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:operators/add") && it.contains(FakeServer.GUEST) })
            manager::published.forceSet(false)
            manager.setCommandAccess(true)
            assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:operators/remove") && it.contains(FakeServer.GUEST) })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `publishing keeps the client's forced game mode and guest command access over the restart`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Publish", allowCommands = true))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertTrue(manager.forcedGameMode); assertFalse(manager.commandAccess)
            manager.setForcedGameMode(false); manager.setCommandAccess(true)
            assertTrue(manager.rebind(LanHost.freePort()).published)
            assertEquals("false", ServerFiles.read(store.directory(world))["force-gamemode"])
            assertFalse(manager.forcedGameMode); assertTrue(manager.commandAccess)
            manager.setAllowCommands(true)
            assertTrue(runtime.server!!.logTail.any { it.contains("Management minecraft:operators/add") && it.contains(FakeServer.GUEST) && it.contains(""""permissionLevel":2""") })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `a published world whose server is killed is a crash that ends the announcement`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Published crash"))
        val runtime = TestRuntime { fake("--management", "--level") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertFalse(manager.serverLost())
            assertEquals(manager.state, SingleplayerState.CONNECTING)
            assertTrue(manager.rebind(LanHost.freePort()).published)
            val broadcast = SingleplayerManager::class.java.getDeclaredField("broadcast").apply { isAccessible = true }
            val announcement = broadcast.get(manager) as LanHost.Broadcast
            assertTrue(announcement.alive)

            ProcessHandle.of(runtime.server!!.pid).ifPresent { it.destroyForcibly() }

            assertTrue(manager.serverLost())
            assertEquals(manager.state, SingleplayerState.CRASHED)
            WorldLock.acquire(store.directory(world)).close()
            assertFalse(manager.published)
            assertNull(manager.publishedPort)
            assertNull(broadcast.get(manager))
            assertTrue(await { !announcement.alive })
            assertEquals(store.get(world.id)?.lastExit?.expected, false)
            assertTrue(Files.exists(manager.crash!!.logFile))
            assertTrue(Files.exists(LevelData.file(store.directory(world).resolve(ServerConfig.WORLD))))
        } finally { manager.stop() }
    }

    fun `a crash whose log cannot be written still ends as a crash and releases the world`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Unwritable crash"))
        val runtime = TestRuntime { fake("--management", "--level") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertTrue(manager.rebind(LanHost.freePort()).published)
            val broadcast = SingleplayerManager::class.java.getDeclaredField("broadcast").apply { isAccessible = true }
            val announcement = broadcast.get(manager) as LanHost.Broadcast
            // A file where the crash folder belongs makes the crash log capture throw.
            Files.writeString(store.directory(world).resolve(CrashHandler.CRASH_DIR), "")

            ProcessHandle.of(runtime.server!!.pid).ifPresent { it.destroyForcibly() }

            assertTrue(await { manager.state == SingleplayerState.CRASHED })
            WorldLock.acquire(store.directory(world)).close()
            assertNull(manager.crash)
            assertNotNull(manager.error)
            assertFalse(manager.published)
            assertNull(manager.publishedPort)
            assertNull(broadcast.get(manager))
            assertTrue(await { !announcement.alive })
            assertEquals(store.get(world.id)?.lastExit?.expected, false)
            assertNull(store.get(world.id)?.lastExit?.log)
            assertTrue(manager.serverLost())
        } finally { manager.stop() }
    }

    fun `a server replaced by a restart while the loss check waits is not recorded as crashed`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Replaced"))
        val waiting = CountDownLatch(1); val release = CountDownLatch(1)
        val wrap = { handle: ServerHandle ->
            object : ServerHandle by handle {
                override fun awaitExit(timeout: Duration): Boolean {
                    if (Thread.currentThread().name != LOSS_CHECK) return handle.awaitExit(timeout)
                    waiting.countDown()
                    release.await()
                    return handle.awaitExit(timeout)
                }
            }
        }
        val runtime = TestRuntime(wrap = wrap) { fake("--management", "--level") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            val old = runtime.server!!
            var lost: Boolean? = null
            val check = thread(name = LOSS_CHECK) { lost = manager.serverLost() }
            assertTrue(waiting.await(10, TimeUnit.SECONDS))

            manager.rebind(null)
            assertFalse(old.isAlive)
            assertNotSame(runtime.server, old)
            release.countDown()
            check.join(10_000)

            assertEquals(lost, false)
            assertEquals(manager.state, SingleplayerState.CONNECTING)
            assertNull(manager.crash)
            assertNull(manager.error)
            assertTrue(store.get(world.id)?.lastExit?.expected != false)
            assertTrue(runtime.server!!.isAlive)
            assertThrows(WorldLockedException::class.java) { WorldLock.acquire(store.directory(world)).close() }
        } finally {
            release.countDown()
            manager.stop()
        }
    }

    fun `an interrupted wait for a killed server still records the crash`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Interrupted"))
        val wrap = { handle: ServerHandle ->
            object : ServerHandle by handle {
                override fun awaitExit(timeout: Duration): Boolean {
                    if (Thread.currentThread().name != LOSS_CHECK) return handle.awaitExit(timeout)
                    ProcessHandle.of(handle.pid).ifPresent { it.destroyForcibly(); it.onExit().join() }
                    throw InterruptedException()
                }
            }
        }
        val runtime = TestRuntime(wrap = wrap) { fake("--management", "--level") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            var lost: Boolean? = null
            var interrupted = false
            val check = thread(name = LOSS_CHECK) {
                lost = manager.serverLost()
                interrupted = Thread.currentThread().isInterrupted
            }
            check.join(10_000)

            assertEquals(lost, true)
            assertTrue(interrupted)
            assertEquals(manager.state, SingleplayerState.CRASHED)
            WorldLock.acquire(store.directory(world)).close()
            assertEquals(store.get(world.id)?.lastExit?.expected, false)
        } finally { manager.stop() }
    }

    fun `a server stopped on request was not lost`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Stopped"))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            manager.stop()
            assertFalse(manager.serverLost())
            assertEquals(manager.state, SingleplayerState.STOPPED)
            assertEquals(store.get(world.id)?.lastExit?.expected, true)
        } finally { manager.stop() }
    }

    fun `kicks every other player before stopping the server`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Kick"))
        val runtime = TestRuntime { fake("--management") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
        } finally {
            manager.stop()
        }
        val log = runtime.server!!.logTail
        val kick = log.indexOfFirst { it.contains("Management minecraft:players/kick") }
        assertTrue(kick >= 0)
        assertTrue(log[kick].contains("""{"player":{"id":"${FakeServer.GUEST}","name":"Guest"}""") && log[kick].contains("multiplayer.disconnect.server_shutdown"))
        assertFalse(log[kick].contains(""""name":"Player""""))
        assertTrue(kick < log.indexOfFirst { it.contains("Management minecraft:server/stop") })
    }

    fun `removing the guests kicks every other player and keeps the server running`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Guests"))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            val server = runtime.server!!
            manager.removeGuests()
            val kick = server.logTail.firstOrNull { it.contains("Management minecraft:players/kick") }
            assertTrue(kick != null && kick.contains(FakeServer.GUEST) && kick.contains("multiplayer.disconnect.server_shutdown") && !kick.contains(""""name":"Player""""))
            assertTrue(runtime.server === server && server.isAlive)
            assertTrue(server.logTail.none { it.contains("Management minecraft:server/stop") })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `leaving a hosted world saves and stops it off the render thread, then returns to the title screen`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Leave"))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val session = createPlaySession()
        try {
            manager.start(world, "Player")
            val server = runtime.server!!
            client.start(audio = false, assets = false)
            client.enterPlay(session)
            SingleplayerSessions.attach(session, manager)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val top = { (gui.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout }
            val renderThread = CompletableFuture<Thread>()
            context.rendering.runOnRenderThread { renderThread.complete(Thread.currentThread()) }

            val stopping = CompletableFuture<Pair<Thread, Any?>>()
            val framesWhileStopping = CompletableFuture<Boolean>()
            val drawn = CopyOnWriteArrayList<Any?>()
            manager::state.observe(this) { state ->
                when (state) {
                    SingleplayerState.STOPPING -> {
                        stopping.complete(Thread.currentThread() to top())
                        val frames = context.renderStats.totalFrames
                        framesWhileStopping.complete(await(30.seconds) { context.renderStats.totalFrames > frames })
                    }
                    SingleplayerState.STOPPED -> {
                        fun record() {
                            context.afterFrame += {
                                val layout = top()
                                drawn += layout
                                if (layout !is TitleScreen) record()
                            }
                        }
                        record()
                    }
                    else -> Unit
                }
            }
            context.rendering.runOnRenderThread { PauseMenu.leaveWorld(gui) }

            val (thread, shown) = stopping.get(30, TimeUnit.SECONDS)
            assertTrue(thread !== renderThread.get())
            assertTrue(shown is WorldMessageScreen && shown.text.message == ScreenText.tr(context, PauseMenu.SAVING).message)
            assertTrue(framesWhileStopping.get(60, TimeUnit.SECONDS))
            assertTrue(await(30.seconds) { drawn.lastOrNull() is TitleScreen })
            assertEquals(client.state, ClientStates.TITLE)

            val saving = drawn.filterIsInstance<WorldMessageScreen>()
            assertTrue(saving.any { it !== shown })
            assertTrue(drawn.indexOfFirst { it is TitleScreen } > drawn.indexOfLast { it is WorldMessageScreen })

            val log = server.logTail.toList()
            val kick = log.indexOfFirst { it.contains("Management minecraft:players/kick") }
            assertTrue(kick >= 0 && kick < log.indexOfFirst { it.contains("Management minecraft:server/stop") })
            assertTrue(await { !server.isAlive })
            assertEquals(manager.state, SingleplayerState.STOPPED)
            assertEquals(store.get(world.id)?.lastExit?.expected, true)
        } finally {
            SingleplayerSessions.detach(session)
            manager.stop()
            client.stop()
        }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `a hosted world whose server is killed returns the client to the menu without a crash report`() = killHostedWorld(writableLog = true)

    fun `a hosted world whose crash log cannot be written does not promise one`() = killHostedWorld(writableLog = false)

    private fun killHostedWorld(writableLog: Boolean) {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Killed"))
        val runtime = TestRuntime { fake("--management", "--level", "--hold") }; val manager = manager(store, runtime)
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        val session = createPlaySession()
        val reports = { listOf(ClientCrashes.folder(), RunConfiguration.home.resolve("debug").toFile()).flatMap { it.listFiles()?.map { file -> file.name } ?: emptyList() }.toSet() }
        val before = reports()
        try {
            val endpoint = manager.start(world, "Player")
            val server = runtime.server!!
            val level = LevelData.file(store.directory(world).resolve(ServerConfig.WORLD))
            val saved = Files.readAllBytes(level)
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val top = { (gui.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout }

            // A real connection to the server process, held open by it as a joined player's would be.
            val network = NetworkConnection(ServerAddress(endpoint.host, endpoint.port), native = false, local = true)
            session::connection.forceSet(network)
            manager.attach(session)
            SingleplayerSessions.attach(session, manager)
            session.state = PlaySessionStates.LOADING
            client.connect(session, starter = { network::client.forceSet(NettyClient(network, it)); network.client!!.connect() })
            assertTrue(await(30.seconds) { network.active })
            session.state = PlaySessionStates.PLAYING
            assertTrue(await(30.seconds) { client.state == ClientStates.PLAYING && context.session === session })
            assertEquals(manager.state, SingleplayerState.RUNNING)
            // A file where the crash folder belongs makes the crash log capture throw.
            if (!writableLog) Files.writeString(store.directory(world).resolve(CrashHandler.CRASH_DIR), "")

            ProcessHandle.of(server.pid).ifPresent { it.destroyForcibly() }

            assertTrue(await(30.seconds) { top() is DisconnectedScreen })
            assertEquals(client.state, ClientStates.DISCONNECTED)
            assertNull(context.session)
            val disconnected = top() as DisconnectedScreen
            val key = if (writableLog) "singleplayer.server_lost" else "singleplayer.server_lost.no_log"
            assertEquals(disconnected.reasonText.message, ScreenText.tr(context, key).message)
            assertTrue(disconnected.reasonText.message.startsWith("The world's server stopped unexpectedly."))
            assertEquals(disconnected.reasonText.message.contains("crash folder"), writableLog)
            assertNull(disconnected.report)
            assertNull(disconnected.openReports)
            assertEquals(disconnected.back.textElement.chatComponent.message, ScreenText.tr(context, "gui.toTitle").message)

            context.rendering.runOnRenderThread { disconnected.back.submit() }
            assertTrue(await(30.seconds) { top() is TitleScreen })
            assertEquals(client.state, ClientStates.TITLE)

            assertEquals(manager.state, SingleplayerState.CRASHED)
            WorldLock.acquire(store.directory(world)).close()
            if (writableLog) assertEquals(manager.crash?.kind?.retryable, true) else assertNull(manager.crash)
            assertEquals(store.get(world.id)?.lastExit?.expected, false)
            assertTrue(Files.readAllBytes(level).contentEquals(saved))
            assertEquals(reports(), before)
        } finally {
            SingleplayerSessions.detach(session)
            manager.stop()
            client.stop()
        }
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::sessionId.forceSet(UUID.randomUUID())
        session::util.forceSet(SessionUtil(session))
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        return session
    }

    fun `follows the saving notifications for the autosave indicator`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Saving"))
        val runtime = TestRuntime { fake("--management", "--slow-save") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertFalse(manager.saving)
            manager.save()
            assertTrue(await { manager.saving })
            assertTrue(await { !manager.saving })
        } finally {
            manager.stop()
        }
    }

    fun `uses the console without the api`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Console"))
        val runtime = TestRuntime { fake("--management=reject") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertTrue(manager.forcedGameMode)
            manager.setForcedGameMode(false)
            assertFalse(manager.forcedGameMode)
            manager.difficulty("easy")
            manager.gameRule("random_tick_speed", 7)
            manager.save()

            assertNull(manager.gameRules())
            assertTrue(await { runtime.server!!.logTail.any { it.contains("Console: save-all flush") } })
            val log = runtime.server!!.logTail
            assertTrue(log.none { it.contains("Console: gamemode") })
            assertTrue(log.any { it.contains("Console: difficulty easy") })
            assertTrue(log.any { it.contains("Console: gamerule random_tick_speed 7") })
        } finally {
            manager.stop()
        }
        assertTrue(runtime.server!!.logTail.any { it.contains("Stopping the server") })
    }

    fun `uses new ports and secrets for every start`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Twice"))
        val runtime = TestRuntime { fake() }
        val manager = manager(store, runtime)
        val first = try {
            manager.start(world, "Player")
            runtime.config!!
        } finally {
            manager.stop()
        }
        val second = try {
            manager.start(world, "Player")
            runtime.config!!
        } finally {
            manager.stop()
        }

        assertTrue(first.managementSecret != second.managementSecret)
        assertTrue(first.port != first.managementPort)
        assertEquals(second.managementSecret, ServerFiles.read(store.directory(world))["management-server-secret"])
    }

    fun `refuses to start before the download was accepted`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Not accepted"))
        val runtime = TestRuntime { fake() }
        val manager = manager(store, runtime, accepted = false)

        try {
            manager.start(world, "Player")
            throw AssertionError("The world started without consent")
        } catch (_: SingleplayerEulaException) {
        }

        assertEquals(SingleplayerState.FAILED, manager.state)
        assertTrue(runtime.calls.isEmpty())
        assertFalse(Files.exists(store.directory(world).resolve(ServerFiles.EULA)))
        assertFalse(Files.exists(store.directory(world).resolve(WorldLock.FILE)))
    }

    fun `names the needed java version before downloading`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Old java"))
        val runtime = TestRuntime { fake() }
        val manager = manager(store, runtime, java = 21)

        val failure = try {
            manager.start(world, "Player")
            throw AssertionError("The world started on an old java")
        } catch (error: SingleplayerJavaException) {
            error
        }

        assertEquals(25, failure.required)
        assertEquals(21, failure.current)
        assertTrue(manager.error!!.message.contains("Java 25"))
        assertEquals(SingleplayerState.FAILED, manager.state)
        assertEquals(listOf("resolve 26.4"), runtime.calls)
        assertNull(runtime.server)
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `reports a failed download`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Offline"))
        val runtime = TestRuntime(installFailure = IllegalStateException("network down")) { fake() }
        val manager = manager(store, runtime)

        try {
            manager.start(world, "Player")
            throw AssertionError("The world started without a runtime")
        } catch (error: SingleplayerException) {
            assertTrue(error.message!!.contains("network down"))
        }
        assertEquals(SingleplayerState.FAILED, manager.state)
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `an optimizer that can not start keeps the world and its save locked`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Optimize"))
        Files.createDirectories(store.saveFolder(world))
        val runtime = TestRuntime(installFailure = IllegalStateException("network down")) { fake() }
        val manager = manager(store, runtime)

        try {
            manager.start(world, "Player", SingleplayerManager.Optimize(eraseCache = false))
            throw AssertionError("The optimizer started without a runtime")
        } catch (_: SingleplayerException) {
        }
        assertEquals(SingleplayerState.FAILED, manager.state)
        assertTrue(WorldLock.held(store.directory(world).resolve(WorldLock.FILE)))
        assertTrue(WorldLock.held(store.saveFolder(world).resolve(WorldFiles.SESSION_LOCK)))
        manager.stop()
        assertFalse(WorldLock.held(store.directory(world).resolve(WorldLock.FILE)))
        assertFalse(WorldLock.held(store.saveFolder(world).resolve(WorldFiles.SESSION_LOCK)))
    }

    fun `classifies a startup crash and retries once`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Crash"))
        val runtime = TestRuntime { fake("--crash") }
        val manager = manager(store, runtime, retries = RetryPolicy(maxRestarts = 1, delays = listOf(Duration.ZERO)))

        val failure = try {
            manager.start(world, "Player")
            throw AssertionError("The crashing world started")
        } catch (error: SingleplayerCrashException) {
            error
        }

        assertEquals(CrashKind.PANIC, failure.crashReport.kind)
        assertEquals("server", failure.crashReport.component)
        assertEquals(SingleplayerState.CRASHED, manager.state)
        assertEquals(2, runtime.attempts)
        assertEquals(false, manager.error?.retryable)
        assertTrue(Files.isRegularFile(failure.crashReport.logFile))
        WorldLock.acquire(store.directory(world)).close()
        assertTrue(StaleProcesses.read(store.directory(world)).isEmpty())
    }

    fun `detects a crash after readiness`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Crash later"))
        val runtime = TestRuntime { fake("--crash-after=300") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertTrue(await { manager.state == SingleplayerState.CRASHED })

            assertEquals(CrashKind.PANIC, manager.crash?.kind)
            assertEquals(true, manager.error?.retryable)
            assertEquals(false, world.lastExit?.expected)
            assertNotNull(world.lastExit?.log)
            assertFalse(alive(runtime.server!!.pid))
            WorldLock.acquire(store.directory(world)).close()
        } finally {
            manager.stop()
        }
    }

    fun `classifies a clean unexpected exit`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Clean exit"))
        val runtime = TestRuntime { fake("--exit-after=300") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertTrue(await { manager.state == SingleplayerState.CRASHED })

            assertEquals(CrashKind.EXIT_WITHOUT_STOP, manager.crash?.kind)
            assertEquals(true, manager.error?.retryable)
            assertEquals(false, world.lastExit?.expected)
            WorldLock.acquire(store.directory(world)).close()
        } finally {
            manager.stop()
        }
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
                        component = "server",
                        pid = stale.pid(),
                        port = 0,
                        command = info.command().orElseThrow(),
                        started = Instant.fromEpochMilliseconds(info.startInstant().orElseThrow().toEpochMilli()),
                    ),
                ),
            )

            val runtime = TestRuntime { fake() }
            val manager = manager(store, runtime)
            try {
                manager.start(world, "Player")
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
            val runtime = TestRuntime {
                if (first) {
                    first = false
                    fake("--port=${occupied.localPort}")
                } else {
                    fake()
                }
            }
            val manager = manager(store, runtime, retries = RetryPolicy(delays = listOf(Duration.ZERO, Duration.ZERO)))
            try {
                val endpoint = manager.start(world, "Player")

                assertEquals(2, runtime.attempts)
                assertTrue(listening(endpoint.port))
            } finally {
                manager.stop()
            }
        }
    }

    fun `a data pack failure is not retried and safe mode reaches the server`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Data packs"))
        val runtime = TestRuntime { fake("--datapack-failure") }
        val manager = manager(store, runtime, retries = RetryPolicy(maxRestarts = 1, delays = listOf(Duration.ZERO)))

        val failure = try {
            manager.start(world, "Player", safeMode = true)
            throw AssertionError("The world started with broken data packs")
        } catch (error: SingleplayerCrashException) {
            error
        }

        assertEquals(CrashKind.DATA_PACKS, failure.crashReport.kind)
        assertEquals(1, runtime.attempts)
        assertTrue(runtime.config!!.safeMode)
        assertTrue("--safeMode" in runtime.config!!.arguments())
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `follows the world upgrade through the api and the console`() {
        for (options in listOf(arrayOf("--management", "--upgrade=ok"), arrayOf("--upgrade=ok"))) {
            val store = store()
            val world = store.create(SingleplayerWorld(name = "Old ${options.size}"))
            val runtime = TestRuntime { fake(*options) }
            val manager = manager(store, runtime)
            try {
                manager.start(world, "Player")
                val upgrade = manager.upgrade!!
                assertTrue(upgrade.finished)
                assertFalse(upgrade.failed)
                assertEquals(if (options.size == 2) 0.25f else null, upgrade.progress)
            } finally {
                manager.stop()
            }
        }
    }

    fun `a failed upgrade is not retried`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Broken upgrade"))
        val runtime = TestRuntime { fake("--management", "--upgrade=fail") }
        val manager = manager(store, runtime, retries = RetryPolicy(maxRestarts = 1, delays = listOf(Duration.ZERO)))

        val failure = try {
            manager.start(world, "Player")
            throw AssertionError("The world started after a failed upgrade")
        } catch (error: SingleplayerCrashException) {
            error
        }

        assertEquals(CrashKind.UPGRADE, failure.crashReport.kind)
        assertEquals("Failed to fix files", manager.upgrade?.failure)
        assertEquals(1, runtime.attempts)
        WorldLock.acquire(store.directory(world)).close()
    }

    private class TestRuntime(
        private val installFailure: Throwable? = null,
        private val wrap: (ServerHandle) -> ServerHandle = { it },
        private val command: () -> List<String>,
    ) : SingleplayerRuntime {
        val calls = mutableListOf<String>()
        var attempts = 0
        var config: ServerConfig? = null
        var server: ServerHandle? = null

        override fun resolve(gameVersion: String): RuntimeManifest {
            calls += "resolve $gameVersion"
            return RuntimeManifest(
                gameVersion = gameVersion,
                java = 25,
                server = RuntimeAsset("server.jar", "https://example.org/server.jar"),
                fabric = RuntimeManifest.Fabric("0.20.1", "net.fabricmc.loader.impl.launch.knot.KnotServer"),
            )
        }

        override fun install(manifest: RuntimeManifest, progress: (String) -> Unit): InstalledRuntime {
            calls += "install"
            installFailure?.let { throw it }
            progress("Downloading server.jar")
            val directory = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "libreblock-test-runtime"))
            return InstalledRuntime(manifest, Files.writeString(directory.resolve("server.jar"), "server"), Files.createDirectories(directory.resolve("unpacked")), emptyList(), emptyList())
        }

        override fun server(directory: Path, config: ServerConfig, runtime: InstalledRuntime): ServerHandle {
            attempts++
            this.config = config
            return wrap(FabricServer(directory, config, runtime, command = command(), readyTimeout = 30.seconds)).also { server = it }
        }
    }

    private companion object {
        const val LOSS_CHECK = "singleplayer-loss-check"
    }
}
