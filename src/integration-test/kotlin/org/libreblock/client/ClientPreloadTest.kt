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

package org.libreblock.client

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.PackState
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.releaseTextures
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.PackSelectionScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.PackTexts
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.StartingWorldScreen
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldStore
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.div
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** When the client loads for the next join, and when it lets go of that again. */
@Test(groups = ["rendering"], singleThreaded = true)
class ClientPreloadTest {
    private val made = CopyOnWriteArrayList<Made>()
    private var creating: () -> Unit = {}

    /** Set once it is made, thus after [made] */
    @Volatile
    private var started: SessionPreload? = null
    private val last get() = started!!
    private lateinit var root: Path

    /** What was loaded for one join, with the packs it was loaded from */
    private class Made(val packs: List<String>) : AssetsManager {
        @Volatile
        var dropped = false
        override val loaded get() = !dropped

        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() {
            dropped = true
        }

        override fun getOrNull(path: ResourceLocation): InputStream? = null
        override fun get(path: ResourceLocation): InputStream = throw FileNotFoundException(path.toString())
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
    }

    private fun preload() = JoinPreload { profiles, version ->
        creating()
        val state = PackService.state(profiles.resources)
        val assets = { SessionAssetsManager(AssetsLoader.createIntegrated(profiles.resources, version).properties).apply { this += Made(state.packs.map(PackState.Content::id)).also { made += it }; packState = state } }
        SessionPreload(profiles, version, { throw UnsupportedOperationException() }, assets, loadLanguage = { _, _ -> throw UnsupportedOperationException() }).start { it() }.also { started = it }
    }

    private fun pack(name: String, text: String): Path {
        val file = PackService.folder / name
        Files.createDirectories(file.parent)
        ZipOutputStream(Files.newOutputStream(file)).use {
            for ((entry, content) in mapOf("pack.mcmeta" to """{"pack": {"description": "d", "min_format": 104, "max_format": 104}}""", "assets/example/text.txt" to text)) {
                it.putNextEntry(ZipEntry(entry))
                it.write(content.toByteArray())
                it.closeEntry()
            }
        }
        return file
    }

    /** A client in the menu that loaded for its next join. */
    private fun run(test: (Client, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        root = Files.createTempDirectory("libreblock-preload").toRealPath()
        val folder = PackService.folder
        val listeners = PackService.reloadListeners.toList()
        PackService.folder = Files.createDirectories(root / "resourcepacks")
        pack("a.zip", "one")
        PackService.init(profiles.resources)
        reset("file/a.zip")
        made.clear()
        started = null
        creating = {}
        val client = Client(profiles)
        client::preload.forceSet(preload())
        try {
            client.start(audio = false, assets = false)
            client.context.input.activity.input() // else a test process older than PRELOAD_KEPT is a menu nobody uses
            PackService.reloadListeners.clear()
            Client::class.java.getDeclaredField("preloads").apply { isAccessible = true }.setBoolean(client, true)
            client.prepareJoin()
            until("the first preload") { made.size == 1 && started != null }
            assertTrue("file/a.zip" in made[0].packs)
            test(client, client.context.renderer[GUIRenderer]!!)
        } finally {
            ClientCrashes.enabled = false
            ClientCrashes.clear()
            client.stop()
            PackService.reloadListeners.clear()
            PackService.reloadListeners += listeners
            PackService.folder = folder
            reset()
            root.toFile().deleteRecursively()
        }
    }

    private fun reset(vararg packs: String) {
        val profile = PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(PackService) as ResourcesProfile
        PackService.refresh()
        PackService.repository.select(packs.toList())
        profile.assets.incompatiblePacks.clear()
        profile.assets.selectedPacks.clear()
        profile.assets.selectedPacks += listOf("vanilla") + packs
        PackService.repository.select(profile.assets.selectedPacks.toList())
    }

    fun `a pack reload loads again`() = run { _, _ ->
        PackService.reload()
        until("a new preload") { made.size == 2 && made[0].dropped }
        assertFalse(made[1].dropped)
    }

    fun `a join uses what was loaded, but not once a pack changed since`() = run { client, _ ->
        val loaded = client.preload.take(client.profiles, last.version)
        assertSame(loaded, last)
        assertNotNull(loaded.assets())
        assertFalse(made[0].dropped)

        val late = client.preload.take(client.profiles, last.version)
        assertEquals(made.size, 2)
        pack("a.zip", "a text that is not the one loaded")
        PackService.refresh()
        assertNull(late.assets())
        assertTrue(made[1].dropped)
    }

    fun `the pack screen keeps it without a change and loads again for a changed pack`() = run { client, gui ->
        fun visit() {
            val screen = PackSelectionScreen(gui)
            client.openScreen { gui.gui.push(screen) }
            frames(client)
            client.openScreen { screen.leave() }
            settle(client)
        }
        visit()
        assertEquals(made.size, 1)
        assertFalse(made[0].dropped)

        pack("a.zip", "another text")
        visit()
        until("a new preload") { made.size == 2 && made[0].dropped }
        visit()
        assertEquals(made.size, 2)
        assertFalse(made[1].dropped)
    }

    fun `leaving a server with a pack loads once, without that pack`() = run { client, _ ->
        val session = createPlaySession()
        client.connect({ session }, starter = {})
        until("the session") { client.session === session }
        until("its own preload only") { made[0].dropped }
        session.state = PlaySessionStates.PLAYING
        until("playing") { client.state == ClientStates.PLAYING }
        val applied = CountDownLatch(1)
        PackService.pushWorld(pack("../server.zip", "server")) { applied.countDown() }
        applied.await()
        settle(client)
        assertTrue(PackService.repository.selectedIds.any { it.startsWith("server/") })
        assertEquals(made.size, 1)

        client.backToTitle()
        until("a new preload") { made.size == 2 }
        settle(client)
        assertEquals(made.size, 2)
        assertTrue(made[1].packs.none { it.startsWith("server/") }, "${made[1].packs}")
        assertFalse(made[1].dropped)
    }

    fun `a world start that fails or is cancelled loads for the next join`() = run { client, gui ->
        val store = WorldStore(root / "singleplayer")
        fun open(launch: () -> Nothing) = StartingWorldScreen(gui, SingleplayerWorld(name = "Test"), store, SingleplayerManager(store), launch = { launch() }, account = OfflineAccount("Player", null)).also { screen -> client.openScreen { gui.gui.push(screen) } }

        open { throw IllegalStateException("no server") }
        until("a preload after the failure") { made.size == 2 && made[0].dropped }

        val started = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val screen = open { started.countDown(); stopped.await(); throw IllegalStateException("stopped") }
        started.await()
        client.openScreen { screen.abort() }
        stopped.countDown()
        until("a preload after the cancel") { made.size == 3 && made[1].dropped }
        assertFalse(made[2].dropped)
    }

    fun `a session that starts while it loads leaves none behind`() = run { client, _ ->
        val busy = CountDownLatch(1)
        val loading = CountDownLatch(1)
        creating = { loading.countDown(); busy.await() }
        PackService.reload()
        loading.await()
        val session = createPlaySession()
        client.connect({ session }, starter = {})
        until("the session") { client.session === session }
        busy.countDown()
        until("nothing idle") { made.size == 2 && made.all { it.dropped } }
        client.prepareJoin()
        settle(client)
        assertEquals(made.size, 2)
    }

    fun `a minimised window gives the memory back`() = run { client, _ ->
        val window = client.context.window as DummyWindow
        client.openScreen { window.iconified = true }
        until("nothing idle") { made[0].dropped }
        client.prepareJoin()
        settle(client)
        assertEquals(made.size, 1)
        client.openScreen { window.iconified = false }
        until("a new preload") { made.size == 2 }
        assertFalse(made[1].dropped)
    }

    fun `a menu nobody uses gives the memory back until the next input`() = run { client, _ ->
        val activity = client.context.input.activity
        var skipped = 0L
        activity::class.java.getDeclaredField("clock").apply { isAccessible = true }.set(activity, { MonotonicClock.millis + skipped })
        activity.input()
        skipped = Client.PRELOAD_KEPT.inWholeMilliseconds / 2
        frames(client)
        settle(client)
        assertFalse(made[0].dropped)

        skipped = Client.PRELOAD_KEPT.inWholeMilliseconds
        until("nothing idle") { made[0].dropped }
        client.prepareJoin()
        settle(client)
        assertEquals(made.size, 1)

        activity.input()
        until("a new preload") { made.size == 2 }
        settle(client)
        assertEquals(made.size, 2)
        assertFalse(made[1].dropped)
    }

    fun `a reload short of memory gives up what was loaded for the next join`() = run { client, _ ->
        client.context.releaseTextures()
        assertTrue(made[0].dropped)
        assertFalse(made.size > 1)
    }

    fun `a world that filled the memory is left by a pack reload, which keeps the packs`() = run { client, _ ->
        val session = createPlaySession()
        client.connect({ session }, starter = {})
        until("the session") { client.session === session }
        session.state = PlaySessionStates.PLAYING
        until("playing") { client.state == ClientStates.PLAYING }
        settle(client)
        val toasts = CopyOnWriteArrayList<String>()
        val toast = PackService.toast
        PackService.toast = { title, message -> toasts += title; toast(title, message) }
        val tries = CopyOnWriteArrayList<Boolean>()
        PackService.reloadListeners += {
            val playing = client.context.session != null
            tries += playing
            if (playing) throw OutOfMemoryError("world")
        }
        PackService.reload()
        until("the second try") { toasts.isNotEmpty() }
        assertEquals(tries, listOf(true, false))
        assertEquals(toasts, listOf("libreblock:packs.memory.title"))
        assertNull(client.session)
        assertEquals(client.state, ClientStates.TITLE)
        assertTrue("file/a.zip" in PackService.repository.selectedIds)
        assertEquals(PackTexts.text("libreblock:packs.memory.title").message, "Not enough memory")
    }

    fun `after running out of memory nothing is loaded ahead`() = run { client, gui ->
        ClientCrashes.enabled = true
        client.context.queue += { throw OutOfMemoryError("menu") }
        until("the out-of-memory screen") { gui.gui.elementOrderSnapshot().any { (it as? LayoutedGUIElement<*>)?.layout is OutOfMemoryScreen } }
        ClientCrashes.enabled = false
        assertTrue(made[0].dropped)
        client.prepareJoin()
        settle(client)
        assertEquals(made.size, 1)
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        session.state = PlaySessionStates.LOADING
        return session
    }

    /** Waits until the pack thread and the client's session tasks did all that is queued now. */
    private fun settle(client: Client) {
        val tasks = Client::class.java.getDeclaredField("tasks").apply { isAccessible = true }.get(client) as java.util.concurrent.ExecutorService
        repeat(2) {
            val packs = CountDownLatch(1)
            PackService.run { packs.countDown() }
            packs.await()
            tasks.submit {}.get()
        }
    }

    private fun frames(client: Client) {
        val start = client.context.renderStats.totalFrames
        until("two frames") { client.context.renderStats.totalFrames >= start + 2 }
    }

    private fun until(name: String, condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $name; made ${made.map { "${it.packs} dropped=${it.dropped}" }}" }
            Thread.sleep(10)
        }
    }
}
