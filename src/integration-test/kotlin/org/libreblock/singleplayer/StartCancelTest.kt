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

package org.libreblock.singleplayer

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.IntegratedAssets
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.client.DialogFlowHarness
import org.libreblock.client.ShutdownWatchdog
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.OwnText
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.OptimizeScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SelectWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.StartingWorldScreen
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.singleplayer.process.FakeServer
import org.libreblock.singleplayer.process.RpcSignals
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeAsset
import org.libreblock.singleplayer.runtime.RuntimeManifest
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.server.LaunchFiles
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Cancel and the client's exit during a start whose server never gets ready. */
@Test(groups = ["singleplayer"])
class StartCancelTest {
    private lateinit var previousPath: Path
    private var previousHotReloading = false
    private var previousSaving = true
    private lateinit var data: Path
    private val runtimes = CopyOnWriteArrayList<Runtime>()

    @BeforeMethod
    fun setup() = setup(Files.createTempDirectory("libreblock-start-cancel"))

    private fun setup(data: Path) {
        previousPath = ProfileOptions.path
        previousHotReloading = ProfileOptions.hotReloading
        previousSaving = ProfileOptions.saving
        ProfileOptions.hotReloading = false
        ProfileOptions.saving = false
        this.data = data
        ProfileOptions.path = Files.createDirectories(data.resolve("config"))
    }

    @AfterMethod(alwaysRun = true)
    fun teardown() {
        val left = runtimes.flatMap { it.servers }.filter { it.isAlive }
        left.forEach { ProcessHandle.of(it.pid).ifPresent { process -> process.destroyForcibly() } }
        runtimes.clear()
        ProfileOptions.path = previousPath
        ProfileOptions.hotReloading = previousHotReloading
        ProfileOptions.saving = previousSaving
        data.toFile().deleteRecursively()
        assertEquals(left.size, 0, "server processes left behind")
    }

    private fun store() = WorldStore(data.resolve("singleplayer"), SingleplayerProfileManager()).also { it.load() }

    private fun runtime(vararg options: String, installing: () -> Unit = {}) = Runtime(data, options.toList(), installing).also { runtimes += it }

    private fun manager(store: WorldStore, runtime: Runtime, stopLimit: Duration = 30.seconds, retries: RetryPolicy = RetryPolicy()) =
        SingleplayerManager(store, runtime, retries = retries, accepted = { true }, javaVersion = 25, gameVersion = "26.4", stopLimit = stopLimit)

    private class Start(manager: SingleplayerManager, world: SingleplayerWorld, optimize: SingleplayerManager.Optimize? = null) {
        val failure = CompletableFuture<Throwable?>()
        val worker = thread(isDaemon = true) { failure.complete(runCatching { manager.start(world, "Player", optimize) }.exceptionOrNull()) }

        fun assertCancelled() = failure.get(30, TimeUnit.SECONDS).let { assertTrue(it is SingleplayerCancelledException, "$it") }
    }

    private fun assertReleased(store: WorldStore, world: SingleplayerWorld) = WorldLock.acquire(store.directory(world)).close()

    private fun awaitOpened(directory: Path) {
        val session = directory.resolve("world").resolve(WorldFiles.SESSION_LOCK)
        await { Files.exists(session) && Files.size(session) > 0 }
    }

    /** The server has the world open; the exit code tells that it was asked to stop, not killed. */
    private fun cancelWaiting(vararg options: String) {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Waiting"))
        val runtime = runtime("--session", *options)
        val manager = manager(store, runtime)
        val start = Start(manager, world)
        await { runtime.server?.isAlive == true }
        awaitOpened(store.directory(world))
        // The next client has to find a server that never got ready, too.
        await { StaleProcesses.read(store.directory(world)).singleOrNull()?.pid == runtime.server!!.pid }
        assertNull(StaleProcesses.read(store.directory(world)).single().keep)

        val cancelled = TimeSource.Monotonic.markNow()
        manager.cancel(start.worker)

        assertTrue(cancelled.elapsedNow() < 25.seconds, "${cancelled.elapsedNow()}")
        start.assertCancelled()
        assertEquals(manager.state, SingleplayerState.STOPPED)
        assertFalse(runtime.server!!.isAlive)
        assertEquals(runtime.server!!.exitCode, 0)
        assertNull(manager.crash)
        assertTrue(StaleProcesses.read(store.directory(world)).isEmpty())
        assertReleased(store, world)
    }

    @Test(timeOut = 60_000)
    fun `cancelling a start asks a server that prints nothing to stop`() = cancelWaiting("--mute")

    @Test(timeOut = 60_000)
    fun `cancelling a start asks a server that never gets ready to stop`() = cancelWaiting("--silent")

    @Test(timeOut = 60_000)
    fun `cancelling a start stops a server that never gets ready through the api`() = cancelWaiting("--management", "--silent")

    @Test(timeOut = 60_000)
    fun `an api that answers nothing delays neither the cancel nor the stop past the limit`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Stalled"))
        RpcSignals().use { signals ->
            val runtime = runtime("--session", "--management", "--silent", signals.option, "--gate=$STATUS,$STOP")
            val manager = manager(store, runtime, stopLimit = 1.seconds)
            val start = Start(manager, world)
            assertTrue(signals.await(STATUS))

            val cancelled = TimeSource.Monotonic.markNow()
            manager.cancel(start.worker)

            assertTrue(cancelled.elapsedNow() < 10.seconds, "${cancelled.elapsedNow()}")
            assertEquals(signals.count(STOP), 1)
            start.assertCancelled()
            assertFalse(runtime.server!!.isAlive)
        }
    }

    @Test(timeOut = 60_000)
    fun `a cancelled server that has the world open and ignores the stop is killed only after the limit`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Ignoring"))
        val runtime = runtime("--session", "--silent", "--ignore-stop")
        val limit = 5.seconds
        val manager = manager(store, runtime, stopLimit = limit)
        val start = Start(manager, world)
        awaitOpened(store.directory(world))

        val cancelled = TimeSource.Monotonic.markNow()
        val stop = thread(isDaemon = true) { manager.cancel(start.worker) }
        await { manager.state == SingleplayerState.STOPPING }
        assertTrue(runtime.server!!.isAlive)
        stop.join()

        assertTrue(cancelled.elapsedNow() >= limit, "${cancelled.elapsedNow()}")
        start.assertCancelled()
        assertFalse(runtime.server!!.isAlive)
        assertTrue(runtime.server!!.exitCode != 0)
        assertReleased(store, world)
    }

    /** The server would not answer the stop for a minute: only ending it without waiting for that is this fast. */
    @Test(timeOut = 90_000)
    fun `a cancelled server that has not opened the world is ended at once`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Unopened"))
        val runtime = runtime("--silent", "--ignore-stop")
        val manager = manager(store, runtime, stopLimit = 60.seconds)
        val start = Start(manager, world)
        await { runtime.server?.isAlive == true }

        val cancelled = TimeSource.Monotonic.markNow()
        manager.cancel(start.worker)

        assertTrue(cancelled.elapsedNow() < 10.seconds, "${cancelled.elapsedNow()}")
        start.assertCancelled()
        assertFalse(runtime.server!!.isAlive)
        assertFalse(Files.exists(store.saveFolder(world)))
        assertReleased(store, world)
    }

    @Test(timeOut = 90_000)
    fun `a cancelled server that closed the world but lingers is ended at once`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Lingering"))
        val runtime = runtime("--session", "--silent", "--linger")
        val manager = manager(store, runtime, stopLimit = 60.seconds)
        val start = Start(manager, world)
        awaitOpened(store.directory(world))

        val cancelled = TimeSource.Monotonic.markNow()
        manager.cancel(start.worker)

        assertTrue(cancelled.elapsedNow() < 10.seconds, "${cancelled.elapsedNow()}")
        start.assertCancelled()
        assertFalse(runtime.server!!.isAlive)
        assertTrue(Files.exists(store.saveFolder(world)))
        assertReleased(store, world)
    }

    /** Cancels a start once [ready], then compares the world's folder with the time before the launch and starts the world again. */
    private fun cancelKeeps(vararg options: String, started: Boolean = false, ready: (Path) -> Boolean) {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Files"))
        val directory = store.directory(world)
        val properties = directory.resolve(ServerFiles.PROPERTIES)
        Files.write(properties, "# my own line\u00e4\nmy-key=my value\nmotd=two\\\n  lines\n".toByteArray())
        val config = Files.createDirectories(directory.resolve(LaunchFiles.CONFIG))
        Files.writeString(config.resolve("mod.properties"), "mixin=false\n")
        val before = listOf(properties, config.resolve("mod.properties")).associateWith { Files.readAllBytes(it).toList() }
        val manager = manager(store, runtime(*options))
        val start = Start(manager, world)
        await { ready(directory) && (!started || manager.state == SingleplayerState.CONNECTING) }

        manager.cancel(start.worker)

        if (started) assertNull(start.failure.get(30, TimeUnit.SECONDS)) else start.assertCancelled()
        assertEquals(manager.state, SingleplayerState.STOPPED)
        for ((file, bytes) in before) assertEquals(Files.readAllBytes(file).toList(), bytes, "$file")
        assertFalse(Files.exists(config.resolve("other.properties")))
        assertFalse(Files.exists(directory.resolve(LaunchFiles.MOD_CACHE)))
        assertOpens(store, world)
        assertEquals(ServerFiles.read(directory)["my-key"], "my value")
    }

    @Test(timeOut = 90_000)
    fun `a server ended while it writes its files leaves them as they were`() = cancelKeeps("--silent", "--cut-off", "--ignore-stop") { Files.exists(it.resolve(LaunchFiles.MOD_CACHE).resolve("mod.jar")) }

    @Test(timeOut = 90_000)
    fun `a cancelled server that stops by itself leaves the player's lines, too`() = cancelKeeps("--silent", "--rewrite", "--session") { directory ->
        val session = directory.resolve("world").resolve(WorldFiles.SESSION_LOCK)
        Files.exists(session) && Files.size(session) > 0
    }

    /** The server is ready, but the client has not joined it yet. */
    @Test(timeOut = 90_000)
    fun `a start cancelled once its server is ready leaves the player's lines, too`() = cancelKeeps("--rewrite", started = true) { true }

    @Test(timeOut = 60_000)
    fun `a cancelled first start leaves no server properties`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "First"))
        val manager = manager(store, runtime("--silent", "--cut-off", "--ignore-stop"))
        val start = Start(manager, world)
        await { Files.exists(store.directory(world).resolve(LaunchFiles.MOD_CACHE).resolve("mod.jar")) }
        manager.cancel(start.worker)
        start.assertCancelled()
        assertFalse(Files.exists(store.directory(world).resolve(ServerFiles.PROPERTIES)))
        assertOpens(store, world)
    }

    @Test(timeOut = 120_000)
    fun `a start can be cancelled at any moment and the world started again`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Any moment"))
        for (delay in listOf(0L, 1L, 5L, 20L, 60L, 150L, 400L, 900L)) {
            val runtime = runtime("--silent")
            val manager = manager(store, runtime)
            val start = Start(manager, world)
            Thread.sleep(delay)
            manager.cancel(start.worker)
            start.assertCancelled()
            assertEquals(manager.state, SingleplayerState.STOPPED)
            assertTrue(runtime.servers.none { it.isAlive })
            assertReleased(store, world)
        }
        val runtime = runtime()
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertEquals(manager.state, SingleplayerState.CONNECTING)
        } finally {
            manager.stop()
        }
    }

    @Test(timeOut = 60_000)
    fun `cancelling during the download starts no server and drops its later progress`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Downloading"))
        val installing = CountDownLatch(1)
        val release = CountDownLatch(1)
        val runtime = runtime(installing = {
            installing.countDown()
            release.await(30, TimeUnit.SECONDS)
        })
        val manager = manager(store, runtime)
        val start = Start(manager, world)
        try {
            assertTrue(installing.await(30, TimeUnit.SECONDS))
            val cancelled = TimeSource.Monotonic.markNow()
            manager.cancel(start.worker)
            assertTrue(cancelled.elapsedNow() < 5.seconds, "${cancelled.elapsedNow()}")
            start.assertCancelled()
            assertReleased(store, world)
        } finally {
            release.countDown()
        }
        assertTrue(runtime.installed.await(30, TimeUnit.SECONDS))
        assertEquals(manager.state, SingleplayerState.STOPPED)
        assertEquals(runtime.servers.size, 0)
    }

    @Test(timeOut = 60_000)
    fun `cancelling between two attempts does not start the server again`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Retrying"))
        val runtime = runtime("--crash")
        val manager = manager(store, runtime, retries = RetryPolicy(delays = listOf(5.minutes)))
        val start = Start(manager, world)
        await { manager.progress.detail?.startsWith("Restarting after") == true }
        manager.cancel(start.worker)
        start.assertCancelled()
        assertEquals(manager.state, SingleplayerState.STOPPED)
        assertEquals(runtime.servers.size, 1)
        assertReleased(store, world)
    }

    /** The title and the reason that the error screen shows in upside-down English after the start of [world] failed. */
    private fun shownFailure(world: SingleplayerWorld, store: WorldStore, manager: SingleplayerManager, started: (StartingWorldScreen) -> Unit = {}): List<String> {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { eros.general.language = "en_ud" })
        try {
            IntegratedLanguage.load("en_ud")
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            val screen = CompletableFuture<StartingWorldScreen>()
            client.context.queue += { screen.complete(open(gui, world, store, manager)) }
            started(screen.get(30, TimeUnit.SECONDS))
            fun failed() = (gui.gui.elementOrderSnapshot().firstOrNull() as? LayoutedGUIElement<*>)?.layout as? DisconnectedScreen
            await { failed() != null }
            return listOf("title", "reason").map { name -> (DisconnectedScreen::class.java.getDeclaredField(name).apply { isAccessible = true }[failed()] as TextElement).chatComponent.message }
        } finally {
            manager.stop()
            client.stop()
            IntegratedLanguage.load("en_us")
        }
    }

    @Test(timeOut = 60_000)
    fun `an interrupted wait for the next attempt is shown in the selected language`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Interrupted"))
        val manager = manager(store, runtime("--crash"), retries = RetryPolicy(delays = listOf(5.minutes)))
        val (title, reason) = shownFailure(world, store, manager) { screen ->
            await { manager.progress.detail?.startsWith("Restarting after") == true }
            (StartingWorldScreen::class.java.getDeclaredField("worker").apply { isAccessible = true }[screen] as Thread).interrupt()
        }
        val error = manager.error!!
        assertEquals(error.text, OwnText("singleplayer.error.interrupted"))
        assertEquals(manager.progress.status, error.text)
        assertEquals(manager.progress.detail, "Interrupted while retrying")
        val log = error.crash!!.logFile
        assertTrue(Files.isRegularFile(log))
        assertEquals(title, "pꞁɹoʍ ǝɥʇ ʇɹɐʇs ʇou pꞁnoƆ")
        assertEquals(reason.lines(), listOf("ᵷuᴉʎɹʇǝɹ ǝꞁᴉɥʍ pǝʇdnɹɹǝʇuI", "$log :ᵷoꞁ ɥsɐɹƆ"))
    }

    @Test(timeOut = 60_000)
    fun `a missing game version is shown in the selected language`() {
        LibreBlockSIT.setup()
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Versionless"))
        val runtime = runtime()
        @Suppress("UNCHECKED_CAST")
        val versions = Versions::class.java.getDeclaredField("name").apply { isAccessible = true }[Versions] as MutableMap<String, Version>
        val version = versions.remove(VersionLoader.VANILLA)!!
        try {
            assertEquals(shownFailure(world, store, manager(store, runtime)), listOf("pꞁɹoʍ ǝɥʇ ʇɹɐʇs ʇou pꞁnoƆ", "pǝpɐoꞁ ʇou sᴉ 26.4 uoᴉsɹǝΛ"))
        } finally {
            versions[VersionLoader.VANILLA] = version
        }
        assertEquals(runtime.servers.size, 0)
    }

    @Test(timeOut = 60_000)
    fun `the status follows the language while the progress stays the same`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Language"))
        val manager = manager(store, runtime("--session", "--mute"))
        val client = Client(createProfiles())
        try {
            IntegratedLanguage.load("de_de")
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            val screen = CompletableFuture<StartingWorldScreen>()
            client.context.queue += { screen.complete(open(gui, world, store, manager)) }
            val starting = screen.get(30, TimeUnit.SECONDS)
            awaitOpened(store.directory(world))
            val status = StartingWorldScreen::class.java.getDeclaredField("status").apply { isAccessible = true }[starting] as TextElement
            val progress = manager.progress
            val expected = progress.status!!
            val german = expected.text().message
            await { status.chatComponent.message == german }
            client.context.queue += { IntegratedLanguage.load("en_us") }
            await { status.chatComponent.message == expected.english }
            assertTrue(german != expected.english)
            assertSame(manager.progress, progress)
        } finally {
            manager.stop()
            client.stop()
            IntegratedLanguage.load("en_us")
        }
    }

    @Test(timeOut = 60_000)
    fun `Cancel returns to the menu while the server is still being stopped`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Cancel"))
        val runtime = runtime("--session", "--mute", "--ignore-stop")
        val manager = manager(store, runtime, stopLimit = 10.seconds)
        val profiles = createProfiles().apply { eros.general.language = "de_de" }
        val client = Client(profiles)
        try {
            IntegratedLanguage.load("de_de")
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            val screen = CompletableFuture<StartingWorldScreen>()
            val language = LanguageUtil.loadSession("de_de", IntegratedAssets.DEFAULTS)
            client.context.queue += {
                val environment = gui.environment
                ScreenText.applyClient(ScreenText.ClientLoad(environment.assets, profiles.eros.general.language, language, null))
                screen.complete(open(gui, world, store, manager))
            }
            val starting = screen.get(30, TimeUnit.SECONDS)
            awaitOpened(store.directory(world))
            assertEquals(button(starting).textElement.chatComponent.message, "Abbrechen")

            val drawn = CompletableFuture<Boolean>()
            val pressed = TimeSource.Monotonic.markNow()
            client.context.queue += {
                cancel(starting)
                client.context.afterFrame += { drawn.complete(gui.gui.find(starting) == null) }
            }
            assertTrue(drawn.get(30, TimeUnit.SECONDS))
            assertTrue(runtime.server!!.isAlive)

            await { manager.state == SingleplayerState.STOPPED }
            assertTrue(pressed.elapsedNow() >= 10.seconds, "${pressed.elapsedNow()}")
            assertFalse(runtime.server!!.isAlive)
            assertReleased(store, world)
        } finally {
            manager.stop()
            client.stop()
            ScreenText.invalidate()
            IntegratedLanguage.load("en_us")
        }
    }

    @Test(timeOut = 90_000)
    fun `Cancel stops an own world whose login is still being prepared`() = cancelLogin(drawn = false)

    @Test(timeOut = 90_000)
    fun `Cancel stops an own world already drawn behind the connecting screen`() = cancelLogin(drawn = true)

    /** The world's server runs and accepted the login; the player cancels before the world is shown. */
    private fun cancelLogin(drawn: Boolean) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Cancel"))
        val runtime = runtime()
        val manager = manager(store, runtime)
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            manager.start(world, "Player")
            val session = DialogFlowHarness.createPlaySession()
            manager.attach(session)
            SingleplayerSessions.attach(session, manager)
            client.connect(session, starter = {})
            fun connecting() = gui.gui.screens.firstNotNullOfOrNull { it as? ConnectScreen }
            await { connecting() != null }
            val cancelled = CompletableFuture<Unit>()
            if (!drawn) client.rendering.runOnRenderThread {
                context.renderer.register(object : Renderer {
                    override val context = client.context
                    override val framebuffer = null

                    override fun init(latch: AbstractLatch) {
                        if (!cancelled.isDone) runCatching { connecting()!!.cancel() }.fold(cancelled::complete, cancelled::completeExceptionally)
                    }
                })
            }
            session.state = PlaySessionStates.SPAWNING
            if (drawn) {
                await { context.session === session }
                DialogFlowHarness.awaitFrames(context)
                assertEquals(manager.state, SingleplayerState.RUNNING)
                assertFalse(context.paused, "a paused world never finishes loading")
                context.queue += { runCatching { connecting()!!.cancel() }.fold(cancelled::complete, cancelled::completeExceptionally) }
            }
            cancelled.get(30, TimeUnit.SECONDS)
            DialogFlowHarness.awaitState(client, ClientStates.TITLE)
            await { manager.state == SingleplayerState.STOPPED && context.session == null && context.preparing == null }
            await { gui.gui.screens.singleOrNull() is TitleScreen }
            assertNull(client.session)
            assertNull(context.connecting)
            assertNull(context.joinTimings)
            assertTrue(session.state.disconnected, session.state.toString())
            assertFalse(runtime.server!!.isAlive)
            assertEquals(runtime.server!!.exitCode, 0)
            assertReleased(store, world)
        } finally {
            manager.stop()
            client.stop()
        }
    }

    /** Only POSIX systems let a process end itself on a signal; elsewhere [Process.destroy] ends it at once, without its shutdown hooks. */
    private fun skipWithoutSignals() {
        if (PlatformInfo.OS == OSTypes.WINDOWS) throw SkipException("Windows has no SIGTERM, so there is no regular exit to test")
    }

    private fun exitChild(pidFile: Path, log: Path, mode: String, limit: Duration, vararg options: String) = ProcessBuilder(
        FabricServer.java().toString(), "-Xmx1G", "-Djava.io.tmpdir=$data", "-cp", System.getProperty("java.class.path"),
        ExitChild::class.java.name, data.toString(), pidFile.toString(), mode, limit.inWholeMilliseconds.toString(), *options,
    ).redirectErrorStream(true).redirectOutput(log.toFile()).start()

    /** Runs [ExitChild], ends it with [exit] while its server starts, and expects its regular exit [code] with no server left. */
    private fun exitDuringStart(mode: String, code: Int, limit: Duration, vararg options: String, exit: (Process) -> Unit) {
        if (mode == ExitChild.SIGNAL) skipWithoutSignals()
        val pidFile = data.resolve("server.pid")
        val log = data.resolve("child.log")
        val child = exitChild(pidFile, log, mode, limit, *options)
        var server: ProcessHandle? = null
        try {
            await(60.seconds) { Files.exists(pidFile) || !child.isAlive }
            assertTrue(Files.exists(pidFile), Files.readString(log))
            server = ProcessHandle.of(Files.readString(pidFile).toLong()).orElse(null)
            assertTrue(server?.isAlive == true, Files.readString(log))
            val ending = TimeSource.Monotonic.markNow()
            exit(child)
            assertTrue(child.waitFor((limit + 60.seconds).inWholeSeconds, TimeUnit.SECONDS), Files.readString(log))
            assertFalse(server!!.isAlive, Files.readString(log))
            assertEquals(child.exitValue(), code, Files.readString(log))
            if ("--ignore-stop" in options) assertTrue(ending.elapsedNow() >= limit, "${ending.elapsedNow()}")
        } finally {
            if (child.isAlive) child.destroyForcibly().waitFor()
            if (server?.isAlive == true) server.destroyForcibly()
        }
    }

    @Test(timeOut = 120_000)
    fun `a signal during a start stops a server that never gets ready`() = exitDuringStart(ExitChild.SIGNAL, SIGTERM, 30.seconds, "--session", "--mute") { it.destroy() }

    /** The limit is above the time after which a hanging exit is halted: the halt must not cut the stop short. */
    @Test(timeOut = 180_000)
    fun `a signal during a start kills a server that ignores the stop before the client is gone`() = exitDuringStart(ExitChild.SIGNAL, SIGTERM, ClientCrashes.HALT_MS.milliseconds + 5.seconds, "--session", "--silent", "--ignore-stop") { it.destroy() }

    @Test(timeOut = 120_000)
    fun `closing the window during a start stops a server that never gets ready`() = exitDuringStart(ExitChild.WINDOW, 0, 30.seconds, "--session", "--mute") { it.outputStream.close() }

    @Test(timeOut = 120_000)
    fun `closing the window right after Cancel still kills a server that ignores the stop`() = exitDuringStart(ExitChild.CANCEL, 0, 4.seconds, "--session", "--silent", "--ignore-stop") { it.outputStream.close() }

    private fun release(store: WorldStore, world: SingleplayerWorld) {
        Files.createFile(store.directory(world).resolve(FakeServer.UPGRADED))
    }

    /** The stop limit is far shorter than the rewriting takes: the server gets its time all the same. */
    private fun cancelRewriting(optimize: SingleplayerManager.Optimize?, vararg options: String, expected: Boolean = optimize == null) {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Rewriting"))
        if (expected) outdated(store, world)
        val runtime = runtime("--upgrade=hold", *options)
        val limit = REWRITING_LIMIT
        val manager = manager(store, runtime, stopLimit = limit)
        val start = Start(manager, world, optimize)
        await { manager.upgrade?.progress == 0.25f }
        val server = runtime.server!!
        val record = StaleProcesses.read(store.directory(world)).single()
        assertEquals(record.pid, server.pid)
        assertTrue(record.keep!! > Clock.System.now() + 1.days, "${record.keep}")

        val cancel = thread(isDaemon = true) { manager.cancel(start.worker) }
        await { manager.state == SingleplayerState.STOPPING && manager.progress.detail?.contains("25%") == true }
        Thread.sleep((limit * 2).inWholeMilliseconds)
        assertTrue(server.isAlive)
        assertTrue(cancel.isAlive)
        server.stop(limit, limit, limit)
        server.close()
        assertTrue(server.isAlive)

        release(store, world)
        cancel.join(30_000)
        assertFalse(cancel.isAlive)
        start.assertCancelled()
        assertEquals(manager.state, SingleplayerState.STOPPED)
        assertEquals(server.exitCode, 0)
        assertReleased(store, world)
    }

    @Test(timeOut = 90_000)
    fun `a cancelled server that optimises the world is never killed`() = cancelRewriting(SingleplayerManager.Optimize(eraseCache = false))

    @Test(timeOut = 90_000)
    fun `a cancelled server that upgrades the world is never killed`() = cancelRewriting(null)

    @Test(timeOut = 90_000)
    fun `a cancelled server that upgrades the world with the api connected is never killed`() = cancelRewriting(null, "--management")

    @Test(timeOut = 90_000)
    fun `a cancelled server that upgrades the world unexpectedly is never killed`() = cancelRewriting(null, expected = false)

    /** Presses Cancel on the screen [show] opens while the server rewrites the world: the screen stays until the server ended. */
    private fun cancelScreen(optimize: Boolean, show: (GUIRenderer, WorldStore, SingleplayerWorld, SingleplayerManager) -> Pair<LayoutedElement, ButtonElement>) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Screen"))
        if (!optimize) outdated(store, world)
        val runtime = runtime("--upgrade=hold")
        val manager = manager(store, runtime, stopLimit = REWRITING_LIMIT)
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val shown = CompletableFuture<Pair<LayoutedElement, ButtonElement>>()
            context.queue += { shown.complete(show(gui, store, world, manager)) }
            val (screen, button) = shown.get(30, TimeUnit.SECONDS)
            await { manager.upgrade?.progress == 0.25f }
            context.queue += { button.onSubmit() }
            await { manager.state == SingleplayerState.STOPPING }
            Thread.sleep((REWRITING_LIMIT * 2).inWholeMilliseconds)
            assertNotNull(gui.gui.find(screen))
            assertTrue(button.disabled)
            assertTrue(manager.progress.detail!!.contains("25%"), manager.progress.detail)
            assertTrue(runtime.server!!.isAlive)

            release(store, world)
            await { gui.gui.find(screen) == null }
            assertFalse(runtime.server!!.isAlive)
            assertEquals(runtime.server!!.exitCode, 0)
            assertReleased(store, world)
        } finally {
            if (runtime.server?.isAlive == true) runCatching { release(store, world) }
            manager.stop()
            client.stop()
        }
    }

    @Test(timeOut = 90_000)
    fun `Cancel keeps the start screen until the server has upgraded the world and ended`() = cancelScreen(optimize = false) { gui, store, world, manager ->
        open(gui, world, store, manager).let { it to button(it) }
    }

    @Test(timeOut = 90_000)
    fun `Cancel keeps the optimize screen until the server has ended`() = cancelScreen(optimize = true) { gui, store, world, manager ->
        val list = SelectWorldScreen(gui, store)
        gui.gui.push(list)
        val screen = OptimizeScreen(gui, list, world, "Screen", false, manager)
        list.show(screen)
        screen to screen.cancel
    }

    /** The world of [ExitChild] is in no profile here; its folder is taken as it is. */
    private fun exitWorld(store: WorldStore) = store.create(SingleplayerWorld(name = ExitChild.WORLD, directory = ExitChild.WORLD))

    /**
     * The client left [server] running: until that ends nothing else gets the world, neither a start nor the world list, and it is not
     * killed. [finish] lets it end.
     */
    private fun assertInUse(server: ProcessHandle, finish: (WorldStore, SingleplayerWorld) -> Unit) {
        val store = store()
        val world = exitWorld(store)
        val refused = runtime()
        val failure = runCatching { manager(store, refused).start(world, "Player") }.exceptionOrNull()
        assertTrue(failure is SingleplayerException && "still in use" in failure.message!! && "${server.pid()}" in failure.message!!, "$failure")
        val hint = (failure as SingleplayerException).hint!!.english
        assertTrue("asked to stop" in hint && "${server.pid()}" in hint, hint)
        assertEquals(refused.servers.size, 0)
        assertEquals(store.summary(world)?.locked, true)
        assertFalse(store.delete(world))
        assertThrows(WorldInUseException::class.java) { store.access(world).close() }
        assertTrue(server.isAlive)

        finish(store, world)
        await { !server.isAlive }
        assertOpens(store, world)
    }

    private fun assertOpens(store: WorldStore, world: SingleplayerWorld) {
        val runtime = runtime()
        val manager = manager(store, runtime)
        try {
            manager.start(world, "Player")
            assertEquals(manager.state, SingleplayerState.CONNECTING)
        } finally {
            manager.stop()
        }
    }

    /** Runs [ExitChild], waits until [busy] and ends it with [exit]; its server has to outlive it and is then handed to [check]. */
    private fun leaveServer(mode: String, code: Int?, vararg options: String, busy: (Path) -> Unit, exit: (Process) -> Unit, check: (ProcessHandle) -> Unit) {
        val pidFile = data.resolve("server.pid")
        val log = data.resolve("child.log")
        val child = exitChild(pidFile, log, mode, 30.seconds, *options)
        var server: ProcessHandle? = null
        try {
            await(60.seconds) { Files.exists(pidFile) || !child.isAlive }
            assertTrue(Files.exists(pidFile), Files.readString(log))
            server = ProcessHandle.of(Files.readString(pidFile).toLong()).orElseThrow()
            busy(data.resolve("singleplayer/worlds/${ExitChild.WORLD}"))
            exit(child)
            assertTrue(child.waitFor(60, TimeUnit.SECONDS), Files.readString(log))
            if (code != null) assertEquals(child.exitValue(), code, Files.readString(log))
            assertTrue(server.isAlive, Files.readString(log))
            check(server)
        } finally {
            if (child.isAlive) child.destroyForcibly().waitFor()
            if (server?.isAlive == true) server.destroyForcibly()
        }
    }

    private fun awaitUpgrade(directory: Path) {
        val log = directory.resolve("logs/server.log")
        await { Files.exists(log) && "Upgrading progress" in Files.readString(log) }
    }

    @Test(timeOut = 180_000)
    fun `a signal leaves a server that optimises the world running until it ends`() {
        skipWithoutSignals()
        leaveServer(ExitChild.OPTIMIZE, SIGTERM, "--upgrade=hold", busy = ::awaitUpgrade, exit = { it.destroy() }) { assertInUse(it, ::release) }
    }

    @Test(timeOut = 180_000)
    fun `closing the window leaves a server that upgrades the world running until it ends`() =
        leaveServer(ExitChild.WINDOW, 0, "--management", "--upgrade=hold", busy = ::awaitUpgrade, exit = { it.outputStream.close() }) { assertInUse(it, ::release) }

    /** Killed, the client asked for nothing, and its server goes on without a console: only the next client's request ends it. */
    @Test(timeOut = 180_000)
    fun `the next start asks the server of a client killed during a rewrite to stop`() =
        leaveServer(ExitChild.OPTIMIZE, null, "--management", "--upgrade=hold", busy = ::awaitUpgrade, exit = { it.destroyForcibly() }) { assertInUse(it, ::release) }

    @Test(timeOut = 180_000)
    fun `the world list asks the server of a client killed during an upgrade to stop`() =
        leaveServer(ExitChild.SIGNAL, null, "--management", "--upgrade=hold", busy = ::awaitUpgrade, exit = { it.destroyForcibly() }) { server ->
            val store = store()
            val world = exitWorld(store)
            release(store, world)
            Thread.sleep(3000)
            assertTrue(server.isAlive)

            assertEquals(store.summary(world)?.locked, true)
            await { !server.isAlive }
            assertEquals(store.summary(world)?.locked, false)
            assertOpens(store, world)
        }

    /** It hangs before it opened the world, so it rewrites nothing. */
    @Test(timeOut = 60_000)
    fun `an optimizer that never opened the world is ended by Cancel`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Hanging"))
        val runtime = runtime("--hang")
        val manager = manager(store, runtime)
        val start = Start(manager, world, SingleplayerManager.Optimize(eraseCache = false))
        await { runtime.server?.logTail?.isNotEmpty() == true }
        manager.cancel(start.worker)
        start.assertCancelled()
        assertFalse(runtime.server!!.isAlive)
        assertReleased(store, world)
    }

    /** The server's record can not be written, as on a full disk, once the server runs and upgrades the world. */
    @Test(timeOut = 90_000)
    fun `a start that fails while its server upgrades the world ends as failed`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Failing"))
        outdated(store, world)
        val runtime = runtime("--upgrade=hold", installing = { Files.createDirectory(store.directory(world).resolve(StaleProcesses.FILE)) })
        val manager = manager(store, runtime)
        val start = Start(manager, world)
        try {
            await { manager.state == SingleplayerState.STOPPING }
            assertTrue(runtime.server!!.isAlive)
            assertNull(manager.error)
        } finally {
            release(store, world)
        }
        val failure = start.failure.get(30, TimeUnit.SECONDS)
        assertTrue(failure is SingleplayerException && failure !is SingleplayerCancelledException, "$failure")
        assertEquals(manager.state, SingleplayerState.FAILED)
        assertEquals(manager.error?.text?.english, failure!!.message)
        assertEquals(runtime.server!!.exitCode, 0)
        assertReleased(store, world)
    }

    @Test(timeOut = 180_000)
    fun `a world is in use while the server of a killed client still saves it`() = RpcSignals().use { signals ->
        leaveServer(
            ExitChild.SAVE, null, "--management", signals.option, "--gate=${FakeServer.SAVING}",
            busy = { assertTrue(signals.await(FakeServer.SAVING, 60.seconds)) },
            exit = { it.destroyForcibly() },
        ) { server -> assertInUse(server) { _, _ -> signals.release(FakeServer.SAVING) } }
    }

    @Test(timeOut = 90_000)
    fun `a second start of a world is refused while its server still saves`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Saving"))
        RpcSignals().use { signals ->
            val runtime = runtime("--management", signals.option, "--gate=${FakeServer.SAVING}")
            val manager = manager(store, runtime)
            manager.start(world, "Player")
            val stop = thread(isDaemon = true) { manager.stop() }
            assertTrue(signals.await(FakeServer.SAVING))
            assertTrue(StaleProcesses.busy(store.directory(world))?.pid == runtime.server!!.pid)

            val second = runtime()
            val refused = manager(store, second)
            val failure = runCatching { refused.start(world, "Player") }.exceptionOrNull()
            assertTrue(failure is SingleplayerException && "already locked" in failure.message!!, "$failure")
            assertEquals(refused.state, SingleplayerState.FAILED)
            assertEquals(second.servers.size, 0)
            refused.stop()
            assertTrue(runtime.server!!.isAlive)

            signals.release(FakeServer.SAVING)
            stop.join(30_000)
            assertEquals(manager.state, SingleplayerState.STOPPED)
            assertEquals(runtime.server!!.exitCode, 0)
            assertEquals(signals.count(STOP), 1)
            refused.start(world, "Player")
            assertEquals(refused.state, SingleplayerState.CONNECTING)
            refused.stop()
        }
    }

    /** A client process in the middle of a start; the end of its input closes its window. */
    object ExitChild {
        const val SIGNAL = "signal"
        const val WINDOW = "window"
        const val CANCEL = "cancel"
        const val OPTIMIZE = "optimize"
        const val SAVE = "save"
        const val WORLD = "Exit"

        @JvmStatic
        fun main(args: Array<String>) {
            val test = StartCancelTest().apply { setup(Path.of(args[0])) }
            val store = test.store()
            val world = store.create(SingleplayerWorld(name = WORLD))
            if ("--upgrade=hold" in args) outdated(store, world)
            val runtime = test.runtime(*args.drop(4).toTypedArray())
            val manager = test.manager(store, runtime, args[3].toLong().milliseconds)
            thread(isDaemon = true) {
                await(60.seconds) { runtime.server?.isAlive == true }
                if ("--session" in args) test.awaitOpened(store.directory(world))
                val part = Files.writeString(Path.of("${args[1]}.part"), runtime.server!!.pid.toString())
                Files.move(part, Path.of(args[1]), StandardCopyOption.ATOMIC_MOVE)
            }
            ClientCrashes.prepare()
            if (args[2] == SIGNAL || args[2] == OPTIMIZE) {
                manager.start(world, "Player", if (args[2] == OPTIMIZE) SingleplayerManager.Optimize(eraseCache = false) else null)
                return
            }
            if (args[2] == SAVE) {
                manager.start(world, "Player")
                return manager.saveAndStop()
            }
            LibreBlockSIT.setup()
            LibreBlockPropertiesLoader.load()
            ShutdownWatchdog.enabled = true
            val client = Client(createProfiles())
            client.start(audio = false, assets = false)
            val context = client.context
            val starting = CompletableFuture<StartingWorldScreen>()
            context.queue += { starting.complete(open(context.renderer[GUIRenderer]!!, world, store, manager)) }
            readlnOrNull()
            context.queue += {
                if (args[2] == CANCEL) cancel(starting.join())
                context.events.fire(WindowCloseEvent(context, context.window))
            }
        }
    }

    private class Runtime(private val data: Path, private val options: List<String>, private val installing: () -> Unit) : SingleplayerRuntime {
        val servers = CopyOnWriteArrayList<ServerHandle>()
        val installed = CountDownLatch(1)
        val server get() = servers.lastOrNull()

        override fun resolve(gameVersion: String) = RuntimeManifest(
            gameVersion = gameVersion,
            java = 25,
            server = RuntimeAsset("server.jar", "https://example.org/server.jar"),
            fabric = RuntimeManifest.Fabric("0.20.1", "net.fabricmc.loader.impl.launch.knot.KnotServer"),
        )

        override fun install(manifest: RuntimeManifest, progress: (OwnText) -> Unit): InstalledRuntime {
            installing()
            progress(OwnText("singleplayer.progress.downloading", "server.jar"))
            val directory = Files.createDirectories(data.resolve("runtime"))
            return InstalledRuntime(manifest, Files.writeString(directory.resolve("server.jar"), "server"), Files.createDirectories(directory.resolve("unpacked")), emptyList(), emptyList()).also { installed.countDown() }
        }

        override fun server(directory: Path, config: ServerConfig, runtime: InstalledRuntime): ServerHandle {
            val command = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), FakeServer::class.java.name) + options
            return FabricServer(directory, config, runtime, command = command).also { servers += it }
        }
    }

    private companion object {
        const val STATUS = "minecraft:server/status"
        const val STOP = "minecraft:server/stop"
        const val SIGTERM = 128 + 15

        /** Of the servers that have to outlive it: they are looked at after twice that long */
        val REWRITING_LIMIT = 1.seconds

        fun await(timeout: Duration = 30.seconds, condition: () -> Boolean) {
            val end = TimeSource.Monotonic.markNow() + timeout
            while (!condition()) {
                assertTrue(end.hasNotPassedNow(), "Timed out")
                Thread.sleep(10)
            }
        }

        fun open(gui: GUIRenderer, world: SingleplayerWorld, store: WorldStore, manager: SingleplayerManager) =
            StartingWorldScreen(gui, world, store, manager, account = OfflineAccount("Player", null)).also { gui.gui.push(it) }

        fun button(screen: StartingWorldScreen) = screen.narratables().map { it.element }.filterIsInstance<ButtonElement>().single()

        fun cancel(screen: StartingWorldScreen) = button(screen).onSubmit()

        /** Gives [world] a save of a version whose files the server upgrades. */
        fun outdated(store: WorldStore, world: SingleplayerWorld) {
            val buffer = OutByteBuffer()
            buffer.writeNBT(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to WorldSummary.UPGRADE_VERSION - 1, "LevelName" to world.name)), false, true)
            val level = Files.createDirectories(store.saveFolder(world)).resolve(WorldFiles.LEVEL)
            GZIPOutputStream(Files.newOutputStream(level)).use { it.write(buffer.toArray()) }
        }
    }
}
