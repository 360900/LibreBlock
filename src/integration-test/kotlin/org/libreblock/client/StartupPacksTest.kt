/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.client

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.ObserveUtil.observer
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.DirectoryPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSelectionModel
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.client.notifications.PeriodicNotifications.Notification
import org.libreblock.client.quickplay.QuickPlay
import org.libreblock.client.quickplay.QuickPlayJoin
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.local.SignatureKeyManagement
import org.libreblock.data.language.manager.LanguageManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.VanillaRegistries
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.local.LocalConnection
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.arguments.connect.AutoConnectArgument
import org.libreblock.terminal.arguments.connect.AutoConnectFactory
import org.libreblock.terminal.cli.CLI
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.io.path.div
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** data/resource-packs 23, 35, 39–41. Stop inside the preceding pack's open, after discovery and base loading. */
@Test(groups = ["rendering"], singleThreaded = true)
class StartupPacksTest {
    private class Startup(val root: Path, val name: String) {
        val profiles = createProfiles()
        val assets = profiles.resources.assets
        val folder = Files.createDirectories(root / "packs")
        val target = folder / name
        val file = root / "options.txt"
        val options = GameOptions(file)
        val client = Client(profiles)
        val initial = client.environment
        lateinit var progress: AssetsProgress
        val sentinel = ResourceLocation("startup", "probe.txt")
        val defaults = DirectoryAssetsManager(root / "base")
        lateinit var candidate: PackStackAssetsManager
        val opening = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val toasts = mutableListOf<Pair<String, String?>>()
        var closed = 0
        var openedOn: Thread? = null

        private fun zip(file: Path, meta: String) {
            ZipOutputStream(Files.newOutputStream(file)).use {
                it.putNextEntry(ZipEntry("pack.mcmeta"))
                it.write(meta.toByteArray())
                it.closeEntry()
            }
        }

        fun configure() {
            assets.defaultResourcePack = false
            assets.defaultSounds = false
            assets.disableIndexAssets = true
            assets.disableJarAssets = true
            Files.writeString(Files.createDirectories(root / "base/assets/startup") / "probe.txt", "defaults")
            zip(folder / "first.zip", """{"pack":{"description":"first","min_format":104,"max_format":104}}""")
            val old = """{"pack":{"description":"old","pack_format":46}}"""
            if (name.endsWith(".zip")) zip(target, old) else Files.writeString(Files.createDirectories(target) / "pack.mcmeta", old)
            options.onboardAccessibility.set(false)
            options.resourcePacks.set(listOf("first.zip", "file/$name"))
            options.incompatibleResourcePacks.set(listOf("file/$name"))
            options.beginStartup()
            GameOptionsManager.attach(profiles, options)
            PackService.folder = folder
        }

        fun start(required: Pack? = null, afterStart: () -> Unit = {}) {
            PackService.server.packs = listOfNotNull(required)
            PackService.init(profiles.resources)
            assertEquals(PackService.repository.selectedIds, listOfNotNull("vanilla", "file/first.zip", "file/$name", required?.id))

            val first = PackService.repository["file/first.zip"]!!
            val open = first.opener
            first::opener.forceSet {
                openedOn = Thread.currentThread()
                candidate = PackService.managers.single { first in it.packs }
                check(candidate.vanilla.loaded)
                (candidate.vanilla as PriorityAssetsManager).add(defaults.also { it.load() })
                val resources = open()
                opening.countDown()
                check(resume.await(30, TimeUnit.SECONDS))
                object : PackResources by resources {
                    override fun close() {
                        closed++
                        resources.close()
                    }
                }
            }
            client.start(audio = false)
            afterStart()
            progress = client.context.assetsProgress!!
            assertTrue(opening.await(30, TimeUnit.SECONDS), "the first pack was not opened")
            val overlay = client.context.renderer[GUIRenderer]!!.overlay!!
            assertFalse(overlay.state.fadeIn)
            GameOptionsManager.enabled = true
            PackService.toast = { title, message -> toasts += title to message }
            assertEquals(candidate.vanilla[sentinel].use { it.readBytes().decodeToString() }, "defaults")
        }

        fun finish(vanish: Boolean = true) {
            if (vanish) assertTrue(target.toFile().deleteRecursively())
            resume.countDown()
            await("startup under its overlay") { progress.finished }
            if (vanish) assertEquals(closed, 1, "partial stack must close exactly once")
        }

        fun stale() {
            val title = client.environment
            val environment = client.context.environment
            val state = client.state
            val session = client.session
            val gui = client.context.renderer[GUIRenderer]
            if (state == ClientStates.CONNECTING) await("connect screen") { gui?.gui?.screens?.singleOrNull() is ConnectScreen }
            if (state == ClientStates.DISCONNECTED) await("disconnect screen") { gui?.gui?.screens?.singleOrNull() is DisconnectedScreen }
            val atlas = gui?.atlas
            val screen = gui?.gui?.screens?.firstOrNull()
            val selected = PackService.repository.selected
            val ids = assets.selectedPacks.toList()
            val incompatible = assets.incompatiblePacks.toList()
            val saved = Files.readString(file)
            val startupField = Client::class.java.getDeclaredField("startup").apply { isAccessible = true }
            val titleCompletion = state == ClientStates.TITLE && session == null && client.context.session == null && client.context.preparing == null &&
                screen is TitleScreen && client.context.assetsProgress === progress && startupField.get(client) === progress
            val notificationCompletion = state != ClientStates.QUITTING && client.context.assetsProgress === progress
            val finishClean = notificationCompletion && GameOptionsManager.options === options
            if (state != ClientStates.QUITTING) client.notifications.reload(listOf(Notification(60, 60, "test", "test")))
            finish()
            if (state != ClientStates.QUITTING) {
                val frames = client.context.renderStats.totalFrames
                await("startup overlay callback") { client.context.renderStats.totalFrames >= frames + 3 }
                if (titleCompletion) {
                    val next = gui?.gui?.screens?.firstOrNull()
                    assertTrue(next is TitleScreen || next is AccessibilityOnboardingScreen)
                } else {
                    assertSame(gui?.gui?.screens?.firstOrNull(), screen)
                }
                if (notificationCompletion) assertFalse(client.notifications.running) else assertTrue(client.notifications.running)
            }
            assertFalse(candidate.loaded)
            assertFalse(defaults.loaded)
            assertSame(client.environment, title)
            assertSame(client.rendering.environment, title)
            assertSame(client.context.environment, environment)
            assertSame(client.state, state)
            assertSame(client.session, session)
            assertSame(client.context.renderer[GUIRenderer]?.atlas, atlas)
            assertSame(PackService.repository.selected, selected)
            assertEquals(assets.selectedPacks.toList(), ids)
            assertEquals(assets.incompatiblePacks.toList(), incompatible)
            if (finishClean) {
                val after = Files.readAllLines(file)
                val selectedLine = "resourcePacks:${GameOptionsManager.options.resourcePacks.write()}"
                val incompatibleLine = "incompatibleResourcePacks:${GameOptionsManager.options.incompatibleResourcePacks.write()}"
                assertTrue("startedCleanly:true" in after)
                assertTrue(selectedLine in after)
                assertTrue(incompatibleLine in after)
                val expected = saved.trimEnd('\n').lines().map {
                    when {
                        it.startsWith("startedCleanly:") -> "startedCleanly:true"
                        it.startsWith("resourcePacks:") -> selectedLine
                        it.startsWith("incompatibleResourcePacks:") -> incompatibleLine
                        else -> it
                    }
                }
                assertEquals(after, expected)
            } else {
                assertEquals(Files.readString(file), saved)
            }
            assertTrue(toasts.isEmpty())
        }

        fun connect(): PlaySession {
            val connection = LocalConnection({ error("unexpected connect") }, { error("unexpected connect") })
            val session = PlaySession(connection, TestAccount, Versions["26.4"]!!, profiles)
            session.state = PlaySessionStates.LOADING
            session::assets.forceSet(AssetsLoader.create(profiles.resources, session.version, packs = listOf(PackService.repository["vanilla"]!!)))
            session.assets.load()
            session.language = LanguageManager()
            client.connect(session, starter = {})
            return session
        }

        fun await(what: String, ready: () -> Boolean) {
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (!ready()) {
                check(!timeout.hasPassedNow()) { "Timed out waiting for $what" }
                Thread.sleep(10)
            }
        }
    }

    private fun fixture(name: String, test: Startup.() -> Unit): Startup {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profile = PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }
        val previousProfile = profile.get(PackService)
        val previousFolder = PackService.folder
        val previousAvailable = PackService.repository.available
        val previousSelected = PackService.repository.selected
        val previousServer = PackService.server.packs
        val previousUi = PackService.ui
        val previousToast = PackService.toast
        val previousOverlay = PackService.overlay
        val previousAbort = PackService.abort
        val previousProgress = PackService.progress
        val previousSession = CLI.session
        val previousOptions = GameOptionsManager.options
        val enabled = GameOptionsManager.enabled
        val startup = Startup(Files.createTempDirectory("startup-packs"), name)
        try {
            GameOptionsManager.enabled = false
            profile.set(PackService, null)
            startup.configure()
            startup.test()
        } finally {
            startup.resume.countDown()
            if (startup.client.state != ClientStates.QUITTING) startup.client.stop()
            val progress = try {
                startup.progress
            } catch (_: UninitializedPropertyAccessException) {
                null
            }
            if (progress != null) {
                val deadline = TimeSource.Monotonic.markNow() + 30.seconds
                while (!progress.finished) {
                    check(!deadline.hasPassedNow()) { "Timed out waiting for the startup worker to finish" }
                    Thread.sleep(10)
                }
            }
            CLI.session = previousSession
            val idle = CountDownLatch(1)
            PackService.run { idle.countDown() }
            check(idle.await(30, TimeUnit.SECONDS))
            GameOptionsManager.enabled = false
            GameOptionsManager.attach(createProfiles(), previousOptions)
            GameOptionsManager.enabled = enabled
            profile.set(PackService, previousProfile)
            PackService.folder = previousFolder
            PackService.server.packs = previousServer
            PackService.ui = previousUi
            PackService.toast = previousToast
            PackService.overlay = previousOverlay
            PackService.abort = previousAbort
            PackService.progress = previousProgress
            PackService.repository::available.forceSet(previousAvailable)
            PackService.repository::selected.forceSet(previousSelected)
            startup.root.toFile().deleteRecursively()
        }
        return startup
    }

    private fun run(name: String = "gone.zip", required: Pack? = null, test: Startup.() -> Unit) {
        val startup = fixture(name) {
            start(required)
            test()
        }
        assertFalse(startup.defaults.loaded)
        assertEquals(startup.closed, 1)
    }

    private fun recover(name: String) = run(name) {
        finish()
        assertSame(client.environment.assets.packs, candidate, "startup discarded the loaded defaults")
        assertSame(client.context.environment, client.environment)
        assertFalse(initial.assets.loaded)
        assertTrue(client.environment.assets.loaded)
        assertEquals(client.environment.assets[sentinel].use { it.readBytes().decodeToString() }, "defaults")
        assertEquals(candidate.packs.map { it.id }, listOf("vanilla"))
        assertEquals(PackService.repository.selectedIds, listOf("vanilla"))
        assertFalse("file/$name" in PackService.repository.available)
        assertTrue(assets.selectedPacks.isEmpty())
        assertTrue(assets.incompatiblePacks.isEmpty())
        val saved = Files.readAllLines(file)
        assertTrue("resourcePacks:[]" in saved)
        assertTrue("incompatibleResourcePacks:[]" in saved)
        assertTrue("startedCleanly:true" in saved)
        assertEquals(toasts, listOf("resourcePack.load_fail" to null))
        await("startup overlay dismissal") { client.context.renderer[GUIRenderer]!!.overlay == null }
    }

    fun `selected zip disappears before opening`() = recover("gone.zip")

    fun `selected folder disappears before opening`() = recover("gone")

    fun `a pack missing before discovery follows startup option normalization without recovery`() {
        fixture("gone.zip") {
            Files.delete(target)
            PackService.server.packs = emptyList()
            client.start(audio = false)
            await("initial discovery") { client.context.assetsProgress!!.finished }
            assertEquals(client.environment.assets.packs!!.packs.map { it.id }, listOf("vanilla", "file/first.zip"))
            assertEquals(assets.selectedPacks.toList(), listOf("first.zip"))
            assertEquals(assets.incompatiblePacks.toList(), listOf("file/$name"))
        }
    }

    fun `intact startup selection stays open until shutdown`() = run {
        finish(vanish = false)
        assertSame(client.environment.assets.packs, candidate)
        assertEquals(closed, 0)
        assertEquals(candidate.packs.map { it.id }, listOf("vanilla", "file/first.zip", "file/$name"))
        assertEquals(assets.selectedPacks.toList(), listOf("first.zip", "file/$name"))
        assertEquals(assets.incompatiblePacks.toList(), listOf("file/$name"))
        assertTrue(toasts.isEmpty())
    }

    fun `a broken glyph at startup recovers to the required packs`() {
        fixture("broken") {
            PackService.server.packs = emptyList()
            val font = javaClass.getResourceAsStream("/font/boxes.ttf")!!.use { it.readAllBytes() }
            val data = ByteBuffer.wrap(font)
            val table = (0 until data.getShort(4).toInt()).first { String(font, 12 + it * 16, 4, Charsets.US_ASCII) == "glyf" }
            data.putShort(data.getInt(12 + table * 16 + 8), Short.MAX_VALUE)
            val fonts = Files.createDirectories(target / "assets/test/font")
            Files.write(fonts / "boxes.ttf", font)
            Files.writeString(fonts / "bad.json", """{"providers":[{"type":"ttf","file":"test:boxes.ttf"}]}""")
            client.start(audio = false)
            PackService.toast = { title, message -> toasts += title to message }
            await("the recovery") { toasts.isNotEmpty() }
            assertEquals(toasts, listOf("resourcePack.load_fail" to null))
            assertEquals(PackService.repository.selectedIds, listOf("vanilla"))
            assertEquals(client.environment.assets.packs!!.packs.map { it.id }, listOf("vanilla"))
            assertTrue(assets.selectedPacks.isEmpty())
            await("the overlay dismissal") { client.context.assetsProgress!!.finished && client.context.renderer[GUIRenderer]!!.overlay == null }
            assertTrue(client.context.renderer[GUIRenderer]!!.gui.screens.single() is TitleScreen)
        }
    }

    private fun pack(startup: Startup, vararg files: Pair<String, ByteArray>) {
        for ((path, data) in files) {
            val file = startup.target / "assets/minecraft" / path
            Files.createDirectories(file.parent)
            Files.write(file, data)
        }
    }

    /** Starts with a pack of [files]; [test] runs once the title shows without the overlay. */
    private fun starts(vararg files: Pair<String, ByteArray>, test: Startup.() -> Unit) {
        fixture("broken") {
            PackService.server.packs = emptyList()
            pack(this, *files)
            client.start(audio = false)
            PackService.toast = { title, message -> toasts += title to message }
            await("the title") { client.context.assetsProgress!!.finished && client.context.renderer[GUIRenderer]!!.overlay == null }
            assertTrue(client.context.renderer[GUIRenderer]!!.gui.screens.single() is TitleScreen)
            test()
        }
    }

    private fun recoversAtStart(vararg files: Pair<String, ByteArray>) = starts(*files) {
        assertEquals(toasts, listOf("resourcePack.load_fail" to null))
        assertEquals(PackService.repository.selectedIds, listOf("vanilla"))
        assertEquals(client.environment.assets.packs!!.packs.map { it.id }, listOf("vanilla"))
        assertTrue(assets.selectedPacks.isEmpty())
        assertTrue(assets.incompatiblePacks.isEmpty())
    }

    fun `an atlas that can not be built at startup recovers to the required packs`() =
        recoversAtStart("atlases/blocks.json" to """{"sources":[{"type":"directory","source":"block/","prefix":"block/"}]}""".toByteArray())

    fun `a broken particle list at startup recovers to the required packs`() = recoversAtStart("particles/flame.json" to """{"textures":null}""".toByteArray())

    fun `textures that fit no atlas at startup recover to the required packs`() {
        fun image(width: Int, height: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY), "png", it) }.toByteArray()
        recoversAtStart("textures/block/stone.png" to image(16384, 1), "textures/block/dirt.png" to image(1, 16384))
    }

    fun `a broken model at startup keeps the packs`() = starts("models/block/stone.json" to "{".toByteArray(), "blockstates/dirt.json" to "{".toByteArray()) {
        assertTrue(toasts.isEmpty())
        assertEquals(PackService.repository.selectedIds, listOf("vanilla", "file/first.zip", "file/$name"))
        assertEquals(assets.selectedPacks.toList(), listOf("first.zip", "file/$name"))
    }

    fun `what the start checked is kept for the join`() {
        val made = CopyOnWriteArrayList<SessionPreload>()
        fixture("fine") {
            PackService.server.packs = emptyList()
            val create = JoinPreload::class.java.getDeclaredField("create").apply { isAccessible = true }.get(client.preload).unsafeCast<(SelectedProfiles, Version) -> SessionPreload>()
            client::preload.forceSet(JoinPreload { profiles, version -> create(profiles, version).also { made += it } })
            client.start(audio = false)
            await("the title") { client.context.assetsProgress!!.finished && client.context.renderer[GUIRenderer]!!.overlay == null }
            val preload = made.single()
            client.prepareJoin()
            assertSame(client.preload.take(profiles, Versions["26.4"]!!), preload)
            assertNotNull(preload.takeAtlases())
            preload.close()
            assertEquals(made.size, 1)
        }
    }

    private fun required(open: () -> PackResources) = Pack("required", "test", PackSource.WORLD, true, PackPosition.TOP, true, null, PackSources.VANILLA_METADATA, open)

    fun `recovery retains required packs and closes them on shutdown`() {
        var opens = 0
        var closes = 0
        val required = required {
            opens++
            object : PackResources by DirectoryPackResources(PackService.folder) {
                override fun close() { closes++ }
            }
        }
        run(required = required) {
            finish()
            assertSame(client.environment.assets.packs, candidate)
            assertEquals(candidate.packs.map { it.id }, listOf("vanilla", required.id))
            assertSame(PackService.repository.selected, candidate.packs)
            assertEquals(opens, 1)
            assertEquals(closes, 0)
            assertEquals(toasts, listOf("resourcePack.load_fail" to null))
        }
        assertEquals(closes, 1)
    }

    fun `a failed required open with optional packs selected keeps the integrated fallback`() = run(required = required { throw NoSuchFileException("required") }) {
        finish(vanish = false)
        assertSame(client.environment, initial)
        assertTrue(initial.assets.loaded)
        assertFalse(defaults.loaded)
        assertEquals(closed, 1)
        assertEquals(assets.selectedPacks.toList(), listOf("first.zip", "file/$name"))
        assertEquals(assets.incompatiblePacks.toList(), listOf("file/$name"))
        assertTrue(toasts.isEmpty())
    }

    fun `failed recovery tries required packs once and ends the overlay at title`() {
        var opens = 0
        run(required = required { opens++; throw NoSuchFileException("required") }) {
            finish()
            assertEquals(opens, 1)
            assertSame(client.environment, initial)
            assertEquals(client.state, ClientStates.TITLE)
            assertNull(client.context.renderer[GUIRenderer]!!.overlay)
            assertFalse(defaults.loaded)
            assertEquals(PackService.repository.selectedIds, listOf("vanilla", "required"))
            assertTrue(assets.selectedPacks.isEmpty())
            assertTrue(assets.incompatiblePacks.isEmpty())
            val saved = Files.readAllLines(file)
            assertTrue("resourcePacks:[]" in saved)
            assertTrue("incompatibleResourcePacks:[]" in saved)
            assertTrue("startedCleanly:true" in saved)
            assertEquals(toasts, listOf("resourcePack.load_fail" to null))
        }
    }

    private fun resetQuickPlay() {
        val ran = QuickPlayJoin::class.java.getDeclaredField("ran").apply { isAccessible = true }.get(null) as AtomicBoolean
        ran.set(false)
    }

    fun `failed recovery at startup runs quick play`() {
        val previousRequested = QuickPlay.requested
        val previousHome = RunConfiguration.home
        fixture("gone.zip") {
            try {
                RunConfiguration.home = root / "home"
                QuickPlay.requested = QuickPlay.Variant.Singleplayer("Missing")
                resetQuickPlay()
                val failing = required { throw NoSuchFileException("required") }
                start(failing)
                finish()
                val frames = client.context.renderStats.totalFrames
                await("startup completion") { client.context.renderStats.totalFrames >= frames + 3 }
                val screen = client.context.renderer[GUIRenderer]!!.gui.screens.firstOrNull()
                assertTrue(screen is DisconnectedScreen, "quick play did not run after failed recovery: $screen")
            } finally {
                QuickPlay.requested = previousRequested
                resetQuickPlay()
                RunConfiguration.home = previousHome
            }
        }
    }

    fun `failed recovery while startup assets load keeps the startup owner and commits`() {
        val previousRequested = QuickPlay.requested
        val previousHome = RunConfiguration.home
        fixture("gone.zip") {
            try {
                RunConfiguration.home = root / "home"
                QuickPlay.requested = QuickPlay.Variant.Singleplayer("Missing")
                resetQuickPlay()
                start(required = null)
                val gui = client.context.renderer[GUIRenderer]!!
                PackService.abort()
                await("startup completion") { gui.gui.screens.firstOrNull() is DisconnectedScreen }
                assertFalse(progress.finished, "startup assets finished before recovery completion")
                resume.countDown()
                await("startup worker") { progress.finished }
                assertSame(client.environment.assets.packs, candidate)
                assertTrue(candidate.loaded)
                assertTrue(client.environment.assets.loaded)
                assertTrue(defaults.loaded)
                assertFalse(initial.assets.loaded)
                assertSame(client.context.environment, client.environment)
            } finally {
                QuickPlay.requested = previousRequested
                resetQuickPlay()
                RunConfiguration.home = previousHome
            }
        }
    }

    fun `a stale startup at title still saves clean startup without adopting a new selection`() {
        fixture("gone.zip") {
            start(required = null)
            val selection = PackSelectionModel(PackService.repository)
            selection.unselect(PackService.repository["file/$name"]!!)
            val replacement = PackService.repository.selected
            assets.selectedPacks.clear()
            assets.selectedPacks += "first.zip"
            assets.incompatiblePacks.clear()
            val frames = client.context.renderStats.totalFrames
            finish(vanish = false)
            await("startup overlay callback") { client.context.renderStats.totalFrames >= frames + 3 }
            assertSame(client.environment, initial)
            assertSame(PackService.repository.selected, replacement)
            assertEquals(PackService.repository.selectedIds, listOf("vanilla", "file/first.zip"))
            assertEquals(assets.selectedPacks.toList(), listOf("first.zip"))
            assertTrue(assets.incompatiblePacks.isEmpty())
            assertTrue(GameOptionsManager.options.startedCleanly.value)
            val saved = Files.readAllLines(file)
            assertTrue("startedCleanly:true" in saved)
            assertTrue("resourcePacks:[\"first.zip\"]" in saved)
            assertTrue("incompatibleResourcePacks:[]" in saved)
            assertFalse(candidate.loaded)
            assertFalse(defaults.loaded)
            assertEquals(closed, 1)
            assertTrue(toasts.isEmpty())
        }
    }

    fun `a stale startup at title still runs onboarding completion once`() {
        fixture("gone.zip") {
            start(required = null)
            val gui = client.context.renderer[GUIRenderer]!!
            assertTrue(gui.gui.screens.firstOrNull() is TitleScreen)
            options.onboardAccessibility.set(true)
            assets.incompatiblePacks += "file/new.zip"
            val frames = client.context.renderStats.totalFrames
            finish(vanish = false)
            await("onboarding completion") { gui.gui.screens.firstOrNull() is AccessibilityOnboardingScreen }
            val screen = gui.gui.screens.firstOrNull()
            await("startup overlay dismissal") { client.context.renderStats.totalFrames >= frames + 3 && gui.overlay == null }
            assertSame(gui.gui.screens.firstOrNull(), screen)
            assertNull(gui.overlay)
            assertFalse(candidate.loaded)
            assertFalse(defaults.loaded)
            assertEquals(closed, 1)
            assertTrue(toasts.isEmpty())
        }
    }

    fun `later selection wins before commit even with the same ids`() = run {
        val ids = PackService.repository.selectedIds
        PackService.repository.select(emptyList())
        PackService.repository.select(ids)
        stale()
    }

    fun `selection changes while the required retry opens discard even a successful retry`() {
        var closes = 0
        lateinit var replacement: List<Pack>
        val required = required {
            PackService.repository.select(listOf("file/first.zip"))
            replacement = PackService.repository.selected
            object : PackResources by DirectoryPackResources(PackService.folder) {
                override fun close() { closes++ }
            }
        }
        run(required = required) {
            val saved = Files.readString(file)
            finish()
            assertSame(PackService.repository.selected, replacement)
            assertSame(client.environment, initial)
            assertFalse(defaults.loaded)
            assertEquals(closes, 1)
            assertEquals(Files.readString(file), saved.replace("startedCleanly:false", "startedCleanly:true"))
            assertTrue(toasts.isEmpty())
        }
    }

    fun `an arriving server source is not opened by the old startup`() = run {
        var opens = 0
        PackService.server.packs = listOf(required { opens++; error("another owner") })
        stale()
        assertEquals(opens, 0)
    }

    fun `changed options win without a repository refresh`() = run {
        assets.incompatiblePacks += "file/new.zip"
        stale()
    }

    fun `replacement profiles own the title`() = run {
        val next = createProfiles()
        next.resources.assets.selectedPacks += "file/new.zip"
        client.rendering.runOnRenderThread { client.environment.profiles = next }
        stale()
        assertEquals(next.resources.assets.selectedPacks.toList(), listOf("file/new.zip"))
    }

    fun `a rebound options file is not cleared or marked clean`() = run {
        val next = GameOptions(root / "next.txt")
        next.resourcePacks.set(listOf("file/new.zip"))
        next.beginStartup()
        GameOptionsManager.attach(createProfiles(), next)
        val saved = Files.readString(root / "next.txt")
        stale()
        assertEquals(next.resourcePacks.value, listOf("file/new.zip"))
        assertEquals(Files.readString(root / "next.txt"), saved)
    }

    fun `a newer title environment keeps its assets`() = run {
        val next = ClientAssets.createIntegrated(profiles)
        client.applyEnvironment(next)
        stale()
        assertTrue(next.assets.loaded)
    }

    fun `a superseded startup only finishes its own progress`() = run {
        val next = AssetsProgress()
        client.rendering.runOnRenderThread { client.context.assetsProgress = next }
        stale()
        assertSame(client.context.assetsProgress, next)
        assertFalse(next.finished)
    }

    fun `only the installed startup owner may recover`() = run {
        val owner = PackService.ui
        try {
            PackService.ui = PackService.NOOP_UI
            stale()
        } finally {
            PackService.ui = owner
        }
    }

    /** A join from the command line waits for the startup load, whose assets the title keeps after the session. */
    fun `a command line connect waits for the startup assets`() {
        val previousDisabled = RenderingOptions.disabled
        val accounts = DataObserver::class.java.getDeclaredField("value").apply { isAccessible = true }
        val previousAccounts: AccountProfile? = AccountProfileManager.selected // unset without a boot
        val created = CountDownLatch(1)
        var early = false
        try {
            run {
                RenderingOptions.disabled = false
                AccountProfileManager.selected = AccountProfile()
                val argument = AutoConnectArgument {
                    object : AutoConnectFactory {
                        override fun create(version: Version, account: Account): PlaySession {
                            early = !progress.finished
                            created.countDown()
                            throw IllegalStateException("no server")
                        }
                    }
                }
                val command = object : CliktCommand() {
                    val connect by argument
                    override fun run() = Unit
                }
                command.parse(listOf("--protocol-version", "26.4", "--account", "Tester"))
                client.asActive { argument.connect() }
                finish(vanish = false)
                assertTrue(created.await(30, TimeUnit.SECONDS), "the command line connect did not run")
                await("disconnect screen") { client.state == ClientStates.DISCONNECTED }
                assertFalse(early, "connected while the startup assets were loading")
                assertSame(client.environment.assets.packs, candidate, "the connect dropped the startup assets")
                assertTrue(client.environment.assets.loaded)
            }
        } finally {
            RenderingOptions.disabled = previousDisabled
            accounts.set(AccountProfileManager::selected.observer, previousAccounts)
        }
    }

    /** data/resource-packs rule 39 and other/client-lifecycle-telemetry rule 39: startup asset loading runs asynchronously off the caller. */
    fun `startup asset loading is queued on a pool worker when the pool is busy`() {
        val release = CountDownLatch(1)
        fixture("gone.zip") {
            // Every blocker is either running on a worker or waiting in the queue, so a non-force submit falls back inline.
            repeat(DefaultThreadPool.threadCount) {
                DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
                    release.await(30, TimeUnit.SECONDS)
                }
            }
            try {
                start(afterStart = { release.countDown() })
                assertTrue(openedOn != null && openedOn !== Thread.currentThread(), "startup assets opened inline on the caller")
                finish()
                assertSame(client.environment.assets.packs, candidate)
            } finally {
                release.countDown()
            }
        }
    }

    fun `a connecting session owns its resources before attachment`() = run {
        val session = connect()
        val stack = session.assets.packs!!.revision
        assertEquals(client.state, ClientStates.CONNECTING)
        assertNull(client.context.session)
        stale()
        assertSame(session.assets.packs!!.revision, stack)
        client.leavePlay()
        session.releaseAssets()
    }

    fun `late recovery cannot reload or queue a replacement behind an attached session`() = run {
        val session = connect()
        session.registries.parent = VanillaRegistries.load(session.version, SimpleLatch(0))
        session::player.forceSet(LocalPlayerEntity(TestAccount, session, SignatureKeyManagement(session, TestAccount)))
        session.player.startInit()
        session.camera.init()
        client.enterPlay(session)
        assertEquals(client.state, ClientStates.PLAYING)
        assertSame(client.context.session, session)
        val stack = session.assets.packs!!.revision
        stale()
        assertSame(session.assets.packs!!.revision, stack)
        client.leavePlay()
        assertSame(client.context.environment, initial)
        session.releaseAssets()
    }

    fun `late recovery leaves the disconnect screen alone`() = run {
        val session = connect()
        session.state = PlaySessionStates.DISCONNECTED
        await("disconnect") { client.state == ClientStates.DISCONNECTED }
        assertNull(client.session)
        stale()
        session.releaseAssets()
    }

    fun `returning to title after connecting does not revive startup`() = run {
        val session = connect()
        client.leavePlay()
        assertEquals(client.state, ClientStates.TITLE)
        stale()
        session.releaseAssets()
    }

    fun `shutdown during open disposes the late candidate without saving or notifying`() = run {
        client.stop()
        assertEquals(client.state, ClientStates.QUITTING)
        stale()
        assertFalse(client.notifications.running)
    }
}
