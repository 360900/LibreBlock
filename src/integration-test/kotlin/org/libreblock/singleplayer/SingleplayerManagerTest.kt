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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.client.ShutdownWatchdog
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.OwnText
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.difficulty.WorldDifficulty
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostOptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostedWorld
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SavingWorldScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.packets.s2c.common.KickS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.test.LogCapture
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.util.SessionUtil
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.management.TypedGameRule
import org.libreblock.singleplayer.process.FakeServer
import org.libreblock.singleplayer.process.ProcessTestChild
import org.libreblock.singleplayer.process.RpcSignals
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.process.ServerStartException
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeAsset
import org.libreblock.singleplayer.runtime.RuntimeManifest
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.singleplayer.server.OperatorEntry
import org.libreblock.singleplayer.server.OperatorFile
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.terminal.RunConfiguration
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.singleplayer.creation.CreationFiles
import org.libreblock.singleplayer.creation.WorldCreation
import org.libreblock.util.json.Jackson
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.StandardOpenOption
import java.util.concurrent.ExecutorService
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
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
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipFile
import kotlin.time.TestTimeSource
import kotlin.concurrent.thread
import kotlin.system.exitProcess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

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

    /** The server falls back to the old file by itself; it has to get that file's settings, not the defaults. */
    fun `a save with damaged level data starts with the settings of the old level data`() {
        val store = store()
        for (name in listOf("Cut", "Empty")) {
            val world = store.create(SingleplayerWorld(name = name, gameMode = "Creative", difficulty = "Peaceful"))
            val save = Files.createDirectories(store.directory(world).resolve(ServerConfig.WORLD))
            val buffer = OutByteBuffer()
            buffer.writeNBT(mapOf("Data" to mapOf("GameType" to 2, "difficulty_settings" to mapOf("difficulty" to "hard", "hardcore" to 0.toByte(), "locked" to 0.toByte()))), false, true)
            GZIPOutputStream(Files.newOutputStream(LevelData.old(save))).use { it.write(buffer.toArray()) }
            Files.write(LevelData.file(save), Files.readAllBytes(LevelData.old(save)).let { it.copyOf(if (name == "Cut") it.size / 2 else 0) })
            val manager = manager(store, TestRuntime { fake() })
            try {
                manager.start(world, "Player")
                val properties = ServerFiles.read(store.directory(world))
                assertEquals("adventure", properties["gamemode"], name)
                assertEquals("hard", properties["difficulty"], name)
            } finally {
                manager.stop()
            }
        }
    }

    /** A rename whose level.dat swap failed midway leaves only level.dat_old: the save still starts as the existing world, never as a new one. */
    fun `a save left with only its old level data after a failed rename is not created anew`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Saved", gameMode = "Creative", difficulty = "Peaceful", seed = "42"))
        val save = Files.createDirectories(store.directory(world).resolve(ServerConfig.WORLD))
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("LevelName" to "Saved", "GameType" to 2, "difficulty_settings" to mapOf("difficulty" to "hard", "hardcore" to 0.toByte(), "locked" to 1.toByte()))), false, true)
        GZIPOutputStream(Files.newOutputStream(LevelData.file(save))).use { it.write(buffer.toArray()) }
        val failing = object : WorldFiles.FileSteps() {
            override fun move(from: Path, to: Path) {
                if (to.fileName.toString() == LevelData.FILE) throw IOException("Disk full")
                super.move(from, to)
            }
        }
        assertFalse(WorldFiles.replace(save, WorldFiles.read(LevelData.file(save)) + ("Data" to mapOf("LevelName" to "Renamed")), failing))
        assertFalse(Files.exists(LevelData.file(save)))
        assertTrue(Files.exists(LevelData.old(save)))

        val runtime = TestRuntime { fake() }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertNull(runtime.config!!.creation)
            val properties = ServerFiles.read(store.directory(world))
            assertEquals("adventure", properties["gamemode"])
            assertEquals("hard", properties["difficulty"])
            assertNull(properties["level-name"])
            assertNull(properties["level-seed"])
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
            val log = { runtime.server!!.logTail.filter { it.contains("Management minecraft:serversettings/view_distance/set") }.map { it.substringAfter("view_distance/set ") } }
            assertTrue(await { log().size == 2 })
            assertEquals(listOf("""{"distance":12}""", """{"distance":2}"""), log())
        } finally {
            manager.stop()
        }
    }

    fun `a changed distance does not make the tick wait for the server`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Wait"))
        val runtime = TestRuntime { fake("--management") }
        val manager = manager(store, runtime)
        val tasks = SingleplayerManager::class.java.getDeclaredField("tasks").apply { isAccessible = true }.get(manager) as ExecutorService
        val busy = CountDownLatch(1)
        val sent = { runtime.server!!.logTail.any { it.contains("view_distance/set ") } }
        try {
            manager.start(world, "Player")
            tasks.execute { busy.await(30, TimeUnit.SECONDS) }
            manager.followViewDistance(12)
            Thread.sleep(200)
            assertFalse(sent())
            busy.countDown()
            assertTrue(await { sent() })
        } finally {
            busy.countDown()
            manager.stop()
        }
    }

    fun `client ticks hand the pause and the distance options to the host`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Follow"))
        val runtime = TestRuntime { fake("--management") }
        var scaling = 1.0
        val manager = SingleplayerManager(store, runtime, accepted = { true }, javaVersion = 25, gameVersion = "26.4", entityScaling = { scaling })
        val session = createSession()
        session.world.loaded = true
        val ticker = SessionTicker(session).apply { init() }
        val tick = SessionTicker::class.java.getDeclaredMethod("tick").apply { isAccessible = true }
        val previous = TickTimer.GAME.paused
        val log = { prefix: String -> runtime.server!!.logTail.filter { it.contains(prefix) }.map { it.substringAfter(prefix) } }
        fun run(paused: Boolean) {
            TickTimer.GAME.paused = paused
            repeat(2) { tick.invoke(ticker) }
        }
        try {
            manager.start(world, "Player")
            manager.attach(session)
            SingleplayerSessions.attach(session, manager)
            session.profiles.block.simulationDistance = 14
            run(paused = false)
            scaling = 1.5
            run(paused = false)
            assertTrue(await { log("entity_broadcast_range/set ").isNotEmpty() })
            assertEquals(listOf("""{"distance":14}"""), log("simulation_distance/set "))
            assertEquals(listOf("""{"percentage_points":150}"""), log("entity_broadcast_range/set "))

            run(paused = true)
            session.world.ticks.state(20.0f, true)
            run(paused = true)
            run(paused = false)
            assertTrue(await { log("Console: tick ").size == 2 })
            // frozen by a command: a pause neither freezes nor releases it
            run(paused = true)
            run(paused = false)
            session.world.ticks.state(20.0f, false)
            run(paused = true)
            assertTrue(await { log("Console: tick ").size == 3 })
            assertEquals(listOf("freeze", "unfreeze", "freeze"), log("Console: tick "))
        } finally {
            TickTimer.GAME.paused = previous
            SingleplayerSessions.detach(session)
            manager.stop()
        }
    }

    fun `the kick of a hosted world that ends is no warning`() {
        val store = store()
        val manager = manager(store, TestRuntime { fake("--management") })
        val session = createSession()
        fun kick() = LogCapture.warnings("Kicked") {
            session::connection.forceSet(NetworkConnection(ServerAddress("test"), false).apply { state = ProtocolStates.PLAY })
            PlayPacketTestUtil.read(session, PlayPacketTestUtil.text("closing"), ::KickS2CP).handle(session)
        }.size
        try {
            manager.start(store.create(SingleplayerWorld(name = "Kick")), "Player")
            SingleplayerSessions.attach(session, manager)
            assertEquals(1, kick())
            manager.stop()
            assertEquals(0, kick())
        } finally {
            SingleplayerSessions.detach(session)
            manager.stop()
        }
    }

    fun `the storage and network options reach the server's properties`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Options"))
        val runtime = TestRuntime { fake("--management") }
        val manager = manager(store, runtime)
        val options = GameOptionsManager.options
        val previous = options.syncChunkWrites.value to options.useNativeTransport.value
        try {
            options.syncChunkWrites.set(true)
            options.useNativeTransport.set(false)
            manager.start(world, "Player")
            val properties = ServerFiles.read(store.directory(world))
            assertEquals("true", properties["sync-chunk-writes"])
            assertEquals("false", properties["use-native-transport"])
        } finally {
            manager.stop()
            options.syncChunkWrites.set(previous.first)
            options.useNativeTransport.set(previous.second)
        }
    }

    fun `saves and chunk failures check the disk space, also during the final save`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Notices"))
        val runtime = TestRuntime { fake("--management", "--slow-save", "--stop-failure") }
        val notices = AtomicInteger()
        val checks = AtomicInteger()
        var usable = WorldFiles.LOW_DISK
        val manager = SingleplayerManager(store, runtime, accepted = { true }, javaVersion = 25, gameVersion = "26.4", lowDiskNotice = { notices.incrementAndGet() }, usableSpace = { checks.incrementAndGet(); usable })
        val failure = "emit [19:16:48] [IO-Worker-1/ERROR]: Failed to save chunk 0,12"
        try {
            manager.start(world, "Player")
            runtime.server!!.console(failure)
            assertTrue(await { checks.get() == 1 })
            assertEquals(notices.get(), 0)
            usable--
            runtime.server!!.console(failure)
            assertTrue(await { notices.get() == 1 })
            manager.save()
            assertTrue(await { notices.get() == 2 })
        } finally {
            manager.stop()
        }
        assertTrue(await { notices.get() >= 3 })
    }

    /** The tick commands each started server got. */
    private class TickCommands {
        val servers = CopyOnWriteArrayList<CopyOnWriteArrayList<String>>()

        fun wrap(handle: ServerHandle): ServerHandle {
            val lines = CopyOnWriteArrayList<String>().also { servers += it }
            return object : ServerHandle by handle {
                override fun console(line: String) {
                    if (line.startsWith("tick ")) lines += line
                    handle.console(line)
                }
            }
        }
    }

    /** Pauses the running world and waits until the server was told to freeze it. */
    private fun pause(manager: SingleplayerManager, commands: TickCommands) {
        manager.attach(createSession())
        manager.followPause(paused = true, frozen = false)
        assertTrue(await { commands.servers.last() == listOf("tick freeze") })
    }

    fun `every switch of the pause reaches the server once and in order`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Held escape"))
        val commands = TickCommands()
        val runtime = TestRuntime(wrap = commands::wrap) { fake("--management") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            manager.attach(createSession())
            val expected = ArrayList<String>()
            for (paused in listOf(false, true, true, false, false, true, false, true, false)) {
                manager.followPause(paused, frozen = false)
                val command = if (paused) "tick freeze" else "tick unfreeze"
                if (command != (expected.lastOrNull() ?: "tick unfreeze")) expected += command
            }
            assertEquals(expected.size, 6)
            assertTrue(await { commands.servers.last() == expected })
        } finally {
            manager.stop()
        }
    }

    fun `entering the paused state schedules at most one save every ten seconds`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Pause save"))
        val actions = CopyOnWriteArrayList<String>()
        val render = Thread.currentThread()
        val ranOnRender = java.util.concurrent.atomic.AtomicBoolean()
        val runtime = TestRuntime(wrap = { server ->
            object : ServerHandle by server {
                override fun console(line: String) {
                    if (line.startsWith("save-all")) ranOnRender.set(Thread.currentThread() === render)
                    if (line.startsWith("save-all") || line.startsWith("tick ")) actions += line
                    server.console(line)
                }
            }
        }) { fake() }
        val clock = TestTimeSource()
        val manager = SingleplayerManager(store, runtime, accepted = { true }, pauseClock = clock)
        try {
            manager.start(world, "Player")
            manager.attach(createSession())
            for ((index, elapsed) in listOf(0, 9999, 1).withIndex()) {
                clock += elapsed.milliseconds
                manager.followPause(paused = true, frozen = false)
                assertTrue(await { actions.count { it == "tick freeze" } == index + 1 })
                if (index != 1) assertTrue(await(2.seconds) { actions.count { it == "save-all" } == if (index == 0) 1 else 2 }, actions.toString())
                manager.followPause(paused = false, frozen = false)
                assertTrue(await { actions.count { it == "tick unfreeze" } == index + 1 })
                assertEquals(actions.count { it.startsWith("save-all") }, if (index == 2) 2 else 1, actions.toString())
            }
            assertFalse(ranOnRender.get())
        } finally {
            manager.stop()
        }
    }

    fun `freeze and resume do not wait for the non-flushing save reply`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Slow pause save"))
        val commands = TickCommands()
        RpcSignals().use { signals ->
            val method = "minecraft:server/save"
            val runtime = TestRuntime(wrap = commands::wrap) { fake("--management", signals.option, "--gate=$method") }
            val manager = manager(store, runtime)
            try {
                manager.start(world, "Player")
                manager.attach(createSession())
                manager.followPause(paused = true, frozen = false)
                assertTrue(signals.await(method, 3.seconds))
                assertEquals(commands.servers.single(), listOf("tick freeze"))
                assertTrue(await { runtime.server!!.logTail.any { it.contains("""$method {"flush":false}""") } })
                manager.followPause(paused = false, frozen = false)
                assertTrue(await(1.seconds) { commands.servers.single() == listOf("tick freeze", "tick unfreeze") })
            } finally {
                runCatching { signals.release(method) }
                manager.stop()
            }
        }
    }

    fun `a disk-full child failure is not retried even if its crash log cannot be written`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Disk full"))
        Files.writeString(Files.createDirectories(store.directory(world)).resolve(CrashHandler.CRASH_DIR), "cannot make a folder here")
        val reason = DiskSpaceFailure.reasons.first()
        val runtime = TestRuntime(wrap = { server ->
            object : ServerHandle by server {
                override fun start(cancelled: () -> Boolean, progress: (OwnText) -> Unit) {
                    throw ServerStartException("server", 1, listOf("Caused by: java.nio.file.FileSystemException: world/part: $reason"), "exited")
                }
            }
        }) { fake() }
        val manager = manager(store, runtime)
        val failure = expectThrows(SingleplayerDiskSpaceException::class.java) { manager.start(world, "Player") }
        assertEquals(failure.hint?.english, "Free some space before retrying.")
        assertEquals(runtime.attempts, 1)
        assertEquals(manager.error?.kind, CrashKind.DISK_SPACE)
        assertEquals(manager.error?.retryable, false)
        assertNull(manager.crash)
        store.lock(world).close()
    }

    fun `locking difficulty holds a temporary operator only through confirmation`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Lock"))
        val runtime = TestRuntime { fake("--management", "--existing-operator") }
        val manager = manager(store, runtime)
        val hostId = ResolvableProfile.offline("Player").toString()
        try {
            manager.start(world, "Player")
            val session = createSession()
            manager.attach(session)
            val before = operators(store, world)
            val sent = CountDownLatch(1)
            val work = java.util.concurrent.FutureTask {
                manager.lockDifficulty(session) {
                    assertEquals(operators(store, world)[hostId]?.first, 2)
                    assertFalse(manager.allowCommands)
                    sent.countDown()
                }
            }
            thread(isDaemon = true) { work.run() }
            assertTrue(sent.await(5, TimeUnit.SECONDS))
            assertFalse(work.isDone)
            assertEquals(operators(store, world)[hostId]?.first, 2)
            session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, locked = true)
            work.get(8, TimeUnit.SECONDS)
            assertEquals(operators(store, world), before)
            assertFalse(world.allowCommands)
            assertFalse(manager.allowCommands)
        } finally {
            manager.stop()
        }
    }

    fun `failed and interrupted difficulty locks revoke the temporary operator`() {
        for (outcome in listOf("failure", "leave", "kill")) {
            val store = store()
            val world = store.create(SingleplayerWorld(name = outcome))
            val runtime = TestRuntime { fake("--management", "--existing-operator") }
            val manager = manager(store, runtime)
            val hostId = ResolvableProfile.offline("Player").toString()
            try {
                manager.start(world, "Player")
                val session = createSession()
                manager.attach(session)
                val before = operators(store, world)
                val lock = {
                    manager.lockDifficulty(session) {
                        assertEquals(operators(store, world)[hostId]?.first, 2)
                        when (outcome) {
                            "failure" -> throw IOException("Could not send the lock")
                            "leave" -> manager.detach()
                            else -> {
                                val server = ProcessHandle.of(runtime.server!!.pid).orElseThrow()
                                assertTrue(server.destroyForcibly())
                                server.onExit().get(5, TimeUnit.SECONDS)
                            }
                        }
                    }
                }
                if (outcome == "failure") expectThrows(IOException::class.java) { lock() } else lock()
                if (outcome == "kill") assertTrue(await { manager.state == SingleplayerState.CRASHED })
                assertEquals(operators(store, world), before)
                assertFalse(world.allowCommands)
            } finally {
                manager.stop()
            }
        }
    }

    private fun consoleLockRuntime(store: WorldStore, world: SingleplayerWorld, session: PlaySession, refuseDeop: Boolean = false, vararg options: String) =
        TestRuntime(wrap = { server ->
            object : ServerHandle by server {
                override val management get() = null

                override fun console(line: String) {
                    if (line == "deop Player" && refuseDeop) return
                    server.console(line)
                    if (line == "op Player" || line == "deop Player") {
                        val granting = line == "op Player"
                        check(await { runCatching { (host in operators(store, world)) == granting }.getOrDefault(false) }) {
                            "The fake server did not persist '$line': ${server.logTail}"
                        }
                        session.player.permissionLevel = if (granting) 4 else 0
                    }
                }
            }
        }) { fake("--management", "--existing-operator", *options) }

    fun `the console grants the difficulty lock then takes back the operator rights`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Console lock"))
        val session = createSession()
        val runtime = consoleLockRuntime(store, world, session)
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            manager.attach(session)
            val before = operators(store, world)
            manager.lockDifficulty(session) {
                assertEquals(operators(store, world)[host]?.first, 4)
                assertFalse(manager.allowCommands)
                session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, locked = true)
            }
            assertEquals(operators(store, world), before)
            assertTrue(runtime.server!!.isAlive)
            assertFalse(manager.difficultyLockClosed)
            assertFalse(Files.exists(store.directory(world).resolve(".difficulty-lock-operator")))
        } finally {
            manager.stop()
        }
    }

    fun `publishing while paused releases the world before the restart and on the published server`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Paused publish"))
        val commands = TickCommands()
        val runtime = TestRuntime(wrap = commands::wrap) { fake("--management") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            pause(manager, commands)
            manager.detach()
            assertTrue(manager.rebind(LanHost.freePort()).published)
            assertEquals(commands.servers, listOf(listOf("tick freeze", "tick unfreeze"), listOf("tick unfreeze")))

            // the old session still ticks paused until the client joins again
            manager.followPause(paused = true, frozen = false)
            Thread.sleep(200)
            assertEquals(commands.servers.last(), listOf("tick unfreeze"))
            manager.attach(createSession())
            manager.followPause(paused = true, frozen = false)
            Thread.sleep(200)
            assertEquals(commands.servers.last(), listOf("tick unfreeze"))
            assertTrue(runtime.server!!.logTail.none { it.contains("minecraft:server/save") })
            assertFalse(Files.exists(store.directory(world).resolve(SingleplayerManager.PAUSED)))
        } finally {
            manager.stop()
        }
    }

    fun `a restart for LAN that can not write its files releases the world`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Full disk"))
        var full = false
        val manager = manager(store, TestRuntime(launching = { if (full) throw IOException(DiskSpaceFailure.reasons.first()) }) { fake("--management") })
        try {
            manager.start(world, "Player")
            full = true
            val failure = expectThrows(SingleplayerDiskSpaceException::class.java) { manager.rebind(LanHost.freePort()) }
            assertTrue(failure.message!!.endsWith("ran out of disk space"))
            assertEquals(manager.state, SingleplayerState.FAILED)
            WorldLock.acquire(store.directory(world)).close()

            full = false
            manager.start(world, "Player")
        } finally {
            manager.stop()
        }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `leaving while paused releases the world, also at the next start`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Paused leave"))
        val commands = TickCommands()
        val runtime = TestRuntime(wrap = commands::wrap) { fake("--management") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            pause(manager, commands)
            manager.detach()
            manager.stop()
            assertEquals(commands.servers.last(), listOf("tick freeze", "tick unfreeze"))

            manager.start(world, "Player")
            assertEquals(commands.servers.last(), listOf("tick unfreeze"))
            manager.stop()
            manager.start(world, "Player")
            assertEquals(commands.servers.last(), emptyList<String>())
        } finally {
            manager.stop()
        }
    }

    fun `a pause cut off by a crash is released at the next start, a player's freeze is not`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Paused crash"))
        val commands = TickCommands()
        val runtime = TestRuntime(wrap = commands::wrap) { fake("--management") }
        val manager = manager(store, runtime)
        val mark = store.directory(world).resolve(SingleplayerManager.PAUSED)
        fun kill() {
            ProcessHandle.of(runtime.server!!.pid).orElseThrow().destroyForcibly()
            assertTrue(await { manager.state == SingleplayerState.CRASHED })
        }
        try {
            manager.start(world, "Player")
            pause(manager, commands)
            assertTrue(Files.exists(mark))
            kill()

            manager.start(world, "Player")
            assertEquals(commands.servers.last(), listOf("tick unfreeze"))
            assertFalse(Files.exists(mark))

            // frozen by a command: pausing takes no hold of it, so nothing is released later
            manager.attach(createSession())
            manager.followPause(paused = true, frozen = true)
            kill()
            assertFalse(Files.exists(mark))
            manager.start(world, "Player")
            assertEquals(commands.servers.last(), emptyList<String>())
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

    /** Waits until the server has logged every line written before now, then returns the lines after this marker. */
    private fun mark(runtime: TestRuntime, name: String): () -> List<String> {
        val line = "Console: mark $name"
        runtime.server!!.console("mark $name")
        assertTrue(await { runtime.server!!.logTail.any { it.endsWith(line) } }, name)
        return { runtime.server!!.logTail.dropWhile { !it.endsWith(line) }.drop(1) }
    }

    /** `ops.json` as the server last wrote it: level and bypass by player id. */
    private fun operators(store: WorldStore, world: SingleplayerWorld): Map<String, Pair<Int, Boolean>> {
        val file = store.directory(world).resolve(ServerFiles.OPERATORS)
        if (!Files.exists(file)) return emptyMap()
        return OperatorFile.read(Files.readString(file)).associate { it.uuid.toString() to (it.level to it.bypassesPlayerLimit) }
    }

    private fun saveOperators(store: WorldStore, world: SingleplayerWorld, vararg entries: Triple<String, String, Int>) {
        Files.createDirectories(store.directory(world))
        Files.writeString(store.directory(world).resolve(ServerFiles.OPERATORS), OperatorFile.write(entries.map { (id, name, level) -> OperatorEntry(UUID.fromString(id), name, level) }))
    }

    private val host = ResolvableProfile.offline("Player").toString()

    fun `a damaged temporary operator marker removes only the host entry at the next start`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Marker"))
        val directory = store.directory(world)
        val guest = UUID.randomUUID()
        saveOperators(store, world, Triple(host, "Player", 4), Triple(guest.toString(), "Guest", 3))
        val mark = ServerFiles.markTemporaryOperator(directory, UUID.fromString(host))
        Files.write(mark, byteArrayOf(-1, -1))
        val manager = manager(store, TestRuntime { fake("--management") })
        try {
            manager.start(world, "Player")
            assertFalse(Files.exists(mark))
            assertEquals(operators(store, world), mapOf(guest.toString() to (3 to false)))
        } finally {
            manager.stop()
        }
    }

    fun `forced game mode starts on, is not saved and moves only players below level 2`() {
        for (allow in listOf(true, false)) {
            val store = store(); val world = store.create(SingleplayerWorld(name = "Force$allow", allowCommands = allow))
            Files.createDirectories(store.directory(world))
            ServerFiles.properties(store.directory(world), mapOf("force-gamemode" to "true"))
            val runtime = TestRuntime { fake("--management", "--existing-operator", "--operator-level=2") }; val manager = manager(store, runtime)
            val saved = { ServerFiles.read(store.directory(world))["force-gamemode"] }
            try {
                manager.start(world, "Player"); assertTrue(manager.forcedGameMode)
                assertEquals(saved(), "false")
                fun moved(name: String, action: () -> Unit): Set<String> {
                    val lines = mark(runtime, name)
                    action()
                    mark(runtime, "$name done")
                    return lines().filter { "gamemode adventure " in it }.map { it.substringAfterLast(' ') }.toSet()
                }
                val low = if (allow) setOf("Guest") else setOf("Guest", "Player")
                assertEquals(moved("default") { manager.setDefaultGameMode(Gamemodes.ADVENTURE) }, low)
                assertEquals(moved("off") { assertTrue(manager.setForcedGameMode(false)); manager.setDefaultGameMode(Gamemodes.ADVENTURE) }, emptySet<String>())
                assertFalse(manager.forcedGameMode)
                assertEquals(moved("on") { assertTrue(manager.setForcedGameMode(true)) }, low)
                assertTrue(manager.setForcedGameMode(false))
                assertTrue(runtime.server!!.logTail.none { it.contains("Native:") || it.contains("force_game_mode") })
                manager.stop()
                assertEquals(saved(), "false")
                manager.start(world, "Player"); assertTrue(manager.forcedGameMode)
            } finally { manager.stop() }
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `a force change whose pass cannot run keeps the last value`() {
        for (mode in listOf("stall", "malformed")) {
            val store = store(); val world = store.create(SingleplayerWorld(name = "Refused$mode"))
            val runtime = TestRuntime { fake("--management", "--operators=$mode") }; val manager = manager(store, runtime)
            try {
                manager.start(world, "Player")
                assertTrue(manager.setForcedGameMode(false), mode)
                assertFalse(manager.setForcedGameMode(true), mode)
                assertFalse(manager.forcedGameMode, mode)
            } finally { manager.stop() }
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `refresh reads external changes and keeps the last value when a read stalls or is malformed`() {
        for (mode in listOf("ok", "stall", "malformed")) {
            val store = store(); val world = store.create(SingleplayerWorld(name = "Refresh$mode"))
            saveOperators(store, world, Triple(FakeServer.GUEST, "Guest", 2))
            val runtime = TestRuntime { fake("--management", "--operators=$mode") }; val manager = manager(store, runtime)
            try {
                manager.start(world, "Player"); assertTrue(manager.commandAccess)
                runtime.server!!.console("deop Guest")
                mark(runtime, "external")
                assertTrue(manager.commandAccess)
                val before = System.nanoTime()
                manager.refresh()
                assertTrue(System.nanoTime() - before < 8.seconds.inWholeNanoseconds, mode)
                assertEquals(manager.commandAccess, mode != "ok", mode)
            } finally { manager.stop() }
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `guest command access starts from the saved operator levels without asking the server`() {
        val cases = listOf(
            emptyList<Triple<String, String, Int>>() to false,
            listOf(Triple(FakeServer.GUEST, "Guest", 1)) to false,
            listOf(Triple(FakeServer.GUEST, "Guest", 2)) to true,
            listOf(Triple(FakeServer.OPERATOR, "Operator", 3)) to true,
            listOf(Triple(host, "Player", 4)) to false,
        )
        for ((index, case) in cases.withIndex()) {
            val (entries, access) = case
            val store = store(); val world = store.create(SingleplayerWorld(name = "Access$index"))
            saveOperators(store, world, *entries.toTypedArray())
            val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
            try {
                manager.start(world, "Player"); assertEquals(manager.commandAccess, access, entries.toString())
                mark(runtime, "started")
                assertTrue(runtime.server!!.logTail.none { it.contains("Management minecraft:operators") })
            } finally { manager.stop() }
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `the first start of a new world reports no missing operator file`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Fresh"))
        val manager = manager(store, TestRuntime { fake("--management") })
        val previous = System.err
        val errors = ByteArrayOutputStream()
        System.setErr(PrintStream(errors, true))
        try {
            manager.start(world, "Player"); assertFalse(manager.commandAccess)
        } finally {
            System.setErr(previous)
            manager.stop()
        }
        assertFalse(ServerFiles.OPERATORS in errors.toString(), errors.toString())
    }

    fun `an operator without a level counts only when the default level can be read`() {
        for ((default, access) in listOf("1" to false, "3" to true, "error" to true)) {
            val store = store(); val world = store.create(SingleplayerWorld(name = "Default$default"))
            saveOperators(store, world, Triple(FakeServer.OPERATOR, "Operator", 2))
            val runtime = TestRuntime { fake("--management", "--guest-access", "--guest-level=none", "--default-level=$default") }; val manager = manager(store, runtime)
            try {
                manager.start(world, "Player"); assertTrue(manager.commandAccess)
                runtime.server!!.console("deop Operator")
                mark(runtime, "deop")
                manager.refresh()
                assertEquals(manager.commandAccess, access, default)
            } finally { manager.stop() }
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `a guest joining a published world gets the default game mode while forced`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Join"))
        val runtime = TestRuntime { fake("--management", "--join-on-save") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertTrue(manager.forcedGameMode); manager::published.forceSet(true)
            val joined = mark(runtime, "join")
            manager.save()
            assertTrue(await { joined().any { it.contains("Console: gamemode survival Guest") } })
            mark(runtime, "drained")
            assertTrue(joined().none { it.contains("Console: gamemode survival Player") })
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `command access sets guests to level 2 directly, keeps their bypass and restores them`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Guests", allowCommands = true))
        val runtime = TestRuntime { fake("--management", "--guest-access", "--guest-level=3", "--guest-bypass") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            assertEquals(operators(store, world)[FakeServer.GUEST], 3 to true)
            val on = mark(runtime, "on")
            manager.setCommandAccess(true)
            assertEquals(operators(store, world)[FakeServer.GUEST], 2 to true)
            mark(runtime, "off")
            val add = on().single { it.contains("Management minecraft:operators/add") }
            assertTrue(add.contains(FakeServer.GUEST) && add.contains(""""permissionLevel":2""") && !add.contains("bypassesPlayerLimit"), add)
            assertTrue(on().none { it.contains("Management minecraft:operators/remove") })
            manager.setCommandAccess(false)
            assertNull(operators(store, world)[FakeServer.GUEST])
            assertEquals(operators(store, world)[host], 4 to false)
            manager::published.forceSet(false)
            manager.setCommandAccess(false)
            assertEquals(operators(store, world)[FakeServer.GUEST], 3 to true)
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `promotes guests without operator entries to level 2 and removes them again`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Promote", allowCommands = true))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertFalse(manager.commandAccess)
            manager::published.forceSet(true)
            manager.setCommandAccess(true)
            assertEquals(operators(store, world)[FakeServer.GUEST], 2 to false)
            manager::published.forceSet(false)
            manager.setCommandAccess(true)
            assertNull(operators(store, world)[FakeServer.GUEST])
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
                assertEquals(operators(store, world)[id], 2 to false, options.toString())
                assertEquals(operators(store, world)[FakeServer.GUEST], 2 to false, options.toString())
            } finally { manager.stop() }
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `a guest already at the wanted level keeps its operator entry on join`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Kept", allowCommands = true))
        val runtime = TestRuntime { fake("--management", "--guest-access", "--join-on-save") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            val chosen = mark(runtime, "chosen")
            manager.setCommandAccess(true)
            manager.save()
            assertTrue(await { chosen().dropWhile { !it.contains("Management minecraft:server/save") }.count { it.contains("Management minecraft:players ") } >= 1 })
            mark(runtime, "drained")
            assertTrue(chosen().none { it.contains("Management minecraft:operators/") })
            assertEquals(operators(store, world)[FakeServer.GUEST], 2 to false)
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `implicit changes, publishing and joins keep mixed guest levels`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Mixed", allowCommands = true))
        val runtime = TestRuntime { fake("--management", "--existing-operator", "--operator-level=3", "--guest-access", "--guest-level=1", "--join-on-save") }; val manager = manager(store, runtime)
        val mixed = mapOf(FakeServer.OPERATOR to (3 to false), FakeServer.GUEST to (1 to false), host to (4 to false))
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            assertEquals(operators(store, world), mixed)
            manager.setAllowCommands(true)
            assertEquals(operators(store, world), mixed)
            val joined = mark(runtime, "join")
            manager.save()
            assertTrue(await { joined().any { it.contains("Management minecraft:operators ") } })
            mark(runtime, "drained")
            assertEquals(operators(store, world), mixed)
            assertTrue(manager.rebind(LanHost.freePort()).published)
            assertEquals(operators(store, world), mixed)
            manager.refresh()
            assertTrue(manager.commandAccess)
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `command access and LAN in one Apply give the first guest the level`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Together", allowCommands = true))
        val runtime = TestRuntime { fake("--management", "--join-on-save") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            HostedWorld.apply(manager, HostOptionsSpec.Changes(commandAccess = true, scope = HostOptionsSpec.Scope(false, LanHost.freePort())), {}) { assertTrue(manager.rebind(it.port).published) }
            assertTrue(await { manager.published })
            assertNull(operators(store, world)[FakeServer.GUEST])
            manager.save()
            assertTrue(await { operators(store, world)[FakeServer.GUEST] == 2 to false })
            assertTrue(manager.commandAccess)
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `grants follow the host player's live permission, which a restart keeps`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Live", allowCommands = false))
        val runtime = TestRuntime { fake("--management", "--default-level=2") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            assertFalse(manager.allowCommands)
            manager.setCommandAccess(true)
            assertNull(operators(store, world)[FakeServer.GUEST])
            runtime.server!!.console("op Player")
            mark(runtime, "promoted")
            assertTrue(manager.allowCommands)
            manager.setCommandAccess(true)
            assertEquals(operators(store, world)[FakeServer.GUEST], 2 to false)
            assertTrue(manager.rebind(LanHost.freePort()).published)
            assertTrue(world.allowCommands)
            assertEquals(operators(store, world)[host], 4 to false)
            assertTrue(manager.allowCommands); assertTrue(manager.commandAccess)
            runtime.server!!.console("deop Player")
            mark(runtime, "demoted")
            assertFalse(manager.allowCommands)
            val demoted = mark(runtime, "after")
            manager.setCommandAccess(true)
            mark(runtime, "drained")
            assertTrue(demoted().none { it.contains("Management minecraft:operators/add") })
            assertFalse(manager.rebind(null).published)
            assertFalse(world.allowCommands)
            assertNull(operators(store, world)[host])
            assertFalse(manager.allowCommands)
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `permission changes run the enforcement pass by the confirmed levels`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Enforce", allowCommands = false))
        val runtime = TestRuntime { fake("--management", "--guest-access", "--guest-level=1") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertTrue(manager.forcedGameMode)
            val low = mark(runtime, "low")
            manager.setCommandAccess(true)
            mark(runtime, "allowed")
            assertTrue(low().any { it.contains("Console: gamemode survival Player") })
            assertTrue(low().any { it.contains("Console: gamemode survival Guest") })
            val allowed = mark(runtime, "allow")
            manager.setAllowCommands(true)
            mark(runtime, "drained")
            assertTrue(allowed().any { it.contains("Console: gamemode survival Guest") })
            assertTrue(allowed().none { it.contains("Console: gamemode survival Player") })
            assertEquals(operators(store, world)[FakeServer.GUEST], 1 to false)
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `a forced join after defaultgamemode uses the mode handed over, and nothing changes with force off`() {
        for (forced in listOf(true, false)) {
            val store = store(); val world = store.create(SingleplayerWorld(name = "Fallback$forced"))
            val runtime = TestRuntime { fake("--management", "--game-mode=error", "--join-on-save") }; val manager = manager(store, runtime)
            try {
                manager.start(world, "Player"); manager::published.forceSet(true)
                assertTrue(manager.setForcedGameMode(forced))
                val handed = mark(runtime, "handed")
                manager.setDefaultGameMode(Gamemodes.ADVENTURE)
                assertEquals(manager.defaultGameMode, Gamemodes.SURVIVAL)
                mark(runtime, "set")
                assertTrue(handed().any { it.contains("Console: defaultgamemode adventure") })
                assertEquals(handed().any { it.contains("Console: gamemode adventure Guest") }, forced)
                assertEquals(handed().any { it.contains("Console: gamemode adventure Player") }, forced)
                val joined = mark(runtime, "join")
                manager.save()
                if (forced) assertTrue(await { joined().any { it.contains("Console: gamemode adventure Guest") } })
                assertTrue(await { joined().any { it.contains("Management minecraft:operators ") } })
                mark(runtime, "drained")
                assertTrue(joined().none { it.contains("Console: gamemode survival") })
                if (!forced) assertTrue(joined().none { it.contains("Console: gamemode") })
            } finally { manager.stop() }
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `an implicit force change the server cannot take leaves the console edits after it`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Implicit"))
        val runtime = TestRuntime { fake("--management", "--operators=malformed", "--game-mode=error") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertTrue(manager.setForcedGameMode(false))
            val applied = mark(runtime, "apply")
            val rejected = CopyOnWriteArrayList<Boolean>()
            HostedWorld.apply(manager, HostOptionsSpec.Changes(forcedGameMode = true, defaultGameMode = Gamemodes.CREATIVE), {}, { rejected += it }) {}
            assertTrue(await { applied().any { it.contains("Console: defaultgamemode creative") } })
            assertTrue(applied().any { it.contains("Management minecraft:operators") })
            assertTrue(rejected.isEmpty())
            assertFalse(manager.forcedGameMode)
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `turning commands off takes promoted guests back`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Disable", allowCommands = true))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); manager::published.forceSet(true)
            manager.setCommandAccess(true)
            assertEquals(operators(store, world)[FakeServer.GUEST], 2 to false)
            manager.setAllowCommands(false)
            assertNull(operators(store, world)[FakeServer.GUEST])
            assertNull(operators(store, world)[host])
        } finally { manager.stop() }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `publishing keeps guest command access and forced game mode over the restart`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Publish", allowCommands = true))
        val runtime = TestRuntime { fake("--management") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player"); assertFalse(manager.commandAccess)
            manager.setCommandAccess(true)
            assertTrue(manager.setForcedGameMode(false))
            assertTrue(manager.rebind(LanHost.freePort()).published)
            assertEquals("false", ServerFiles.read(store.directory(world))["force-gamemode"])
            assertTrue(manager.commandAccess)
            manager.refresh(); assertFalse(manager.forcedGameMode)
            manager.setAllowCommands(true)
            assertEquals(operators(store, world)[FakeServer.GUEST], 2 to false)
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

    fun `a running server is waited for, not polled`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Watched"))
        val polls = AtomicInteger()
        val wrap = { handle: ServerHandle ->
            object : ServerHandle by handle {
                override val isAlive: Boolean get() {
                    if (Thread.currentThread().name == "singleplayer-watchdog") polls.incrementAndGet()
                    return handle.isAlive
                }
            }
        }
        val runtime = TestRuntime(wrap = wrap) { fake("--management", "--level") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            Thread.sleep(500)
            assertTrue(polls.get() <= 1, "asked ${polls.get()} times")
            ProcessHandle.of(runtime.server!!.pid).ifPresent { it.destroyForcibly() }
            assertTrue(await { manager.state == SingleplayerState.CRASHED })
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

    fun `leaving a hosted world draws nothing until the guests are removed, then saves and stops it, then returns to the title screen`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Leave"))
        val signals = RpcSignals()
        val runtime = TestRuntime { fake("--management", signals.option, "--gate=$KICK,$STOP") }; val manager = manager(store, runtime)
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
            val nextFrame = {
                val frame = CompletableFuture<Any?>()
                context.afterFrame += { frame.complete(top()) }
                frame.get(30, TimeUnit.SECONDS)
            }
            val drawn = CopyOnWriteArrayList<Any?>()
            manager::state.observe(this) { state ->
                if (state != SingleplayerState.STOPPED) return@observe
                fun record() {
                    context.afterFrame += {
                        val layout = top()
                        drawn += layout
                        if (layout !is TitleScreen) record()
                    }
                }
                record()
            }
            val renderThread = CompletableFuture<Thread>()
            context.rendering.runOnRenderThread {
                renderThread.complete(Thread.currentThread())
                PauseMenu.leaveWorld(gui)
            }

            // the host holds the kick: the render thread waits for it, so with the connection closed, no frame is drawn and "Saving world" is not shown yet
            assertTrue(signals.await(KICK))
            val removing = { renderThread.get(30, TimeUnit.SECONDS).stackTrace.any { it.className == SingleplayerManager::class.java.name && it.methodName.startsWith("departGuests") } }
            assertTrue(await { removing() })
            val resumed = CompletableFuture<Any?>()
            context.afterFrame += { resumed.complete(top()) }
            assertFalse(top() is WorldMessageScreen)
            assertTrue(session.state.disconnected)
            assertEquals(0, signals.count(STOP))
            assertTrue(removing())
            assertFalse(resumed.isDone)
            signals.release(KICK)

            // the host holds the stop: frames go on, from the first one showing "Saving world" while the world is stopping
            assertTrue(signals.await(STOP))
            val shown = resumed.get(30, TimeUnit.SECONDS)
            assertTrue(shown is WorldMessageScreen && shown.text.message == ScreenText.tr(context, PauseMenu.SAVING).message)
            assertTrue(nextFrame() === shown)
            assertEquals(manager.state, SingleplayerState.STOPPING)
            signals.release(STOP)

            assertTrue(await(30.seconds) { drawn.lastOrNull() is TitleScreen })
            assertEquals(client.state, ClientStates.TITLE)
            val saving = drawn.filterIsInstance<WorldMessageScreen>()
            assertTrue(saving.any { it !== shown })
            assertTrue(drawn.indexOfFirst { it is TitleScreen } > drawn.indexOfLast { it is WorldMessageScreen })

            assertTrue(await { !server.isAlive })
            assertEquals(1, signals.count(KICK))
            assertEquals(manager.state, SingleplayerState.STOPPED)
            assertEquals(store.get(world.id)?.lastExit?.expected, true)
        } finally {
            SingleplayerSessions.detach(session)
            manager.stop()
            client.stop()
            signals.close()
        }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `Save and Quit kicks the guests once, without waiting for a thread that holds the manager`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Held"))
        val signals = RpcSignals()
        val runtime = TestRuntime { fake("--management", signals.option) }; val manager = manager(store, runtime)
        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        try {
            manager.start(world, "Player")
            val holder = thread(isDaemon = true) { synchronized(manager) { held.countDown(); release.await() } }
            assertTrue(held.await(10, TimeUnit.SECONDS))
            val quitting = thread(isDaemon = true) {
                manager.departGuests()
                manager.stop()
            }
            assertTrue(signals.await(KICK))
            assertTrue(quitting.isAlive)
            release.countDown()
            holder.join(10_000)
            quitting.join(30_000)
            assertFalse(quitting.isAlive)
            assertTrue(signals.await(STOP))
            assertEquals(1, signals.count(KICK))
            assertEquals(manager.state, SingleplayerState.STOPPED)
        } finally {
            release.countDown()
            manager.stop()
            signals.close()
        }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `Save and Quit reads the players and kicks them within one deadline`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Deadline"))
        val signals = RpcSignals()
        val runtime = TestRuntime { fake("--management", signals.option, "--gate=$PLAYERS,$KICK") }; val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            val started = TimeSource.Monotonic.markNow()
            val quitting = thread(isDaemon = true) {
                manager.departGuests(4.seconds)
                manager.stop()
            }
            assertTrue(signals.await(PLAYERS))
            Thread.sleep(3000)
            signals.release(PLAYERS)
            // the kick is never answered: the stop follows once the deadline of both calls has passed, not 4 seconds after the kick
            assertTrue(signals.await(KICK))
            assertTrue(signals.await(STOP))
            val elapsed = started.elapsedNow()
            assertTrue(elapsed >= 4.seconds && elapsed < 6.5.seconds, "the stop came after $elapsed")
            quitting.join(30_000)
            assertFalse(quitting.isAlive)
            assertEquals(1, signals.count(KICK))
        } finally {
            manager.stop()
            signals.close()
        }
        WorldLock.acquire(store.directory(world)).close()
    }

    fun `leaving a hosted world whose server never answers the kick still reaches the title screen`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Hung"))
        val signals = RpcSignals()
        val runtime = TestRuntime { fake("--management", signals.option, "--gate=$KICK") }; val manager = manager(store, runtime)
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
            context.rendering.runOnRenderThread { PauseMenu.leaveWorld(gui) }

            assertTrue(signals.await(KICK))
            assertTrue(signals.await(STOP, SingleplayerManager.GUEST_REMOVAL_LIMIT + 10.seconds))
            assertTrue(await(60.seconds) { top() is TitleScreen })
            assertTrue(await(30.seconds) { !server.isAlive })
            assertEquals(client.state, ClientStates.TITLE)
            assertEquals(1, signals.count(KICK))
        } finally {
            SingleplayerSessions.detach(session)
            manager.stop()
            client.stop()
            signals.close()
        }
        WorldLock.acquire(store.directory(world)).close()
    }

    @Test(timeOut = 60_000)
    fun `Saving world redraws, resizes and closes while the acknowledged save is hung`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Waiting for save"))
        val signals = RpcSignals()
        val runtime = TestRuntime { fake("--management", signals.option, "--gate=${FakeServer.SAVING}") }
        val manager = manager(store, runtime)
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
            context.rendering.runOnRenderThread {
                context.window.size = Vec2i(640, 480)
                PauseMenu.leaveWorld(gui)
            }

            assertTrue(signals.await(FakeServer.SAVING))
            val before = CompletableFuture<Pair<WorldMessageScreen, Int>>()
            context.afterFrame += {
                val screen = gui.gui.screens.first() as WorldMessageScreen
                before.complete(screen to screen.width)
            }
            val (screen, width) = before.get(10, TimeUnit.SECONDS)
            assertEquals(screen.text.message, ScreenText.tr(context, PauseMenu.SAVING).message)

            val resized = CompletableFuture<Int>()
            context.queue += {
                context.window.size = Vec2i(1000, 600)
                context.afterFrame += {
                    val drawn = gui.gui.screens.first() as WorldMessageScreen
                    assertTrue(drawn === screen)
                    resized.complete(drawn.width)
                }
            }
            assertTrue(resized.get(10, TimeUnit.SECONDS) > width)
            assertEquals(manager.state, SingleplayerState.STOPPING)
            assertTrue(manager.saving)

            context.queue += { context.events.fire(WindowCloseEvent(context, context.window)) }
            assertTrue(await { context.state == RenderingStates.STOPPED })
            assertTrue(server.isAlive)
            assertEquals(signals.count(STOP), 1)

            signals.release(FakeServer.SAVING)
            assertTrue(await { manager.state == SingleplayerState.STOPPED })
            assertEquals(server.exitCode, 0)
        } finally {
            runCatching { signals.release(FakeServer.SAVING) }
            SingleplayerSessions.detach(session)
            manager.stop()
            client.stop()
            signals.close()
        }
    }

    /** Hosts a world on a fake server with [options] and opens its saving screen; [action] gets the thread that saves and stops. */
    private fun saving(signals: RpcSignals, vararg options: String, action: (SingleplayerManager, ServerHandle, SavingWorldScreen, Thread) -> Unit) {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Slow save"))
        val runtime = TestRuntime { fake("--management", signals.option, *options) }
        val manager = manager(store, runtime)
        LibreBlockSIT.setup()
        try {
            manager.start(world, "Player")
            val server = runtime.server!!
            val renderer = GuiRenderTestUtil.create()
            renderer.context.session = createPlaySession()
            val screen = SavingWorldScreen(renderer, manager, patience = 1.seconds)
            val thread = Thread { manager.saveAndStop() }.apply { isDaemon = true; start() }
            action(manager, server, screen, thread)
            assertEquals(store.get(world.id)?.lastExit?.expected, true)
        } finally {
            runCatching { signals.release(FakeServer.SAVING) }
            manager.stop()
            signals.close()
        }
    }

    @Test(timeOut = 60_000)
    fun `the player can end a server that hangs while it saves`() {
        val signals = RpcSignals()
        saving(signals, "--gate=${FakeServer.SAVING}") { manager, server, screen, thread ->
            assertTrue(signals.await(FakeServer.SAVING))
            screen.tick()
            assertNull(screen.end)
            assertTrue(screen.status.isEmpty())

            Thread.sleep(1_100)
            screen.tick()
            assertEquals(screen.status.size, 3)
            assertTrue(screen.position(screen.end!!)!!.y >= screen.position(screen.box)!!.y + screen.box.size.y)
            assertTrue(server.isAlive)
            assertTrue(thread.isAlive)

            screen.end!!.submit()
            assertTrue(screen.end!!.disabled)
            assertTrue(await(20.seconds) { !thread.isAlive })
            assertFalse(server.isAlive)
            assertEquals(manager.state, SingleplayerState.STOPPED)
        }
    }

    @Test(timeOut = 60_000)
    fun `a slow save is never cut off without the player`() {
        val signals = RpcSignals()
        saving(signals, "--stop-delay=2000") { manager, server, screen, thread ->
            while (thread.isAlive) {
                screen.tick()
                Thread.sleep(50)
            }
            assertNotNull(screen.end)
            assertEquals(server.exitCode, 0)
            assertEquals(manager.state, SingleplayerState.STOPPED)
            manager.endSaving()
        }
    }

    @Test(timeOut = 115_000)
    fun `process shutdown gives an already saving server its grace period and can finish if it hangs`() {
        val pidFile = data.resolve("server.pid")
        val log = data.resolve("shutdown.log")
        RpcSignals().use { signals ->
            val child = ProcessBuilder(
                java().toString(), "-Xmx512m", "-Djava.io.tmpdir=$data", "-cp", System.getProperty("java.class.path"),
                ShutdownChild::class.java.name, pidFile.toString(), signals.option,
            ).redirectErrorStream(true).redirectOutput(log.toFile()).start()
            try {
                assertTrue(signals.await(FakeServer.SAVING), Files.readString(log))
                val pid = Files.readString(pidFile).toLong()
                val shutdown = TimeSource.Monotonic.markNow()
                child.outputStream.close()
                assertFalse(child.waitFor(3, TimeUnit.SECONDS))
                assertTrue(alive(pid))
                assertTrue(child.waitFor(77, TimeUnit.SECONDS), Files.readString(log))
                assertTrue(shutdown.elapsedNow() >= 60.seconds)
                assertEquals(child.exitValue(), 0, Files.readString(log))
                assertTrue(await { !alive(pid) })
                assertEquals(signals.count(STOP), 1)
            } finally {
                if (child.isAlive) {
                    runCatching { signals.release(FakeServer.SAVING) }
                    child.outputStream.close()
                    if (!child.waitFor(10, TimeUnit.SECONDS)) child.destroyForcibly().waitFor()
                }
            }
        }
    }

    @Test(timeOut = 115_000)
    fun `closing the window during a save outlasts the exit watchdog until the server has saved`() {
        val pidFile = data.resolve("server.pid")
        val log = data.resolve("close.log")
        RpcSignals().use { signals ->
            val child = ProcessBuilder(
                java().toString(), "-Xmx1G", "-Djava.io.tmpdir=$data", "-cp", System.getProperty("java.class.path"),
                ShutdownChild::class.java.name, pidFile.toString(), signals.option, ShutdownChild.WINDOW,
            ).redirectErrorStream(true).redirectOutput(log.toFile()).start()
            try {
                assertTrue(signals.await(FakeServer.SAVING, 60.seconds), Files.readString(log))
                val pid = Files.readString(pidFile).toLong()
                child.outputStream.close()
                assertFalse(child.waitFor(ShutdownWatchdog.TIMEOUT_MS + 3000, TimeUnit.MILLISECONDS), Files.readString(log))
                assertTrue(ShutdownChild.CLOSED in Files.readString(log), Files.readString(log))
                assertTrue(alive(pid))

                signals.release(FakeServer.SAVING)
                assertTrue(child.waitFor(30, TimeUnit.SECONDS), Files.readString(log))
                assertEquals(child.exitValue(), 0, Files.readString(log))
                assertTrue(await { !alive(pid) })
                assertEquals(signals.count(STOP), 1)
            } finally {
                if (child.isAlive) {
                    runCatching { signals.release(FakeServer.SAVING) }
                    child.outputStream.close()
                    if (!child.waitFor(10, TimeUnit.SECONDS)) child.destroyForcibly().waitFor()
                }
            }
        }
    }

    object ShutdownChild {
        const val WINDOW = "window"
        const val CLOSED = "The window is closed"

        @JvmStatic
        fun main(args: Array<String>) {
            val test = SingleplayerManagerTest().apply { setup() }
            val store = test.store()
            val world = store.create(SingleplayerWorld(name = "Shutdown"))
            val runtime = TestRuntime { test.fake("--management", args[1], "--gate=${FakeServer.SAVING}") }
            val manager = test.manager(store, runtime)
            manager.start(world, "Player")
            Files.writeString(Path.of(args[0]), runtime.server!!.pid.toString())
            if (args.getOrNull(2) == WINDOW) return closeWindow(test, manager)
            thread(isDaemon = true) { manager.saveAndStop() }
            readlnOrNull()
            exitProcess(0)
        }

        /** Leaves the world as the real client does, then closes its window; the process has to end by itself. */
        private fun closeWindow(test: SingleplayerManagerTest, manager: SingleplayerManager) {
            LibreBlockSIT.setup()
            LibreBlockPropertiesLoader.load()
            ShutdownWatchdog.enabled = true
            val client = Client(createProfiles())
            val session = test.createPlaySession()
            client.start(audio = false, assets = false)
            client.enterPlay(session)
            SingleplayerSessions.attach(session, manager)
            val context = client.context
            context.rendering.runOnRenderThread { PauseMenu.leaveWorld(context.renderer[GUIRenderer]!!) }
            readlnOrNull()
            context.queue += { context.events.fire(WindowCloseEvent(context, context.window)) }
            if (test.await { context.state == RenderingStates.STOPPED }) println(CLOSED)
        }
    }

    fun `a hosted world whose server is killed returns the client to the menu without a crash report`() = killHostedWorld(writableLog = true)

    fun `a hosted world whose crash log cannot be written does not promise one`() = killHostedWorld(writableLog = false)

    fun `a console grant that cannot be revoked closes the world with an explanation`() = killHostedWorld(writableLog = true, refuseDeop = true)

    private fun killHostedWorld(writableLog: Boolean, refuseDeop: Boolean = false) {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Killed"))
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        val session = createPlaySession()
        val runtime = if (refuseDeop) consoleLockRuntime(store, world, session, true, "--level", "--hold")
        else TestRuntime { fake("--management", "--level", "--hold") }
        val manager = manager(store, runtime)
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

            if (refuseDeop) {
                manager.lockDifficulty(session) { session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, locked = true) }
                assertFalse(manager.allowCommands)
                assertFalse(host in operators(store, world))
                assertTrue(operators(store, world).isNotEmpty(), "the existing operator must remain")
            } else {
                ProcessHandle.of(server.pid).ifPresent { it.destroyForcibly() }
            }

            assertTrue(await(30.seconds) { top() is DisconnectedScreen })
            assertEquals(client.state, ClientStates.DISCONNECTED)
            assertNull(context.session)
            val disconnected = top() as DisconnectedScreen
            val key = when {
                refuseDeop -> "singleplayer.difficulty_lock.closed"
                writableLog -> "singleplayer.server_lost"
                else -> "singleplayer.server_lost.no_log"
            }
            assertEquals(disconnected.reasonText.message, ScreenText.tr(context, key).message)
            if (refuseDeop) {
                assertTrue(disconnected.reasonText.message.startsWith("The world was closed"))
                assertTrue(disconnected.reasonText.message.contains("operator rights"))
            } else {
                assertTrue(disconnected.reasonText.message.startsWith("The world's server stopped unexpectedly."))
                assertEquals(disconnected.reasonText.message.contains("crash folder"), writableLog)
            }
            assertNull(disconnected.report)
            assertNull(disconnected.openReports)
            assertEquals(disconnected.back.textElement.chatComponent.message, ScreenText.tr(context, "gui.toTitle").message)

            context.rendering.runOnRenderThread { disconnected.back.submit() }
            assertTrue(await(30.seconds) { top() is TitleScreen })
            assertEquals(client.state, ClientStates.TITLE)

            assertEquals(manager.state, if (refuseDeop) SingleplayerState.STOPPED else SingleplayerState.CRASHED)
            WorldLock.acquire(store.directory(world)).close()
            if (writableLog && !refuseDeop) assertEquals(manager.crash?.kind?.retryable, true) else assertNull(manager.crash)
            assertEquals(store.get(world.id)?.lastExit?.expected, refuseDeop)
            assertTrue(Files.readAllBytes(level).contentEquals(saved))
            assertEquals(reports(), before)
        } finally {
            SingleplayerSessions.detach(session)
            manager.stop()
            client.stop()
        }
    }

    fun `running out of memory waits until the host has finished before the out-of-memory screen`() {
        val store = store(); val world = store.create(SingleplayerWorld(name = "Memory"))
        val runtime = TestRuntime(wrap = { handle ->
            object : ServerHandle by handle {
                override fun stop(graceful: Duration, terminate: Duration, force: Duration) {
                    Thread.sleep(1500)
                    handle.stop(graceful, terminate, force)
                }
            }
        }) { fake("--management") }
        val manager = manager(store, runtime)
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        val session = createPlaySession()
        try {
            manager.start(world, "Player")
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            SingleplayerSessions.attach(session, manager)
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            assertTrue(await(30.seconds) { client.state == ClientStates.PLAYING })
            ClientCrashes.enabled = true
            session.error = OutOfMemoryError("playing")
            session.state = PlaySessionStates.ERROR
            assertTrue(await(30.seconds) { (gui.gui.elementOrderSnapshot().firstOrNull() as? LayoutedGUIElement<*>)?.layout is OutOfMemoryScreen })
            assertEquals(manager.state, SingleplayerState.STOPPED)
            assertFalse(runtime.server!!.isAlive)
        } finally {
            ClientCrashes.enabled = false
            ClientCrashes.clear()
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
            assertTrue(manager.setForcedGameMode(false))
            assertFalse(manager.setForcedGameMode(true))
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
        assertEquals("The singleplayer server needs Java 25, LibreBlock runs on Java 21. Run LibreBlock with Java 25 or newer.", failure.message)
        assertTrue(manager.error!!.text.english.contains("Java 25"))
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

    fun `a world another process holds fails the start although the api listened, and starts once it is free`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Held"))
        val runtime = TestRuntime { fake("--management", "--session-lock") }
        val manager = manager(store, runtime, retries = RetryPolicy(maxRestarts = 1, delays = listOf(Duration.ZERO)))
        val save = Files.createDirectories(store.saveFolder(world))
        try {
            FileChannel.open(save.resolve(WorldFiles.SESSION_LOCK), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use {
                assertNotNull(it.tryLock())
                expectThrows(SingleplayerCrashException::class.java) { manager.start(world, "Player") }
                assertTrue(runtime.server!!.logTail.any { it.contains("Json-RPC Management connection listening on") })
            }
            assertEquals(SingleplayerState.CRASHED, manager.state)
            assertFalse(WorldLock.held(store.directory(world).resolve(WorldLock.FILE)))

            manager.start(world, "Player")
            assertEquals(SingleplayerState.CONNECTING, manager.state)
            assertEquals(WorldFiles.probe(save.resolve(WorldFiles.SESSION_LOCK)), true)
        } finally {
            manager.stop()
        }
        assertEquals(WorldFiles.probe(save.resolve(WorldFiles.SESSION_LOCK)), false)
    }

    fun `a start that shuts down normally before it is ready is a failed start`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Ban file"))
        val manager = manager(store, TestRuntime { fake("--management", "--ban-failure") }, retries = RetryPolicy(maxRestarts = 1, delays = listOf(Duration.ZERO)))
        expectThrows(SingleplayerCrashException::class.java) { manager.start(world, "Player") }
        assertEquals(SingleplayerState.CRASHED, manager.state)
        WorldLock.acquire(store.directory(world)).close()
    }

    private fun nbt(file: Path, root: Map<String, Any>) {
        Files.createDirectories(file.parent)
        GZIPOutputStream(Files.newOutputStream(file)).use { it.write(OutByteBuffer().apply { writeNBT(root, false, true) }.toArray()) }
    }

    private fun played(store: WorldStore, name: String, creation: CreationSettings? = null): Pair<SingleplayerWorld, Path> {
        val world = store.create(SingleplayerWorld(name = name, creation = creation))
        val save = store.saveFolder(world)
        nbt(save.resolve(WorldFiles.LEVEL), mapOf("Data" to mapOf("DataVersion" to WorldSummary.DATA_VERSION, "LevelName" to name, "GameType" to 0, "initialized" to 1.toByte())))
        return world to save
    }

    private fun play(store: WorldStore, world: SingleplayerWorld, vararg options: String, block: (SingleplayerManager, TestRuntime) -> Unit = { _, _ -> }) {
        val runtime = TestRuntime { fake(*options) }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            block(manager, runtime)
        } finally {
            manager.stop()
        }
    }

    fun `the hosted server launches a copied save at its original path`() {
        val store = store()
        val save = store.saves.resolve("Copied With Spaces")
        val level = save.resolve(WorldFiles.LEVEL)
        nbt(level, mapOf("Data" to mapOf("version" to 19133, "DataVersion" to WorldSummary.DATA_VERSION, "LevelName" to "Copy", "GameType" to 2)))
        val original = Files.readAllBytes(level)
        val properties = Files.writeString(save.resolve("server.properties"), "keep this file")
        val nested = save.resolve("world")
        nbt(LevelData.file(nested), mapOf("Data" to mapOf("version" to 19133, "DataVersion" to WorldSummary.DATA_VERSION, "LevelName" to "Nested", "GameType" to 1)))
        val nestedLevel = Files.readAllBytes(LevelData.file(nested))
        store.adopt()
        val world = store.worlds.single { it.directSave }

        play(store, world) { manager, runtime ->
            val config = runtime.config!!
            assertEquals(config.arguments(), listOf("--nogui", "--universe", store.saves.toAbsolutePath().toString(), "--world", "Copied With Spaces"))
            assertNull(config.creation)
            assertEquals(config.gameMode, "adventure")
            assertEquals(manager.directory, store.serverDirectory(world))
            assertEquals(Files.readString(properties), "keep this file")
        }
        play(store, store.worlds.single { !it.directSave }) { manager, runtime ->
            assertEquals(runtime.config!!.save, nested)
            assertEquals(runtime.config!!.gameMode, "creative")
            assertTrue(manager.directory!!.startsWith(nested))
            assertEquals(Files.readString(properties), "keep this file")
        }
        assertEquals(Files.readAllBytes(level), original)
        assertEquals(Files.readAllBytes(LevelData.file(nested)), nestedLevel)
    }

    fun `confirmed repair of a copied save verifies a zip without either server or nested save files`() {
        val store = store()
        val save = store.saves.resolve("Copied")
        val nested = save.resolve("world")
        for (folder in listOf(save, nested)) nbt(LevelData.file(folder), mapOf("Data" to mapOf("version" to 19133, "DataVersion" to WorldSummary.DATA_VERSION)))
        val level = Files.readAllBytes(LevelData.file(save))
        store.adopt()
        val world = store.worlds.single { it.directSave }
        store.lock(world).use { lock ->
            // This link would fail if the writer or the verifier tried to read it.
            Files.createSymbolicLink(lock.path.parent.resolve("unreadable"), save.resolve("absent"))
        }
        val manager = manager(store, TestRuntime { fake() })
        try {
            manager.start(world, "Player", repairTerrain = true)
            val archive = Files.list(store.backups).use { it.toList().single() }
            ZipFile(archive.toFile()).use { zip ->
                assertEquals(zip.entries().toList().map { it.name }, listOf("Copied/level.dat"))
                assertEquals(zip.getInputStream(zip.getEntry("Copied/level.dat")).readAllBytes(), level)
            }
            assertTrue(WorldGenSettings.read(save) is WorldGenSettings.Result.Valid)
            assertFalse(Files.exists(nested.resolve(WorldGenSettings.FILE)))
        } finally {
            manager.stop()
        }
    }

    fun `lost generation settings come back from a backup that is certainly of this world, else nothing is changed`() {
        val store = store()
        for ((index, damaged) in listOf(null, ByteArray(0), byteArrayOf(31, -117, 8, 0)).withIndex()) {
            for (kind in listOf("backup", "copied in", "other world", "none")) {
                val (world, save) = played(store, "Lost $index $kind")
                val file = save.resolve(WorldGenSettings.FILE)
                nbt(file, mapOf("DataVersion" to WorldSummary.DATA_VERSION, "data" to mapOf("seed" to 77L, "dimensions" to CreationFiles.singleBiome(minecraft("desert")))))
                val settings = Files.readAllBytes(file)
                if (kind != "none") store.access(if (kind == "other world") world.copy(id = UUID.randomUUID()) else world).use { it.backup() }
                if (kind == "copied in") { // another world in the same folder
                    val copy = save.resolveSibling("copy")
                    save.toFile().copyRecursively(copy.toFile())
                    save.toFile().deleteRecursively()
                    Files.move(copy, save)
                }
                if (damaged == null) Files.delete(file) else Files.write(file, damaged)

                play(store, world)
                val kept = file.resolveSibling("world_gen_settings.dat.corrupt")
                val expected = if (kind == "backup") settings else damaged
                assertEquals(if (Files.exists(file)) Files.readAllBytes(file).toList() else null, expected?.toList(), "$index $kind")
                assertEquals(if (Files.exists(kept)) Files.readAllBytes(kept).toList() else null, damaged?.toList().takeIf { kind == "backup" }, "$index $kind")
            }
        }
    }

    fun `confirmed terrain repair backs up the whole save before restoring or replacing settings`() {
        val store = store()
        for (scenario in listOf("missing", "damaged", "good backup", "failed backup")) {
            val (world, save) = played(store, scenario)
            world.seed = if (scenario == "missing") "-9223372036854775808" else "old terrain"
            val level = Files.readAllBytes(save.resolve(WorldFiles.LEVEL))
            val data = Files.writeString(save.resolve("region-test"), "old terrain")
            val file = save.resolve(WorldGenSettings.FILE)
            val runtime = TestRuntime { fake() }
            val manager = manager(store, runtime)
            var good: ByteArray? = null
            if (scenario == "good backup") {
                nbt(file, mapOf("DataVersion" to WorldSummary.DATA_VERSION, "data" to mapOf("seed" to 77L, "dimensions" to CreationFiles.singleBiome(minecraft("desert")))))
                good = Files.readAllBytes(file)
                store.access(world).use { it.backup() }
            }
            val damaged = byteArrayOf(31, -117, 8, 0)
            if (scenario != "missing") {
                Files.createDirectories(file.parent)
                Files.write(file, damaged)
            }
            val before = if (Files.isDirectory(store.backups)) Files.list(store.backups).use { it.toList().toSet() } else emptySet()
            try {
                if (scenario == "failed backup") {
                    val broken = save.resolve("z-unreadable")
                    Files.createSymbolicLink(broken, save.resolve("absent"))
                    expectThrows(SingleplayerException::class.java) { manager.start(world, "Player", repairTerrain = true) }
                    assertEquals(runtime.attempts, 0)
                    assertEquals(Files.readAllBytes(file), damaged)
                    assertEquals(Files.list(store.backups).use { it.toList().toSet() }, before)
                } else {
                    manager.start(world, "Player", repairTerrain = true)
                    val backup = Files.list(store.backups).use { it.toList().single { file -> file !in before } }
                    ZipFile(backup.toFile()).use { zip ->
                        val folder = world.directoryName
                        assertEquals(zip.getInputStream(zip.getEntry("$folder/${WorldFiles.LEVEL}")).readAllBytes(), level)
                        assertEquals(zip.getInputStream(zip.getEntry("$folder/${data.fileName}")).readAllBytes().decodeToString(), "old terrain")
                        val old = zip.getEntry("$folder/${WorldGenSettings.FILE}")
                        if (scenario == "missing") assertNull(old) else assertEquals(zip.getInputStream(old).readAllBytes(), damaged)
                    }
                    if (good != null) assertEquals(Files.readAllBytes(file), good) else {
                        val settings = (WorldGenSettings.read(save) as WorldGenSettings.Result.Valid).settings
                        assertEquals(settings.seed, if (scenario == "missing") Long.MIN_VALUE else "old terrain".hashCode().toLong())
                        assertEquals(settings.dimensions, CreationFiles.normal)
                        assertTrue(settings.generateStructures)
                        assertFalse(settings.bonusChest)
                    }
                    assertEquals(Files.readString(data), "old terrain")
                }
            } finally {
                manager.stop()
            }
        }
    }

    fun `a start without a confirmation screen leaves damaged terrain and its marked backup alone`() {
        val store = store()
        val (world, save) = played(store, "Headless")
        val file = save.resolve(WorldGenSettings.FILE)
        nbt(file, mapOf("DataVersion" to WorldSummary.DATA_VERSION, "data" to mapOf("seed" to 77L, "dimensions" to CreationFiles.normal)))
        store.access(world).use { it.backup() }
        val old = Files.list(store.backups).use { it.toList() }
        val damage = byteArrayOf(31, -117, 8, 0)
        Files.write(file, damage)
        val runtime = TestRuntime { fake() }
        val manager = manager(store, runtime)
        try {
            val error = expectThrows(SingleplayerTerrainConsentException::class.java) {
                manager.start(world, "Player", requireTerrainConsent = true)
            }
            assertEquals(error.hint?.english, "Open the world from the world list.")
            assertEquals(runtime.attempts, 0)
            assertEquals(Files.readAllBytes(file), damage)
            assertEquals(Files.list(store.backups).use { it.toList() }, old)
            store.access(world).close()
        } finally {
            manager.stop()
        }
    }

    @Test(timeOut = 60_000)
    fun `a server that never opens the world is ended once, whatever it logs, and one that rewrites it as well`() {
        val store = store()
        for (optimize in listOf(null, SingleplayerManager.Optimize(eraseCache = false))) {
            val (world, _) = played(store, "Hanging")
            val properties = Files.writeString(store.directory(world).resolve("server.properties"), "# my own line\nmy-key=my value\n")
            val runtime = TestRuntime(openTimeout = 2.seconds) { fake("--cut-off", "--hang") }
            val manager = manager(store, runtime)
            val error = expectThrows(SingleplayerCrashException::class.java) { manager.start(world, "Player", optimize) }
            assertEquals(error.crashReport.kind, CrashKind.OUT_OF_MEMORY)
            assertEquals(runtime.attempts, 1)
            assertFalse(runtime.server!!.isAlive)
            assertEquals(Files.readString(properties), "# my own line\nmy-key=my value\n")
            manager.stop()
            WorldLock.acquire(store.directory(world)).close()
        }
    }

    fun `a slow start goes on as long as the server has the world open`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Slow"))
        for (options in listOf(listOf("--management"), emptyList())) {
            val runtime = TestRuntime(openTimeout = 1.seconds) { fake("--session", "--startup-delay=4000", *options.toTypedArray()) }
            val manager = manager(store, runtime)
            try {
                manager.start(world, "Player")
                assertEquals(runtime.attempts, 1)
            } finally {
                manager.stop()
            }
        }
    }

    fun `a new debug world starts as a spectator at normal difficulty, whatever was chosen`() {
        val state = WorldCreation("Debug", null) { 99L }
        state.difficulty = "hard"
        state.selectWorldType(WorldCreation.DEBUG)
        assertEquals("hard", state.effectiveDifficulty)
        val store = store()
        val world = store.create(state.world("Debug"))
        assertEquals(listOf("Spectator", "Peaceful"), listOf(world.gameMode, world.difficulty))
        val manager = manager(store, TestRuntime { fake("--management") })
        try {
            manager.start(world, "Player")
            val properties = ServerFiles.read(store.directory(world))
            assertEquals("spectator", properties["gamemode"])
            assertEquals("normal", properties["difficulty"])
            assertEquals("minecraft:debug_all_block_states", properties["level-type"])
        } finally {
            manager.stop()
        }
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
                        command = StaleProcesses.command(stale.toHandle())!!,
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

    /** What a start finds in the save when the server process is launched. */
    private data class Launch(val level: Map<*, *>?, val settings: WorldGenSettings?, val sessionFree: Boolean)

    private fun launch(directory: Path): Launch {
        val save = directory.resolve(ServerConfig.WORLD)
        val level = save.resolve(WorldFiles.LEVEL).takeIf { Files.isRegularFile(it) }?.let { WorldFiles.read(it)["Data"] as Map<*, *> }
        val lock = save.resolve(WorldFiles.SESSION_LOCK)
        val free = !Files.exists(lock) || FileChannel.open(lock, StandardOpenOption.WRITE).use { channel ->
            try {
                channel.tryLock()?.also { it.release() } != null
            } catch (_: OverlappingFileLockException) {
                false
            }
        }
        return Launch(level, (WorldGenSettings.read(save) as? WorldGenSettings.Result.Valid)?.settings, free)
    }

    private fun desert(rules: Map<String, Any> = emptyMap()): SingleplayerWorld {
        val state = WorldCreation("Desert", null) { 99L }
        state.selectWorldType(WorldCreation.SINGLE_BIOME)
        state.overworld = WorldCreation.Overworld.Fixed(minecraft("desert"))
        state.cycleMode(false)
        state.cycleMode(false)
        state.toggleBonusChest()
        val world = state.world("Desert")
        assertTrue(world.allowCommands)
        return world.copy(creation = world.creation!!.copy(gameRules = rules))
    }

    fun `a single biome world gets both level files before its first start and the host its operator level`() {
        val store = store()
        val world = store.create(desert())
        val launches = mutableListOf<Launch>()
        val runtime = TestRuntime(launching = { launches += launch(it) }) { fake("--management", "--initialize") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            val launch = launches.single()
            assertTrue(launch.sessionFree)
            assertEquals(0.toByte(), launch.level!!["initialized"])
            assertEquals(0.toByte(), launch.level["allowCommands"])
            assertEquals(1, launch.level["GameType"])
            assertEquals(WorldGenSettings(99L, generateStructures = true, bonusChest = true, dimensions = CreationFiles.singleBiome(minecraft("desert"))), launch.settings)
            assertEquals(4 to false, operators(store, world)[host])
            assertTrue(manager.created)
            assertNull(world.creation)
        } finally {
            manager.stop()
        }
    }

    fun `a flat re-create writes both level files exactly when the flat properties cannot make its dimensions`() {
        fun noise(type: String, settings: String, source: Map<*, *>) = mapOf("type" to type, "generator" to mapOf("type" to "minecraft:noise", "settings" to settings, "biome_source" to source))
        val vanilla = linkedMapOf<String, Map<*, *>>(
            WorldCreation.OVERWORLD to noise("minecraft:overworld", "minecraft:overworld", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:overworld")),
            WorldCreation.NETHER to noise("minecraft:the_nether", "minecraft:nether", mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether")),
            WorldCreation.END to noise("minecraft:the_end", "minecraft:end", mapOf("type" to "minecraft:the_end")),
        )
        val desert = mapOf("type" to "minecraft:fixed", "biome" to "minecraft:desert")
        val variants = linkedMapOf<String, (LinkedHashMap<String, Map<*, *>>) -> Unit>(
            "Caves" to { it[WorldCreation.OVERWORLD] = it[WorldCreation.OVERWORLD]!! + ("type" to "minecraft:overworld_caves") },
            "Nether" to { it[WorldCreation.NETHER] = noise("minecraft:the_nether", "minecraft:nether", desert) },
            "End" to { it[WorldCreation.END] = noise("minecraft:the_end", "minecraft:end", desert) },
            "Extra" to { it["test:extra"] = noise("minecraft:overworld", "minecraft:overworld", desert) },
            "Plain" to { },
        )
        val store = store()
        for ((name, change) in variants) {
            val dimensions = LinkedHashMap(vanilla).also(change)
            val recreation = WorldRecreation("Old", false, "easy", "survival", "5", null, listOf("minecraft:vanilla"), generator = mapOf("type" to "minecraft:flat"), dimensions = dimensions)
            val world = store.create(WorldCreation(name, recreation) { 99L }.world(name))
            val expected = CreationFiles.tags(world.creation!!.dimensions)
            val launches = mutableListOf<Launch>()
            val runtime = TestRuntime(launching = { launches += launch(it) }) { fake("--initialize") }
            val manager = manager(store, runtime)
            try {
                manager.start(world, "Player")
                val launch = launches.single()
                assertEquals("minecraft:flat", runtime.config!!.creation!!.levelType, name)
                if (name == "Plain") {
                    assertNull(launch.level, name)
                    assertNull(launch.settings, name)
                    continue
                }
                assertEquals(0.toByte(), launch.level!!["initialized"], name)
                assertEquals(expected, launch.settings!!.dimensions, name)
                assertEquals(5L, launch.settings.seed, name)
                assertEquals("minecraft:flat", (launch.settings.dimensions[WorldCreation.OVERWORLD]!!["generator"] as Map<*, *>)["type"], name)
            } finally {
                manager.stop()
            }
        }
    }

    fun `a custom re-create keeps its dimension tag types and text seed over a profile reload into the level files`() {
        val generator = linkedMapOf<String, Any>("type" to "test:generator", "scale" to 0.5f, "salt" to 7L, "flag" to 1.toByte(), "heights" to intArrayOf(1, 2))
        val dimensions = linkedMapOf<String, Map<*, *>>(
            WorldCreation.OVERWORLD to mapOf("type" to "test:tall", "generator" to generator),
            WorldCreation.NETHER to mapOf("type" to "minecraft:the_nether", "generator" to mapOf("type" to "minecraft:noise", "settings" to "minecraft:nether", "biome_source" to mapOf("type" to "minecraft:fixed", "biome" to "minecraft:desert"))),
            "test:extra" to mapOf("type" to "test:extra", "generator" to mapOf("type" to "test:void")),
        )
        val recreation = WorldRecreation("Old", false, "easy", "survival", "5", null, listOf("minecraft:vanilla"), generator = generator, dimensions = dimensions)
        val state = WorldCreation("Custom", recreation) { 99L }
        val reloaded = Jackson.MAPPER.readValue(Jackson.MAPPER.writeValueAsString(state.world("Custom")), SingleplayerWorld::class.java)
        reloaded.seed = "dunes"
        val store = store()
        val world = store.create(reloaded)
        val launches = mutableListOf<Launch>()
        val runtime = TestRuntime(launching = { launches += launch(it) }) { fake("--initialize") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            val settings = launches.single().settings!!
            assertEquals("dunes".hashCode().toLong(), settings.seed)
            assertEquals(listOf(WorldCreation.OVERWORLD, WorldCreation.NETHER, "test:extra"), settings.dimensions.keys.toList())
            val overworld = settings.dimensions[WorldCreation.OVERWORLD]!!
            assertEquals("test:tall", overworld["type"])
            val written = overworld["generator"] as Map<*, *>
            assertEquals(listOf(0.5f, 7L, 1.toByte()), listOf(written["scale"], written["salt"], written["flag"]))
            assertTrue(intArrayOf(1, 2).contentEquals(written["heights"] as IntArray))
            assertEquals(dimensions[WorldCreation.NETHER], settings.dimensions[WorldCreation.NETHER])
            assertEquals(dimensions["test:extra"], settings.dimensions["test:extra"])
        } finally {
            manager.stop()
        }
    }

    fun `a start failing after the server initialized the world retries it as saved, then applies the pending rules`() {
        val store = store()
        val world = store.create(desert(mapOf("minecraft:keep_inventory" to true)))
        var attempt = 0
        val runtime = TestRuntime { if (++attempt == 1) fake("--initialize", "--crash") else fake("--management") }
        val manager = manager(store, runtime, retries = RetryPolicy(maxRestarts = 1, delays = listOf(Duration.ZERO)))
        try {
            manager.start(world, "Player")
            assertEquals(2, runtime.attempts)
            val (first, retry) = runtime.configs
            assertNotNull(first.creation)
            assertTrue("--bonusChest" in first.arguments())
            assertNull(retry.creation)
            assertFalse("--bonusChest" in retry.arguments())
            assertEquals(listOf("creative", "peaceful"), listOf(retry.gameMode, retry.difficulty))
            assertEquals("Peaceful", world.difficulty)
            assertFalse(manager.created)
            assertTrue(await { runtime.server!!.logTail.any { it.contains("""Management minecraft:gamerules/update {"gamerule":{"key":"minecraft:keep_inventory","value":true}}""") } })
            assertNull(world.creation)
        } finally {
            manager.stop()
        }
    }

    fun `the rules of a new world are saved before play starts, so that a kill does not lose them`() {
        val store = store()
        val rules = mapOf("minecraft:keep_inventory" to true, "minecraft:random_tick_speed" to 7)
        for (options in listOf(listOf("--management"), emptyList(), listOf("--management", "--rules-plain"))) {
            val world = store.create(SingleplayerWorld(name = "Killed", creation = CreationSettings(gameRules = rules)))
            play(store, world, *options.toTypedArray()) { manager, runtime ->
                ProcessHandle.of(runtime.server!!.pid).ifPresent { it.destroyForcibly() }
                assertTrue(manager.serverLost())
                // before any other start
                assertEquals(WorldRecreation.gameRules(store.saveFolder(world), plain = true), mapOf<String, Any>("minecraft:keep_inventory" to 1.toByte(), "minecraft:random_tick_speed" to 7))
                assertNull(store.get(world.id)!!.creation)
            }
        }
    }

    fun `a rule the save does not have stays pending, unless the player changes it`() {
        val store = store()
        val key = "minecraft:keep_inventory"
        val (world, save) = played(store, "Unsaved", CreationSettings(gameRules = mapOf(key to true, "minecraft:mob_griefing" to false)))
        fun saved(value: Int) = nbt(save.resolve(WorldRecreation.GAME_RULES), mapOf("DataVersion" to WorldSummary.DATA_VERSION, "data" to mapOf(key to value.toByte())))
        saved(0) // a failed save: the file has the rule, but not its value
        play(store, world, "--management", "--rules-unsaved") { manager, _ ->
            assertEquals(world.creation?.gameRules?.keys, setOf(key, "minecraft:mob_griefing"))
            manager.gameRule("minecraft:mob_griefing", true)
        }
        assertEquals(store.get(world.id)!!.creation?.gameRules, mapOf<String, Any>(key to true))
        saved(1)
        play(store, world, "--management") { _, runtime ->
            mark(runtime, "settled")
            assertFalse(runtime.server!!.logTail.any { "Management minecraft:gamerules/update" in it })
        }
        assertNull(store.get(world.id)!!.creation)
    }

    @Test(timeOut = 60_000)
    fun `the wait for the rules has one limit for all of them`() {
        val store = store()
        val rules = mapOf("minecraft:keep_inventory" to true, "minecraft:mob_griefing" to false, "minecraft:random_tick_speed" to 7)
        val world = store.create(SingleplayerWorld(name = "Mute", creation = CreationSettings(gameRules = rules)))
        val begin = TimeSource.Monotonic.markNow()
        play(store, world, "--management", "--rules-mute") { _, _ ->
            assertTrue(begin.elapsedNow() < 25.seconds, "${begin.elapsedNow()}")
            assertEquals(world.creation?.gameRules, rules)
        }
    }

    fun `rules the api rejects and the console cannot take stay pending until confirmed, then never replay`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Rules", creation = CreationSettings(gameRules = mapOf("minecraft:keep_inventory" to true))))
        val console = CopyOnWriteArrayList<String>()
        val wrap = { handle: ServerHandle ->
            object : ServerHandle by handle {
                override fun console(line: String) {
                    console += line
                    if (line.startsWith("gamerule")) throw IOException("stdin closed")
                    handle.console(line)
                }
            }
        }
        val update = """Management minecraft:gamerules/update {"gamerule":{"key":"minecraft:keep_inventory","value":true}}"""
        val rejecting = TestRuntime(wrap = wrap) { fake("--management", "--rule-error", "--level") }
        manager(store, rejecting).let { manager ->
            try {
                manager.start(world, "Player")
                assertTrue(await { rejecting.server!!.logTail.any { it.contains(update) } })
                assertEquals(listOf("gamerule minecraft:keep_inventory true"), console.filter { it.startsWith("gamerule") })
                assertEquals(mapOf("minecraft:keep_inventory" to true), world.creation?.gameRules)
            } finally {
                manager.stop()
            }
        }
        assertEquals(mapOf("minecraft:keep_inventory" to true), store.get(world.id)!!.creation?.gameRules)
        for (start in 1..2) {
            val runtime = TestRuntime { fake("--management", "--level") }
            val manager = manager(store, runtime)
            try {
                manager.start(world, "Player")
                mark(runtime, "rules $start")
                assertEquals(start == 1, runtime.server!!.logTail.any { it.contains(update) }, "start $start")
                assertNull(world.creation)
            } finally {
                manager.stop()
            }
        }
    }

    fun `a world whose start failed before the server set it up stays fresh and is written again next time`() {
        val store = store()
        val world = store.create(desert(mapOf("minecraft:keep_inventory" to true)))
        val failing = TestRuntime { fake("--crash") }
        assertThrows(SingleplayerCrashException::class.java) { manager(store, failing, retries = RetryPolicy(maxRestarts = 1, delays = listOf(Duration.ZERO))).start(world, "Player") }
        val save = store.saveFolder(world)
        assertFalse(WorldFiles.initialized(save))
        assertTrue(Files.isRegularFile(save.resolve(WorldFiles.LEVEL)))
        val summary = store.summary(world)!!
        assertTrue(summary.fresh)
        assertEquals(world.created.toEpochMilliseconds(), summary.lastPlayed)
        assertNull(summary.backupStatus.suffix)
        store.access(world, create = false).use { assertFalse(it.saved) }
        assertEquals(mapOf("minecraft:keep_inventory" to true), world.creation?.gameRules)

        val launches = mutableListOf<Launch>()
        val runtime = TestRuntime(launching = { launches += launch(it) }) { fake("--management", "--initialize") }
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertEquals(0.toByte(), launches.single().level!!["initialized"])
            assertNotNull(runtime.config!!.creation)
            assertTrue(manager.created)
            assertNull(world.creation)
        } finally {
            manager.stop()
        }
    }

    private class TestRuntime(
        private val installFailure: Throwable? = null,
        private val wrap: (ServerHandle) -> ServerHandle = { it },
        private val launching: (Path) -> Unit = {},
        private val openTimeout: Duration = 5.minutes,
        private val command: () -> List<String>,
    ) : SingleplayerRuntime {
        val calls = mutableListOf<String>()
        var attempts = 0
        var config: ServerConfig? = null
        val configs = mutableListOf<ServerConfig>()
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

        override fun install(manifest: RuntimeManifest, progress: (OwnText) -> Unit): InstalledRuntime {
            calls += "install"
            installFailure?.let { throw it }
            progress(OwnText("singleplayer.progress.downloading", "server.jar"))
            val directory = Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "libreblock-test-runtime"))
            return InstalledRuntime(manifest, Files.writeString(directory.resolve("server.jar"), "server"), Files.createDirectories(directory.resolve("unpacked")), emptyList(), emptyList())
        }

        override fun server(directory: Path, config: ServerConfig, runtime: InstalledRuntime): ServerHandle {
            attempts++
            this.config = config
            configs += config
            launching(directory)
            return wrap(FabricServer(directory, config, runtime, command = command(), readyTimeout = 30.seconds, openTimeout = openTimeout)).also { server = it }
        }
    }

    private companion object {
        const val LOSS_CHECK = "singleplayer-loss-check"
        const val PLAYERS = "minecraft:players"
        const val KICK = "minecraft:players/kick"
        const val STOP = "minecraft:server/stop"
    }
}
