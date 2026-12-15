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

package org.libreblock.client

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.pack.server.ActivationState
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.client.resourcepack.ClientPacks
import org.libreblock.client.resourcepack.PackService
import org.libreblock.client.server.ServerConnector
import org.libreblock.client.server.ServerData
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.assets.AssetsC
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.JoinTimings
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ResourcePackScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.events.session.play.PlaySessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.packets.s2c.common.resourcepack.RemoveResourcepackS2CP
import org.libreblock.protocol.packets.s2c.common.resourcepack.ResourcepackS2CP
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.protocol.packets.s2c.common.TransferS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.cli.CLI
import java.net.ConnectException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class ConnectFlowTest {

    fun `connecting, playing, disconnect, retry, cancel, kick and error`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val window = context.window

            var session = createPlaySession()
            client.connect({ session }, starter = {})
            assertEquals(client.state, ClientStates.CONNECTING)
            awaitFrames(context, 2)
            assertSame(screen<ConnectScreen>(guiRenderer)?.session, session)

            session.state = PlaySessionStates.LOADING_ASSETS
            awaitFrames(context, 2)
            assertEquals(screen<ConnectScreen>(guiRenderer)?.status?.text, PlaySessionStates.LOADING_ASSETS)
            session.state = PlaySessionStates.ESTABLISHING
            awaitFrames(context, 2)
            assertEquals((screen<ConnectScreen>(guiRenderer)?.status?.text as ChatComponent).message, "Contacting the server...")
            session.connectStatus = "connect.authorizing"
            awaitFrames(context, 2)
            assertEquals((screen<ConnectScreen>(guiRenderer)?.status?.text as ChatComponent).message, "Signing in...")
            val firstDraw = AtomicReference<Boolean>()
            client.rendering.runOnRenderThread {
                context.renderer.register(object : Renderer {
                    override val context = client.context
                    override val framebuffer = null

                    override fun postDraw() {
                        if (context.session == null || firstDraw.get() != null) return
                        firstDraw.set(guiRenderer.gui.elementOrder.isEmpty() && context.joinTimings?.ready == true)
                    }
                })
            }
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            assertSame(context.session, session)
            awaitFrames(context, 2)
            assertEquals(firstDraw.get(), true, "The first world draw must have closed the loading screen and still be timed")
            assertNull(context.joinTimings)
            assertTrue(guiRenderer.gui.elementOrder.isEmpty())

            session.state = PlaySessionStates.DISCONNECTED
            awaitState(client, ClientStates.DISCONNECTED)
            assertNull(context.session)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertEquals(disconnected!!.reasonText.message, "You were disconnected")
            assertEquals(disconnected.titleText.message, "Lost connection to the server")
            assertTrue(!disconnected.canPop)
            assertSame(context.window, window)

            session = createPlaySession()
            client.retry()
            assertEquals(client.state, ClientStates.CONNECTING)
            awaitFrames(context, 2)
            assertNotNull(screen<ConnectScreen>(guiRenderer))
            screen<ConnectScreen>(guiRenderer)!!.cancel()
            awaitState(client, ClientStates.TITLE)
            assertNull(context.session)
            awaitFrames(context, 2)
            assertTrue(screen<TitleScreen>(guiRenderer) != null)
            assertSame(context.window, window)

            client.retry()
            assertEquals(client.state, ClientStates.TITLE)

            session = createPlaySession()
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            val reason = ChatComponent.of("Kicked for testing")
            session.events.fire(KickEvent(session, reason))
            session.state = PlaySessionStates.KICKED
            awaitState(client, ClientStates.DISCONNECTED)
            assertNull(context.session)
            awaitFrames(context, 2)
            val kicked = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(kicked)
            assertEquals(kicked!!.reasonText.message, reason.message)
            assertEquals(kicked.titleText.message, "Lost connection to the server")

            client.backToTitle()
            assertEquals(client.state, ClientStates.TITLE)
            awaitFrames(context, 2)
            assertTrue(screen<TitleScreen>(guiRenderer) != null)
            assertSame(context.window, window)

            session = createPlaySession()
            client.connect({ session }, starter = {})
            session.error = RuntimeException("boom")
            session.state = PlaySessionStates.ERROR
            awaitState(client, ClientStates.DISCONNECTED)
            assertNull(context.session)
            awaitFrames(context, 2)
            val errored = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(errored)
            assertEquals(errored!!.reasonText.message, "boom")
            assertEquals(errored.titleText.message, "Couldn't connect to the server.")

            client.backToTitle()
            awaitFrames(context, 2)
            assertTrue(screen<TitleScreen>(guiRenderer) != null)
            assertSame(context.window, window)
        } finally {
            client.stop()
        }
    }

    /** ui/screens 28: Cancel returns to the parent, unless another join has already taken its place. */
    fun `cancelling during the final attach leaves the parent screen`() = cancelAtCommit(replace = false)

    fun `cancelling during the final attach cannot complete or dismiss the next join`() = cancelAtCommit(replace = true)

    private fun cancelAtCommit(replace: Boolean) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val resume = CountDownLatch(1)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val first = createPlaySession()
            val next = if (replace) createPlaySession() else null
            val committed = CountDownLatch(1)
            val terminated = CountDownLatch(1)
            val afterCommit = CompletableFuture<ConnectScreen?>()
            first::state.observe(this) { if (it == PlaySessionStates.DISCONNECTED) terminated.countDown() }
            client.connect(first, starter = {})
            awaitScreen<ConnectScreen>(gui)
            val connecting = screen<ConnectScreen>(gui)!!
            val timings = context.joinTimings!!
            val shader = (context.system as DummyRenderSystem).shader
            shader.onRemember = {
                // commitPlay has published the world. Sample the GUI before queued detach and connect tasks can change it.
                shader.onRemember = null
                context.queue += { afterCommit.complete(screen<ConnectScreen>(gui)) }
                committed.countDown()
                check(resume.await(30, SECONDS))
            }
            first.state = PlaySessionStates.PLAYING
            assertTrue(committed.await(30, SECONDS))
            assertSame(context.session, first)
            val cancelling = CompletableFuture.runAsync { connecting.cancel() }
            assertTrue(terminated.await(30, SECONDS))
            assertNull(client.session)
            assertFalse(cancelling.isDone)
            if (next != null) client.connect(next, starter = {})
            val replacement = context.joinTimings
            resume.countDown()

            cancelling.get(30, SECONDS)
            assertSame(afterCommit.get(30, SECONDS), connecting, "A cancelled attach cleared the GUI")
            awaitFrames(context, 2)
            assertFalse(timings.ready)
            assertNull(context.session)
            if (next == null) {
                assertEquals(client.state, ClientStates.TITLE)
                assertNull(context.joinTimings)
                assertNotNull(screen<TitleScreen>(gui))
            } else {
                assertSame(client.session, next)
                assertEquals(client.state, ClientStates.CONNECTING)
                assertSame(screen<ConnectScreen>(gui)?.session, next)
                assertNotSame(replacement, timings)
                assertFalse(replacement!!.ready)
                assertSame(context.joinTimings, replacement)
                next.state = PlaySessionStates.PLAYING
                awaitState(client, ClientStates.PLAYING)
                awaitFrames(context, 2)
                assertSame(context.session, next)
                assertTrue(replacement.ready)
                assertNull(context.joinTimings)
                assertTrue(gui.gui.elementOrder.isEmpty())
            }
        } finally {
            resume.countDown()
            client.stop()
        }
    }

    private fun withClient(test: (Client, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        val previous = CLI.session
        val world = QuickPlayLog.world
        try {
            client.start(audio = false, assets = false)
            test(client, client.context.renderer[GUIRenderer]!!)
        } finally {
            client.stop()
            CLI.session = previous
            QuickPlayLog.world = world
        }
    }

    /** Stop at transfer validation by default (protocol/cookies-transfers-links 2). */
    private fun transfer(session: PlaySession, port: Int = 65536) {
        val out = PlayOutByteBuffer(session)
        out.writeString("127.0.0.1")
        out.writeVarInt(port)
        out.writeVarInt(0)
        TransferS2CP(PlayInByteBuffer(out.toArray(), session)).handle(session)
    }

    private fun awaitPacks() {
        val drained = CountDownLatch(1)
        PackService.run { drained.countDown() }
        assertTrue(drained.await(30, SECONDS))
    }

    private fun testPack(folder: Path): Path {
        Files.writeString(folder.resolve("pack.mcmeta"), """{"pack":{"description":"Test","min_format":104,"max_format":104}}""")
        return folder
    }

    private fun activatePack(pack: Path) {
        PackService.run {
            PackService.manager.allow()
            PackService.manager.pushLocal(UUID.randomUUID(), pack)
            PackService.manager.update()
        }
        awaitPacks()
        assertEquals(PackService.manager.entries.single().activation, ActivationState.ACTIVE)
    }

    /** ui/multiplayer-realms 7.2: the next session inherits the entry and cookies; only its ordinary disconnect clears the packs. */
    fun `a play transfer keeps the server pack until the new connection disconnects`() = withClient { client, gui ->
        val first = createPlaySession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        first::connection.forceSet(connection)
        first.server = ServerData("First", "127.0.0.1")
        val key = minecraft("test")
        first.cookies[key] = byteArrayOf(42)
        val pack = testPack(Files.createTempDirectory("play-transfer"))
        val created = CompletableFuture<PlaySession>()
        val kept = CompletableFuture<ActivationState?>()
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            val next = event.session
            if ((next.connection as? NetworkConnection)?.transfer == true) {
                // Fail the starter's initial precondition, before any socket or asset work.
                next.established = true
                PackService.run { kept.complete(PackService.manager.entries.singleOrNull()?.activation) }
                created.complete(next)
            }
        }
        try {
            client.connect(first, starter = {})
            connection.state = ProtocolStates.PLAY
            awaitScreen<ConnectScreen>(gui)
            activatePack(pack)
            transfer(first, port = 25566)
            val next = created.get(30, SECONDS)
            assertEquals(kept.get(30, SECONDS), ActivationState.ACTIVE)
            awaitScreen<DisconnectedScreen>(gui)
            assertTrue(first.closed)
            assertSame(next.server, first.server)
            assertEquals(next.cookies[key], byteArrayOf(42))
            assertEquals((next.connection as NetworkConnection).transferPort, 25566)
            assertEquals(screen<DisconnectedScreen>(gui)!!.titleText.message, ScreenText.tr(client.context, "connect.failed.transfer").message)
            awaitPacks()
            assertTrue(PackService.manager.entries.isEmpty())
            assertTrue(PackService.server.packs.isEmpty())
        } finally {
            GlobalEventMaster.unregister(listener)
            client.leavePlay()
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
            pack.toFile().deleteRecursively()
        }
    }

    /** ui/multiplayer-realms 7.2, data/resource-packs 53-54: a configuration transfer unloads A's packs, even if B is already connecting. */
    fun `a configuration transfer unloading packs cannot recover against the next connection`() = withClient { client, gui ->
        awaitPacks()
        val first = createPlaySession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        first::connection.forceSet(connection)
        first.server = ServerData("First", "127.0.0.1")
        val next = PlaySession(NetworkConnection(connection.address, native = true, transfer = true), first.account, first.version, first.profiles)
        val root = Files.createTempDirectory("transfer-packs")
        val previous = PackService.folder
        val selected = PackService.repository.selectedIds
        val options = (PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(PackService) as ResourcesProfile).assets
        val choices = options.selectedPacks.toList()
        val incompatible = options.incompatiblePacks.toList()
        val unloading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val block: () -> Unit = {
            unloading.countDown()
            check(resume.await(30, SECONDS))
        }
        try {
            val pack = testPack(Files.createDirectory(root.resolve("Choice")))
            PackService.folder = root
            PackService.refresh()
            PackService.repository.select(listOf("file/Choice"))
            options.selectedPacks += "file/Choice"
            client.connect(first, starter = {})
            connection.state = ProtocolStates.CONFIGURATION
            awaitScreen<ConnectScreen>(gui)
            activatePack(pack)
            PackService.reloadListeners.add(0, block)
            transfer(first)
            assertTrue(unloading.await(30, SECONDS))
            awaitScreen<DisconnectedScreen>(gui)
            client.connect(next, starter = {})
            awaitScreen<ConnectScreen>(gui)
            resume.countDown()
            awaitPacks()
            assertNull(next.languageOrNull)
            assertTrue(PackService.server.packs.isEmpty())
            assertTrue(PackService.manager.entries.isEmpty())
            assertTrue("file/Choice" in options.selectedPacks, "Unloading the old server pack reset the user's selection")
            assertTrue("file/Choice" in PackService.repository.selectedIds)
            assertSame(client.session, next)
            assertSame(screen<ConnectScreen>(gui)?.session, next)
            assertFalse(next.closed)
        } finally {
            resume.countDown()
            PackService.reloadListeners -= block
            client.leavePlay()
            awaitPacks()
            PackService.folder = previous
            PackService.refresh()
            PackService.repository.select(selected)
            options.selectedPacks.clear()
            options.selectedPacks.addAll(choices)
            options.incompatiblePacks.clear()
            options.incompatiblePacks.addAll(incompatible)
            root.toFile().deleteRecursively()
        }
    }

    /** data/resource-packs 41: a recovery abort belongs to the connection whose packs are bound. */
    fun `a pack abort cannot cancel a new supplier but still leaves the bound connection`() = withClient { client, gui ->
        val first = createPlaySession()
        val next = createPlaySession()
        client.connect(first, starter = {})
        awaitPacks()
        val resume = CountDownLatch(1)
        PackService.run {
            check(resume.await(30, SECONDS))
            PackService.abort()
        }
        try {
            client.leavePlay()
            client.connect({
                resume.countDown()
                awaitPacks()
                next
            }, starter = {})
            assertSame(client.session, next)
            awaitScreen<ConnectScreen>(gui)
            PackService.run { PackService.abort() }
            awaitPacks()
            assertTrue(next.closed)
            assertNull(client.session)
            assertEquals(client.state, ClientStates.TITLE)
            assertNotNull(screen<TitleScreen>(gui))
        } finally {
            resume.countDown()
        }
    }

    fun `terminal state during the final attach cannot start play`() = endAtCommit { session, _ -> session.state = PlaySessionStates.KICKED }

    fun `an error during the final attach cannot start play`() = endAtCommit { session, _ -> session.error = ConnectException("first") }

    fun `inactive connection during the final attach cannot start play`() = endAtCommit { _, connection -> connection.state = null }

    fun `transfer during the final attach cannot start play`() = endAtCommit { session, _ -> transfer(session) }

    /** The terminal notification precedes the last part of the render task, but the teardown worker cannot finish yet. */
    private fun endAtCommit(end: (PlaySession, NetworkConnection) -> Unit) = withClient { client, gui ->
        val session = createPlaySession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        session::connection.forceSet(connection)
        session.server = ServerData("First", "127.0.0.1")
        val played = AtomicBoolean()
        client.whenPlaying(session) { played.set(true) }
        client.connect(session, starter = {})
        connection.state = ProtocolStates.PLAY
        awaitScreen<ConnectScreen>(gui)
        val timings = client.context.joinTimings!!
        val paused = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val after = CompletableFuture<ClientStates>()
        (client.context.system as DummyRenderSystem).shader.onRemember = {
            client.context.queue += { after.complete(client.state) }
            paused.countDown()
            check(resume.await(30, SECONDS))
        }
        try {
            session.state = PlaySessionStates.PLAYING
            assertTrue(paused.await(30, SECONDS))
            end(session, connection)
        } finally {
            resume.countDown()
        }
        val state = after.get(30, SECONDS)
        // This synthetic session has no transport to follow inactive with the terminal state.
        if (!connection.active) session.state = PlaySessionStates.DISCONNECTED
        awaitScreen<DisconnectedScreen>(gui)
        val outcomes = listOf(state == ClientStates.PLAYING, timings.ready, played.get())
        assertEquals(outcomes, listOf(false, false, false), "PLAYING, ready, onPlay: $outcomes")
        assertNull(client.context.joinTimings)
        assertNull(client.context.session)
    }

    fun `disconnect while attaching leaves a worker for a nested render load`() = withClient { client, gui ->
        val session = createPlaySession()
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val paused = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val release = CountDownLatch(1)
        val result = CompletableFuture<Boolean>()
        (client.context.system as DummyRenderSystem).shader.onRemember = {
            paused.countDown()
            check(resume.await(30, SECONDS))
            val loaded = CountDownLatch(1)
            DefaultThreadPool += ThreadPoolRunnable(ThreadPool.Priorities.LOW, forcePool = true) { loaded.countDown() }
            result.complete(loaded.await(5, SECONDS))
        }
        try {
            session.state = PlaySessionStates.PLAYING
            assertTrue(paused.await(30, SECONDS))
            // Leave exactly two pool slots, including any worker already waiting for this render task.
            val busy = CountDownLatch((DefaultThreadPool.threadCount - 2).coerceAtLeast(0))
            repeat(busy.count.toInt()) {
                DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
                    busy.countDown()
                    release.await(30, SECONDS)
                }
            }
            assertTrue(busy.await(30, SECONDS))
            session.state = PlaySessionStates.DISCONNECTED
            resume.countDown()
            assertTrue(result.get(30, SECONDS), "The renderer could not run a nested load with two workers")
        } finally {
            release.countDown()
            resume.countDown()
            awaitScreen<DisconnectedScreen>(gui)
        }
    }

    fun `public enterPlay during preparation cannot start a second attach on the renderer`() = withClient { client, _ ->
        val session = createPlaySession()
        val duplicate = CompletableFuture<Unit>()
        client.rendering.runOnRenderThread {
            client.context.renderer.register(object : Renderer {
                override val context = client.context
                override val framebuffer = null

                override fun init(latch: AbstractLatch) {
                    runCatching { client.enterPlay(session) }.fold(duplicate::complete, duplicate::completeExceptionally)
                }
            })
        }
        CompletableFuture.runAsync { client.enterPlay(session) }.get(30, SECONDS)
        duplicate.get(30, SECONDS)
        assertSame(client.context.session, session)
        assertEquals(client.state, ClientStates.PLAYING)
    }

    fun `public enterPlay for a replacement during termination waits for the old renderer to detach`() = withClient { client, gui ->
        val first = createPlaySession()
        val next = createPlaySession()
        client.enterPlay(first)
        val terminating = CountDownLatch(1)
        val resume = CountDownLatch(1)
        first::state.observe(this) {
            if (it == PlaySessionStates.DISCONNECTED) {
                terminating.countDown()
                check(resume.await(30, SECONDS))
            }
        }
        val leaving = CompletableFuture.runAsync { client.leavePlay() }
        val played = CompletableFuture<PlaySession?>()
        try {
            assertTrue(terminating.await(30, SECONDS))
            assertNull(client.session)
            assertSame(client.context.session, first)
            client.whenPlaying(next) { played.complete(client.context.session) }
            client.connect(next, starter = {})
            awaitScreen<ConnectScreen>(gui)
            val entered = CompletableFuture.runAsync {
                client.rendering.runOnRenderThread { client.enterPlay(next) }
            }
            entered.get(5, SECONDS)
            assertFalse(played.isDone)
        } finally {
            resume.countDown()
            leaving.get(30, SECONDS)
        }
        assertSame(played.get(30, SECONDS), next)
        assertSame(client.session, next)
        assertEquals(client.state, ClientStates.PLAYING)
    }

    /** A render-thread cancellation calls the same release path. Park the render queue separately so a failure can unwind. */
    fun `cancelling a connection need not wait for an environment queued on the renderer`() = withClient { client, gui ->
        client.connect(createPlaySession(), starter = {})
        awaitScreen<ConnectScreen>(gui)
        awaitFrames(client.context, 2)
        val replacement = ClientAssets.createIntegrated(client.profiles)
        val paused = CountDownLatch(1)
        val resume = CountDownLatch(1)
        client.context.queue += {
            paused.countDown()
            check(resume.await(30, SECONDS))
        }
        assertTrue(paused.await(30, SECONDS))
        val applying = CompletableFuture.runAsync { client.applyEnvironment(replacement) }
        try {
            val timeout = TimeSource.Monotonic.markNow() + 10.seconds
            while (client.context.queue.size == 0) {
                check(!timeout.hasPassedNow())
                Thread.sleep(10)
            }
            CompletableFuture.runAsync { client.leavePlay(title = false) }.get(5, SECONDS)
            assertEquals(client.state, ClientStates.TITLE)
        } finally {
            resume.countDown()
            applying.get(30, SECONDS)
        }
        assertSame(client.environment, replacement)
    }

    /** ui/screens 29: buttons belong to the disconnect that supplied them, including LibreBlock's Reconnect. */
    fun `old retry and Back buttons cannot replace a new connection`() = withClient { client, gui ->
        val calls = AtomicInteger()
        client.connect({ calls.incrementAndGet(); throw ConnectException("first") })
        awaitScreen<DisconnectedScreen>(gui)
        val first = screen<DisconnectedScreen>(gui)!!
        val next = createPlaySession()
        client.connect(next, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val retry = runCatching { menuButtonElements(first).first().submit() }
        first.back.submit()
        assertSame(client.session, next)
        assertFalse(next.closed)
        retry.getOrThrow()
        assertEquals(calls.get(), 1)
        assertSame(screen<ConnectScreen>(gui)?.session, next)
    }

    fun `an old retry cannot replace a more recent disconnect`() = withClient { client, gui ->
        val calls = AtomicInteger()
        client.connect({ calls.incrementAndGet(); throw ConnectException("first") })
        awaitScreen<DisconnectedScreen>(gui)
        val retry = menuButtonElements(screen<DisconnectedScreen>(gui)!!).first()
        client.connect({ throw ConnectException("second") })
        awaitFrames(client.context, 2)
        val second = screen<DisconnectedScreen>(gui)!!
        retry.submit()
        awaitFrames(client.context, 2)
        assertEquals(calls.get(), 1)
        assertSame(screen<DisconnectedScreen>(gui), second)
        assertEquals(second.reasonText.message, "second")
    }

    fun `a supplier failing after another join cannot disconnect it`() = withClient { client, gui ->
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val next = createPlaySession()
        val failure = CompletableFuture.runAsync {
            client.connect({
                started.countDown()
                check(resume.await(30, SECONDS))
                throw ConnectException("stale")
            }, quickPlay = true)
        }
        try {
            assertTrue(started.await(30, SECONDS))
            client.connect(next, starter = {})
            awaitScreen<ConnectScreen>(gui)
        } finally {
            resume.countDown()
        }
        failure.get(30, SECONDS)
        awaitFrames(client.context, 2)
        assertSame(client.session, next)
        assertEquals(client.state, ClientStates.CONNECTING)
        assertSame(screen<ConnectScreen>(gui)?.session, next)
        next.state = PlaySessionStates.DISCONNECTED
        awaitScreen<DisconnectedScreen>(gui)
        assertEquals(screen<DisconnectedScreen>(gui)!!.titleText.message, "Couldn't connect to the server.")
    }

    fun `finishing an old error cannot open a second disconnect screen`() = withClient { client, gui ->
        val formatting = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val failure = object : ConnectException() {
            override val message: String
                get() {
                    formatting.countDown()
                    check(resume.await(30, SECONDS))
                    return "first"
                }
        }
        val older = CompletableFuture.runAsync { client.connect({ throw failure }) }
        val second: DisconnectedScreen
        try {
            assertTrue(formatting.await(30, SECONDS))
            client.connect({ throw ConnectException("second") })
            awaitScreen<DisconnectedScreen>(gui)
            second = screen<DisconnectedScreen>(gui)!!
            assertEquals(second.reasonText.message, "second")
        } finally {
            resume.countDown()
        }
        older.get(30, SECONDS)
        awaitFrames(client.context, 2)
        assertSame(screen<DisconnectedScreen>(gui), second)
    }

    /** A real PlaySession publishes ERROR inside the error observer, before the client's error observer runs. */
    fun `late error and protocol observers cannot change the next disconnect`() = withClient { client, gui ->
        val next = createPlaySession()
        val address = ServerAddress("127.0.0.1")
        val first = PlaySession(NetworkConnection(address, native = true), next.account, next.version, next.profiles)
        // Drive the client's network observers without starting the session's handshake or opening a socket.
        val connection = NetworkConnection(address, native = true)
        first::connection.forceSet(connection)
        val paused = CountDownLatch(1)
        val resume = CountDownLatch(1)
        first::error.observe(this) {
            paused.countDown()
            check(resume.await(30, SECONDS))
        }
        client.connect(first, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val error = CompletableFuture.runAsync { first.error = ConnectException("first") }
        try {
            assertTrue(paused.await(30, SECONDS))
            awaitScreen<DisconnectedScreen>(gui)
            assertEquals(screen<DisconnectedScreen>(gui)!!.reasonText.message, "first")
            client.connect(next, starter = {}, quickPlay = true)
            awaitScreen<ConnectScreen>(gui)
            connection.state = ProtocolStates.CONFIGURATION
        } finally {
            resume.countDown()
        }
        error.get(30, SECONDS)
        awaitFrames(client.context, 2)
        assertSame(screen<ConnectScreen>(gui)?.session, next)
        next.state = PlaySessionStates.DISCONNECTED
        awaitScreen<DisconnectedScreen>(gui)
        val disconnected = screen<DisconnectedScreen>(gui)!!
        assertEquals(disconnected.reasonText.message, "You were disconnected")
        assertEquals(disconnected.titleText.message, ScreenText.tr(client.context, "quickplay.error.title").message)
    }

    /** ui/multiplayer-realms 7.7: reporting may outlive a connection, but its bug link and report directory must not. */
    fun `a report finishing after cancellation cannot supply buttons to the next disconnect`() = withClient { client, gui ->
        val first = createPlaySession()
        val next = createPlaySession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        first::connection.forceSet(connection)
        val writing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        first.serverLinks = listOf(ServerLink(ServerLinksS2CP.Label.BuiltIn(0), URI("https://bugs.example")))
        first.reportDetails = object : AbstractMap<String, String>() {
            override val entries: Set<Map.Entry<String, String>>
                get() {
                    writing.countDown()
                    check(resume.await(30, SECONDS))
                    return emptySet()
                }
        }
        client.connect(first, starter = {})
        connection.state = ProtocolStates.CONFIGURATION
        awaitScreen<ConnectScreen>(gui)
        val report = CompletableFuture.runAsync { first.error = PacketHandleException(IllegalStateException("first")) }
        try {
            assertTrue(writing.await(30, SECONDS))
            screen<ConnectScreen>(gui)!!.cancel()
            client.connect(next, starter = {})
        } finally {
            resume.countDown()
        }
        report.get(30, SECONDS)
        next.state = PlaySessionStates.DISCONNECTED
        awaitScreen<DisconnectedScreen>(gui)
        val disconnected = screen<DisconnectedScreen>(gui)!!
        assertNull(disconnected.report)
        assertNull(disconnected.openReports)
        assertEquals(disconnected.reasonText.message, "You were disconnected")
    }

    /** A frame only accounts for the join it drew, even on the timeout path. */
    fun `a draw cannot expire a join installed after it`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val expired = JoinTimings(System.nanoTime() - 121.seconds.inWholeNanoseconds)
            val nextDraw = CompletableFuture<JoinTimings?>()
            client.rendering.runOnRenderThread {
                client.context.joinTimings = JoinTimings()
                client.context.renderer.register(object : Renderer {
                    override val context = client.context
                    override val framebuffer = null
                    private var draws = 0

                    override fun postDraw() {
                        when (++draws) {
                            1 -> context.joinTimings = expired
                            2 -> nextDraw.complete(context.joinTimings)
                        }
                    }
                })
            }
            assertSame(nextDraw.get(30, SECONDS), expired)
            awaitFrames(client.context, 2)
            assertNull(client.context.joinTimings)
        } finally {
            client.stop()
        }
    }


    /** Releasing an old join must never terminate or clear a newer owner of the same session. */
    fun `an old release cannot terminate a replacement owner of the same session`() = withClient { client, gui ->
        val session = createPlaySession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        session::connection.forceSet(connection)
        connection.state = ProtocolStates.PLAY
        session.state = PlaySessionStates.PLAYING
        client.connect(session, starter = {})
        awaitState(client, ClientStates.PLAYING)
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val firing = CountDownLatch(1)
        val block = session.events.listen<KickEvent> {
            blocked.countDown()
            check(resume.await(30, SECONDS))
        }
        val fire = CompletableFuture.runAsync {
            firing.countDown()
            session.events.fire(KickEvent(session, ChatComponent.EMPTY))
        }
        assertTrue(blocked.await(30, SECONDS))
        val leaving = CompletableFuture.runAsync { client.leavePlay() }
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (client.session != null) {
            check(!timeout.hasPassedNow()) { "leavePlay did not withdraw the old owner" }
            Thread.sleep(5)
        }
        try {
            client.enterPlay(session)
        } finally {
            resume.countDown()
        }
        fire.get(30, SECONDS)
        leaving.get(30, SECONDS)
        awaitState(client, ClientStates.PLAYING)
        awaitFrames(client.context, 2)
        assertEquals(client.state, ClientStates.PLAYING)
        assertSame(client.session, session)
        assertSame(client.context.session, session)
        assertTrue(!session.closed)
        // The replacement must not retain the old blocking listener either.
        session.events.unregister(block)
    }

    fun `public enterPlay cannot reattach a closed kicked or errored session`() = withClient { client, _ ->
        for (terminal in listOf(PlaySessionStates.KICKED, PlaySessionStates.ERROR)) {
            val session = createPlaySession()
            session.terminate()
            if (terminal == PlaySessionStates.ERROR) session.error = ConnectException("ended")
            session.state = terminal
            if (terminal == PlaySessionStates.KICKED) {
                // A released kick keeps its terminal state instead of being normalized to DISCONNECTED.
                assertEquals(session.closed, true)
                assertEquals(session.error, null)
                assertEquals(session.state, PlaySessionStates.KICKED)
            }
            val played = AtomicBoolean()
            client.whenPlaying(session) { played.set(true) }
            client.enterPlay(session)
            awaitFrames(client.context, 2)
            assertEquals(client.state != ClientStates.PLAYING, true)
            assertEquals(played.get(), false)
            assertNull(client.context.session)
            assertNull(client.session)
        }
    }

    /** Terminal state changing during the locked commit check must roll back state, timings and onPlay. */
    fun `a terminal transition inside the final commit check cannot publish play`() = withClient { client, _ ->
        val session = createPlaySession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        session::connection.forceSet(connection)
        session.server = ServerData("First", "127.0.0.1")
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val delegate = object : DataObserver<PlaySessionStates>(PlaySessionStates.LOADING) {
            @Volatile
            var armed = false
            @Volatile
            var first = true
            override fun getValue(thisRef: Any, property: kotlin.reflect.KProperty<*>): PlaySessionStates {
                val value = super.getValue(thisRef, property)
                if (first && armed) {
                    first = false
                    entered.countDown()
                    check(resume.await(30, SECONDS))
                    return value
                }
                return super.getValue(thisRef, property)
            }
        }
        PlaySession::state.field.set(session, delegate)
        val played = AtomicBoolean()
        client.whenPlaying(session) { played.set(true) }
        client.connect(session, starter = {})
        connection.state = ProtocolStates.PLAY
        delegate.armed = true
        session.state = PlaySessionStates.PLAYING
        assertTrue(entered.await(30, SECONDS))
        val timings = client.context.joinTimings!!
        val mutating = CompletableFuture.runAsync {
            session.closed // keep terminal ordering explicit
            session.terminate()
            session.state = PlaySessionStates.KICKED
        }
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (delegate.get() == PlaySessionStates.PLAYING || delegate.get() == PlaySessionStates.LOADING) {
            check(!timeout.hasPassedNow()) { "terminal state was not published" }
            Thread.sleep(5)
        }
        resume.countDown()
        mutating.get(30, SECONDS)
        awaitFrames(client.context, 2)
        assertEquals(client.state != ClientStates.PLAYING, true)
        assertEquals(timings.ready, false)
        assertEquals(played.get(), false)
    }

    /** A connect blocked while installing its kick listener is cancelled by leavePlay and leaves no session handler. */
    fun `leaving during connect listener setup leaves no handler on the cancelled session`() = withClient { client, gui ->
        val session = createPlaySession()
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val block = session.events.listen<KickEvent> {
            blocked.countDown()
            check(resume.await(30, SECONDS))
        }
        val fire = CompletableFuture.runAsync { session.events.fire(KickEvent(session, ChatComponent.EMPTY)) }
        assertTrue(blocked.await(30, SECONDS))
        val listeners = session.events.toList().size
        val connectThread = AtomicReference<Thread>()
        val connecting = CompletableFuture.runAsync {
            connectThread.set(Thread.currentThread())
            client.connect(session, starter = {})
        }
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (true) {
            val thread = connectThread.get()
            if (thread != null && !connecting.isDone && thread.state != Thread.State.RUNNABLE) break
            check(!timeout.hasPassedNow()) { "connect was not waiting for the event lock" }
            Thread.sleep(5)
        }
        // The connect thread must be parked on the event invoker lock; leavePlay must still complete.
        client.leavePlay()
        assertEquals(client.state, ClientStates.TITLE)
        assertNull(client.session)
        resume.countDown()
        fire.get(30, SECONDS)
        connecting.get(30, SECONDS)
        awaitFrames(client.context, 2)
        assertEquals(client.state, ClientStates.TITLE)
        assertNotNull(screen<TitleScreen>(gui))
        assertNull(session.transferHandler)
        assertEquals(session.events.toList().size, listeners)
        session.events.unregister(block)
    }

    /** stop drains an attach worker and its rollback even while the renderer is blocked in preparePlay. */
    fun `stop cleans a preparing session while rendering is blocked`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val session = createPlaySession()
            client.rendering.runOnRenderThread {
                context.renderer.register(object : Renderer {
                    override val context = client.context
                    override val framebuffer = null

                    override fun init(latch: AbstractLatch) {
                        entered.countDown()
                        check(resume.await(30, SECONDS))
                    }
                })
            }
            client.connect(session, starter = {})
            awaitScreen<ConnectScreen>(gui)
            val kicks = AtomicInteger()
            context.events.listen<KickEvent> { kicks.incrementAndGet() }
            val terminated = CountDownLatch(1)
            session::state.observe(this) { if (it == PlaySessionStates.DISCONNECTED) terminated.countDown() }
            session.state = PlaySessionStates.PLAYING
            assertTrue(entered.await(30, SECONDS))
            val stopping = CompletableFuture.runAsync { client.stop() }
            assertTrue(terminated.await(30, SECONDS), "stop did not reach the session teardown")
            assertFalse(stopping.isDone, "stop did not wait for the blocked attach worker")
            resume.countDown()
            stopping.get(30, SECONDS)
            assertNull(context.preparing)
            assertNull(context.session)
            assertEquals(session.closed, true)
            session.events.fire(KickEvent(session, ChatComponent.EMPTY))
            assertEquals(kicks.get(), 0, "session event parent survived stop")
            assertEquals(session.assets.loaded, false)
        } finally {
            resume.countDown()
            if (client.state != ClientStates.QUITTING) client.stop()
        }
    }

    /** ui/screens 28: a failed attach must roll back and release the claimed session when the loop stops before its commit task. */
    fun `a loop stop before commit rolls back the claimed session`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val held = AtomicReference<AbstractLatch>()
        val entered = CountDownLatch(1)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            client.rendering.runOnRenderThread {
                context.renderer.register(object : Renderer {
                    override val context = client.context
                    override val framebuffer = null

                    override fun init(latch: AbstractLatch) {
                        latch.inc()
                        held.set(latch)
                        entered.countDown()
                    }
                })
            }
            val session = createPlaySession()
            client.connect(session, starter = {})
            awaitState(client, ClientStates.CONNECTING)
            session.state = PlaySessionStates.PLAYING
            assertTrue(entered.await(30, SECONDS))
            val latch = held.get()!!
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            // preparePlay's final wait decrements its initial count; only this test's hold is left.
            while (latch.count != 1) {
                check(!timeout.hasPassedNow()) { "preparePlay did not reach its final wait" }
                Thread.sleep(5)
            }
            // The loop stops while the attach thread is paused before the commit task.
            client.rendering.stop()
            latch.dec()
            val failed = TimeSource.Monotonic.markNow() + 30.seconds
            while (client.state != ClientStates.DISCONNECTED) {
                check(!failed.hasPassedNow()) { "stopped render loop did not fail the attach, state=${client.state}" }
                Thread.sleep(5)
            }
            assertNull(context.preparing, "failed commit left the preparing session behind")
            assertNull(context.session)
            session.releaseAssets()
            assertFalse(session.assets.loaded, "failed commit did not release the claimed session assets")
        } finally {
            held.get()?.let { runCatching { it.dec() } }
            if (client.state != ClientStates.QUITTING) client.stop()
        }
    }

    /** data/resource-packs 40-42: stop fences pack ownership before blocking on the renderer, so an old reload cannot apply or clear options. */
    fun `stop fences packs before blocking on the renderer`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val root = Files.createTempDirectory("stop-fence")
        val threaded = CountDownLatch(1)
        val resumeRender = CountDownLatch(1)
        val reloadEntered = CountDownLatch(1)
        val resumeReload = CountDownLatch(1)
        val probeApplied = AtomicInteger()
        val probe: () -> Unit = { probeApplied.incrementAndGet() }
        val failure: () -> Unit = {
            reloadEntered.countDown()
            check(resumeReload.await(30, SECONDS))
            throw IllegalStateException("old reload failed")
        }
        var stopping: CompletableFuture<Void>? = null
        var previous: Path? = null
        var selected: List<String>? = null
        var options: AssetsC? = null
        var choices: List<String>? = null
        var incompatible: List<String>? = null
        try {
            client.start(audio = false, assets = false)
            awaitPacks()
            previous = PackService.folder
            selected = PackService.repository.selectedIds
            val resources = PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(PackService) as ResourcesProfile
            options = resources.assets
            choices = options.selectedPacks.toList()
            incompatible = options.incompatiblePacks.toList()
            testPack(Files.createDirectory(root.resolve("Choice")))
            PackService.folder = root
            PackService.refresh()
            PackService.repository.select(listOf("file/Choice"))
            options.selectedPacks += "file/Choice"
            val packs = Client::class.java.getDeclaredField("packs").apply { isAccessible = true }.get(client) as ClientPacks
            val generation = ClientPacks::class.java.getDeclaredField("clientGeneration").apply { isAccessible = true }.getLong(packs)
            val binding = PackService.bindingGeneration
            val session = createPlaySession()
            val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
            session::connection.forceSet(connection)
            connection.state = ProtocolStates.PLAY
            session.state = PlaySessionStates.PLAYING
            client.connect(session, starter = {})
            awaitState(client, ClientStates.PLAYING)
            awaitPacks()
            PackService.reloadListeners.add(0, failure)
            PackService.reloadListeners.add(1, probe)
            PackService.run { PackService.reloads.reload() }
            assertTrue(reloadEntered.await(30, SECONDS))
            PackService.run { PackService.reloads.reload() }
            val reloadsDrained = CountDownLatch(1)
            PackService.run { reloadsDrained.countDown() }
            client.context.queue += {
                threaded.countDown()
                check(resumeRender.await(30, SECONDS))
            }
            assertTrue(threaded.await(30, SECONDS))
            val threadRef = AtomicReference<Thread>()
            val future = CompletableFuture.runAsync {
                threadRef.set(Thread.currentThread())
                client.stop()
            }
            stopping = future
            val fenceTimeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (PackService.isCurrentClient(packs, generation) || PackService.bindingGeneration == binding) {
                check(!fenceTimeout.hasPassedNow()) { "stop did not fence packs before blocking" }
                Thread.sleep(5)
            }
            val blockTimeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (true) {
                val thread = threadRef.get()
                if (thread != null && !future.isDone && thread.state != Thread.State.RUNNABLE) break
                check(!blockTimeout.hasPassedNow()) { "stop did not block on the renderer" }
                Thread.sleep(5)
            }
            assertSame(client.context.session, session)
            resumeReload.countDown()
            assertTrue(reloadsDrained.await(30, SECONDS), "fenced reloads did not finish")
            assertEquals(probeApplied.get(), 0, "fenced reload applied its listener")
            assertTrue(options.selectedPacks.contains("file/Choice"), "fenced reload cleared the user's pack options")
            assertFalse(future.isDone, "stop finished before the renderer was released")
        } finally {
            resumeReload.countDown()
            resumeRender.countDown()
            PackService.reloadListeners.remove(failure)
            PackService.reloadListeners.remove(probe)
            runCatching { stopping?.get(30, SECONDS) }
            if (client.state != ClientStates.QUITTING) client.stop()
            previous?.let { PackService.folder = it }
            selected?.let { PackService.repository.select(it) }
            options?.let {
                it.selectedPacks.clear()
                it.selectedPacks.addAll(choices!!)
                it.incompatiblePacks.clear()
                it.incompatiblePacks.addAll(incompatible!!)
            }
            if (previous != null) PackService.refresh()
            root.toFile().deleteRecursively()
        }
    }


    /** A real kick terminates, then the release normalizes the session; public enterPlay must still reject it. */
    fun `public enterPlay cannot reattach a session released after kick`() = withClient { client, gui ->
        val session = createPlaySession().apply { server = ServerData("First", "127.0.0.1") }
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        session::connection.forceSet(connection)
        connection.state = ProtocolStates.PLAY
        session.state = PlaySessionStates.PLAYING
        client.connect(session, starter = {})
        awaitState(client, ClientStates.PLAYING)
        val played = AtomicBoolean()
        client.whenPlaying(session) { played.set(true) }
        val sessionTasks = Client::class.java.getDeclaredField("sessionTasks").apply { isAccessible = true }.get(client) as java.util.concurrent.ExecutorService
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        sessionTasks.execute {
            blocked.countDown()
            check(resume.await(30, SECONDS))
        }
        assertTrue(blocked.await(30, SECONDS))
        try {
            session.events.fire(KickEvent(session, ChatComponent.of("Kicked")))
            session.terminate()
            session.state = PlaySessionStates.KICKED
        } finally {
            resume.countDown()
        }
        awaitState(client, ClientStates.DISCONNECTED)
        awaitScreen<DisconnectedScreen>(gui)
        assertNull(client.session)
        client.enterPlay(session)
        awaitFrames(client.context, 2)
        assertEquals(client.state != ClientStates.PLAYING, true)
        assertEquals(played.get(), false)
        assertNull(client.context.session)
        assertNull(client.session)
    }

    /** The playing callback must not hold the client commit lock while it runs. */
    fun `a playing callback runs outside the client commit lock`() = withClient { client, _ ->
        val session = createPlaySession()
        client.connect(session, starter = {})
        val otherThreadResult = CompletableFuture<Boolean>()
        client.whenPlaying(session) {
            val other = CompletableFuture.runAsync { client.whenPlaying(session) {} }
            otherThreadResult.complete(runCatching {
                other.get(5, SECONDS)
                true
            }.getOrDefault(false))
        }
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        assertTrue(otherThreadResult.get(30, SECONDS))
    }

    /** Teardown must fence reloads, listeners and client tokens before it can block on closing screens. */
    fun `uninstalling a client fences packs before it blocks on the renderer`() = withClient { client, _ ->
        awaitPacks()
        val packs = Client::class.java.getDeclaredField("packs").apply { isAccessible = true }.get(client) as ClientPacks
        val generation = ClientPacks::class.java.getDeclaredField("clientGeneration").apply { isAccessible = true }.getLong(packs)
        val oldListeners = PackService.reloadListeners.toList()
        val binding = PackService.bindingGeneration
        val threaded = CountDownLatch(1)
        val resume = CountDownLatch(1)
        client.context.queue += {
            threaded.countDown()
            check(resume.await(30, SECONDS))
        }
        assertTrue(threaded.await(30, SECONDS))
        val threadRef = AtomicReference<Thread>()
        val uninstalling = CompletableFuture.runAsync {
            threadRef.set(Thread.currentThread())
            packs.uninstall()
        }
        try {
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (true) {
                val thread = threadRef.get()
                if (thread != null && !uninstalling.isDone && thread.state != Thread.State.RUNNABLE) break
                check(!timeout.hasPassedNow()) { "uninstall did not block on the renderer" }
                Thread.sleep(5)
            }
            assertSame(PackService.ui, PackService.NOOP_UI)
            assertFalse(PackService.isCurrentClient(packs, generation))
            assertTrue(PackService.bindingGeneration > binding)
            val listeners = PackService.reloadListeners.toList()
            assertTrue(oldListeners.any { candidate -> listeners.none { it === candidate } }, "old reload listener was not removed before blocking")
        } finally {
            resume.countDown()
        }
        uninstalling.get(30, SECONDS)
    }

    /** A reload queued by an old client must not run under the next client's token after a switch. */
    fun `a queued old reload cannot act for a client installed after a switch`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val first = Client(createProfiles())
        val second = Client(createProfiles())
        val threaded = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val applied = AtomicInteger()
        val listener: () -> Unit = { applied.incrementAndGet() }
        try {
            first.start(audio = false, assets = false)
            PackService.run {
                threaded.countDown()
                check(resume.await(30, SECONDS))
            }
            assertTrue(threaded.await(30, SECONDS))
            PackService.run { PackService.reloads.reload() }
            first.stop()
            second.start(audio = false, assets = false)
            PackService.reloadListeners += listener
            resume.countDown()
            awaitPacks()
            assertEquals(applied.get(), 0)
            second.stop()
        } finally {
            resume.countDown()
            PackService.reloadListeners -= listener
            if (first.state != ClientStates.QUITTING) first.stop()
            if (second.state != ClientStates.QUITTING) second.stop()
        }
    }

    private fun resourcePackPacket(session: PlaySession, id: UUID, url: String = "https://example.invalid/p.zip", required: Boolean = false): ResourcepackS2CP {
        val out = PlayOutByteBuffer(session)
        out.writeUUID(id)
        out.writeString(url)
        out.writeString("")
        out.writeBoolean(required)
        out.writeOptional<Any>(null) {}
        return ResourcepackS2CP(PlayInByteBuffer(out.toArray(), session))
    }

    private fun removeResourcePackPacket(session: PlaySession, id: UUID?): RemoveResourcepackS2CP {
        val out = PlayOutByteBuffer(session)
        out.writeOptional(id) { out.writeUUID(it) }
        return RemoveResourcepackS2CP(PlayInByteBuffer(out.toArray(), session))
    }

    private fun packToasts(gui: GUIRenderer): List<Any> {
        val result = AtomicReference<List<Any>>()
        check(gui.context.rendering.runOnRenderThread {
            val field = GUIRenderer::class.java.getDeclaredField("menuToasts").apply { isAccessible = true }
            val layout = (field.get(gui) as? LayoutedGUIElement<*>)?.layout as? ToastsElement
            if (layout == null) {
                result.set(emptyList())
                return@runOnRenderThread
            }
            val visibleField = ToastsElement::class.java.getDeclaredField("visible").apply { isAccessible = true }
            val queueField = ToastsElement::class.java.getDeclaredField("queue").apply { isAccessible = true }
            val list = ArrayList<Any>()
            for (entry in visibleField.get(layout) as List<*>) {
                val toastField = entry!!::class.java.getDeclaredField("toast").apply { isAccessible = true }
                list += toastField.get(entry)!!
            }
            for (toast in queueField.get(layout) as List<*>) if (toast != null) list += toast
            result.set(list)
        })
        return result.get()
    }

    private fun toastDismissed(gui: GUIRenderer, toast: Any): Boolean {
        val result = AtomicReference<Boolean>()
        check(gui.context.rendering.runOnRenderThread {
            result.set(try {
                toast.javaClass.getDeclaredField("dismissed").apply { isAccessible = true }.getBoolean(toast)
            } catch (_: NoSuchFieldException) {
                false
            })
        })
        return result.get()
    }

    /** data/resource-packs 52-54: old play packet tasks must not rebind the manager or change the replacement connection. */
    fun `old resource pack packets cannot rebind or affect a new connection`() = withClient { client, gui ->
        awaitPacks()
        val pack = testPack(Files.createTempDirectory("pack-owner"))
        val promptId = UUID.randomUUID()
        val idC = UUID.randomUUID()
        try {
            val a = createPlaySession().apply { server = ServerData("A", "127.0.0.1").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.PROMPT } }
            val b = createPlaySession().apply { server = ServerData("B", "127.0.0.1").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.ENABLED } }
            PackService.run {
                PackService.bind(a)
                PackService.handler.push(promptId, "https://example.invalid/a.zip", "", false, null)
            }
            awaitPacks()
            assertNotNull(PackService.handler.prompt)
            val blocked = CountDownLatch(1)
            val resume = CountDownLatch(1)
            PackService.run {
                blocked.countDown()
                check(resume.await(30, SECONDS))
            }
            assertTrue(blocked.await(30, SECONDS))
            PackService.run { PackService.leave(a, false) }
            resourcePackPacket(a, UUID.randomUUID()).handle(a)
            PackService.run { PackService.bind(b) }
            resume.countDown()
            awaitPacks()
            assertNull(PackService.handler.prompt)

            PackService.run {
                PackService.manager.allow()
                PackService.manager.pushLocal(idC, pack)
                PackService.manager.update()
            }
            awaitPacks()
            assertEquals(PackService.manager.entries.single().activation, ActivationState.ACTIVE)
            removeResourcePackPacket(a, idC).handle(a)
            awaitPacks()
            assertEquals(PackService.manager.entries.singleOrNull { it.id == idC }?.activation, ActivationState.ACTIVE, "old removal unloaded the replacement pack")
            PackService.run { PackService.leave(b, false) }
            awaitPacks()
            awaitPacks()
            assertTrue(PackService.manager.entries.isEmpty(), "leaving the replacement session did not stick")
            assertTrue(PackService.server.packs.isEmpty())
        } finally {
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
            pack.toFile().deleteRecursively()
        }
    }

    /** data/resource-packs 53-54: the next starter waits until the old pack leave and its bind were applied. */
    fun `a blocked reload delays the replacement starter until packs are bound`() = withClient { client, gui ->
        awaitPacks()
        val first = createPlaySession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        first::connection.forceSet(connection)
        first.server = ServerData("First", "127.0.0.1")
        val next = PlaySession(NetworkConnection(connection.address, native = true, transfer = true), first.account, first.version, first.profiles)
        val root = Files.createTempDirectory("transfer-starter")
        val previous = PackService.folder
        val selected = PackService.repository.selectedIds
        val options = (PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(PackService) as ResourcesProfile).assets
        val choices = options.selectedPacks.toList()
        val incompatible = options.incompatiblePacks.toList()
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val block: () -> Unit = {
            blocked.countDown()
            check(resume.await(30, SECONDS))
        }
        val started = CountDownLatch(1)
        val serverPacksAtStart = AtomicInteger(-1)
        try {
            val pack = testPack(Files.createDirectory(root.resolve("Choice")))
            PackService.folder = root
            PackService.refresh()
            PackService.repository.select(listOf("file/Choice"))
            options.selectedPacks += "file/Choice"
            client.connect(first, starter = {})
            connection.state = ProtocolStates.CONFIGURATION
            awaitScreen<ConnectScreen>(gui)
            activatePack(pack)
            PackService.reloadListeners.add(0, block)
            PackService.run { PackService.reloads.reload() }
            assertTrue(blocked.await(30, SECONDS))
            transfer(first)
            awaitScreen<DisconnectedScreen>(gui)
            val beforeLeave = AtomicBoolean()
            client.connect(next, starter = {
                serverPacksAtStart.set(PackService.server.packs.size)
                if (PackService.manager.entries.isNotEmpty() || PackService.server.packs.isNotEmpty()) beforeLeave.set(true)
                started.countDown()
            })
            PackService.reloadListeners.remove(block)
            resume.countDown()
            awaitPacks()
            assertTrue(started.await(30, SECONDS))
            assertFalse(beforeLeave.get(), "the replacement starter ran before the old pack leave completed")
            assertEquals(serverPacksAtStart.get(), 0)
            assertSame(client.session, next)
            assertFalse(next.closed)
            assertTrue(PackService.repository.selectedIds.none { it.startsWith("server/") })
        } finally {
            resume.countDown()
            PackService.reloadListeners.remove(block)
            client.leavePlay()
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
            PackService.folder = previous
            PackService.refresh()
            PackService.repository.select(selected)
            options.selectedPacks.clear()
            options.selectedPacks.addAll(choices)
            options.incompatiblePacks.clear()
            options.incompatiblePacks.addAll(incompatible)
            root.toFile().deleteRecursively()
        }
    }

    /** data/resource-packs 49 to 54: a prompt and progress toast end with their connection and their callbacks are fenced. */
    fun `pack prompt and download toast do not survive leave and old progress cannot dismiss a replacement`() = withClient { client, gui ->
        awaitPacks()
        val a = createPlaySession().apply { server = ServerData("A", "127.0.0.1").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.PROMPT } }
        val b = createPlaySession().apply { server = ServerData("B", "127.0.0.1").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.PROMPT } }
        try {
            PackService.run {
                PackService.bind(a)
                PackService.handler.push(UUID.randomUUID(), "https://example.invalid/a.zip", "", false, null)
            }
            awaitPacks()
            awaitFrames(client.context, 2)
            val promptScreen = screen<ResourcePackScreen>(gui)
            assertNotNull(promptScreen)
            val oldProgress = PackService.progress()
            oldProgress.title("download.pack.title", 1, 1)
            awaitFrames(client.context, 2)
            val oldToasts = packToasts(gui)
            assertTrue(oldToasts.isNotEmpty())
            PackService.run { PackService.leave(a, false) }
            awaitPacks()
            awaitFrames(client.context, 2)
            assertNull(screen<ResourcePackScreen>(gui))
            assertTrue(oldToasts.all { toastDismissed(gui, it) }, "leaving did not dismiss the download toast")

            PackService.run { PackService.bind(b) }
            awaitPacks()
            val newProgress = PackService.progress()
            newProgress.title("download.pack.title", 1, 1)
            awaitFrames(client.context, 2)
            val newToasts = packToasts(gui).filterNot { toastDismissed(gui, it) }
            assertTrue(newToasts.isNotEmpty(), "replacement toast did not appear")
            oldProgress.title("download.pack.failed", 1, 1)
            oldProgress.hide()
            awaitFrames(client.context, 2)
            val after = packToasts(gui).filterNot { toastDismissed(gui, it) }
            assertTrue(after.isNotEmpty(), "old completion dismissed or overwrote the replacement toast")
        } finally {
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
        }
    }

    /** data/resource-packs 41: failed recovery after disconnect still returns to the title. */
    fun `failed recovery after disconnect returns to title`() = withClient { client, gui ->
        awaitPacks()
        val root = Files.createTempDirectory("recovery-title")
        val previous = PackService.folder
        val selected = PackService.repository.selectedIds
        val options = (PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(PackService) as ResourcesProfile).assets
        val choices = options.selectedPacks.toList()
        val incompatible = options.incompatiblePacks.toList()
        val failure: () -> Unit = { throw IllegalStateException("reload failed") }
        try {
            testPack(Files.createDirectory(root.resolve("Choice")))
            PackService.folder = root
            PackService.refresh()
            PackService.repository.select(listOf("file/Choice"))
            options.selectedPacks += "file/Choice"
            val session = createPlaySession()
            client.connect(session, starter = {})
            awaitScreen<ConnectScreen>(gui)
            session.state = PlaySessionStates.DISCONNECTED
            awaitScreen<DisconnectedScreen>(gui)
            assertEquals(client.state, ClientStates.DISCONNECTED)
            PackService.reloadListeners.add(0, failure)
            PackService.run { PackService.reloads.reload() }
            awaitPacks()
            awaitFrames(client.context, 2)
            assertEquals(client.state, ClientStates.TITLE)
            assertNull(client.session)
            assertNotNull(screen<TitleScreen>(gui))
        } finally {
            PackService.reloadListeners.remove(failure)
            client.leavePlay()
            awaitPacks()
            PackService.folder = previous
            PackService.refresh()
            PackService.repository.select(selected)
            options.selectedPacks.clear()
            options.selectedPacks.addAll(choices)
            options.incompatiblePacks.clear()
            options.incompatiblePacks.addAll(incompatible)
            root.toFile().deleteRecursively()
        }
    }

    /** other/gaps-9 Part 3, data/resource-packs 37: a stopped client's reload snapshot cannot restart notifications. */
    fun `a blocked reload listener cannot restart notifications after stop`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val previousLocale = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.KOREA)
        val client = Client(createProfiles())
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val block: () -> Unit = {
            blocked.countDown()
            check(resume.await(30, SECONDS))
        }
        try {
            client.start(audio = false, assets = false)
            PackService.folder = PackService.folder
            PackService.run { PackService.reloads.reload() }
            awaitPacks()
            assertTrue(client.notifications.running)
            PackService.reloadListeners.add(0, block)
            PackService.run { PackService.reloads.reload() }
            assertTrue(blocked.await(30, SECONDS))
            client.stop()
            assertFalse(client.notifications.running)
            resume.countDown()
            awaitPacks()
            assertFalse(client.notifications.running)
        } finally {
            resume.countDown()
            PackService.reloadListeners.remove(block)
            if (client.state != ClientStates.QUITTING) client.stop()
            java.util.Locale.setDefault(previousLocale)
        }
    }

    /** data/resource-packs 40 to 42: an old client's failing reload cannot abort or toast a second client. */
    fun `an old failing reload cannot abort or toast a second client`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val first = Client(createProfiles())
        val second = Client(createProfiles())
        val root = Files.createTempDirectory("two-clients")
        val previous = PackService.folder
        val selected = PackService.repository.selectedIds
        val options = (PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(PackService) as ResourcesProfile).assets
        val choices = options.selectedPacks.toList()
        val incompatible = options.incompatiblePacks.toList()
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val failure: () -> Unit = {
            blocked.countDown()
            check(resume.await(30, SECONDS))
            throw IllegalStateException("old reload failed")
        }
        try {
            testPack(Files.createDirectory(root.resolve("Choice")))
            PackService.folder = root
            PackService.refresh()
            PackService.repository.select(listOf("file/Choice"))
            options.selectedPacks += "file/Choice"
            first.start(audio = false, assets = false)
            PackService.reloadListeners.add(0, failure)
            PackService.run { PackService.reloads.reload() }
            assertTrue(blocked.await(30, SECONDS))
            first.stop()
            second.start(audio = false, assets = false)
            var aborts = 0
            var toasts = 0
            val abort = PackService.abort
            val toast = PackService.toast
            PackService.abort = { aborts++; abort() }
            PackService.toast = { title, message -> toasts++; toast(title, message) }
            resume.countDown()
            awaitPacks()
            assertEquals(aborts, 0)
            assertEquals(toasts, 0)
            assertEquals(second.state, ClientStates.TITLE)
            assertNotNull(screen<TitleScreen>(second.context.renderer[GUIRenderer]!!))
        } finally {
            resume.countDown()
            PackService.reloadListeners.remove(failure)
            if (first.state != ClientStates.QUITTING) first.stop()
            if (second.state != ClientStates.QUITTING) second.stop()
            PackService.folder = previous
            PackService.refresh()
            PackService.repository.select(selected)
            options.selectedPacks.clear()
            options.selectedPacks.addAll(choices)
            options.incompatiblePacks.clear()
            options.incompatiblePacks.addAll(incompatible)
            root.toFile().deleteRecursively()
        }
    }

    /** ui/screens 28 and ui/multiplayer-realms 7.7: a failure after configuration shows the disconnect screen. */
    fun `a failed final attach does not signal a world frame`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val session = createPlaySession()
            client.connect(session, starter = {})
            awaitScreen<ConnectScreen>(gui)
            val timings = context.joinTimings!!
            val played = AtomicBoolean()
            client.whenPlaying(session) { played.set(true) }
            val afterFailure = CompletableFuture<PlaySession?>()
            (context.system as DummyRenderSystem).shader.onRemember = {
                context.queue += { afterFailure.complete(context.session) }
                error("failed final attach")
            }
            session.state = PlaySessionStates.PLAYING
            awaitScreen<DisconnectedScreen>(gui)
            awaitFrames(context, 2)
            assertFalse(timings.ready)
            assertNull(context.session)
            assertNull(context.joinTimings)
            assertNull(client.session)
            assertEquals(client.state, ClientStates.DISCONNECTED)
            val disconnected = screen<DisconnectedScreen>(gui)!!
            assertEquals(disconnected.titleText.message, "Lost connection to the server")
            assertEquals(disconnected.reasonText.message, "failed final attach")
            assertFalse(played.get())
            assertNull(afterFailure.get(30, SECONDS), "A failed world was still published after the render task")
        } finally {
            client.stop()
        }
    }

    /** ui/multiplayer-realms 7.5: start_configuration can arrive while the renderer is still preparing the first world. */
    fun `attaching closes the connection screen beneath reconfiguration`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val session = createPlaySession()
            val connection = NetworkConnection(ServerAddress("localhost", 25565), native = true)
            session::connection.forceSet(connection)
            client.connect(session, starter = {})
            awaitScreen<ConnectScreen>(gui)
            client.rendering.runOnRenderThread {
                connection.state = ProtocolStates.PLAY
                session.state = PlaySessionStates.PLAYING
                connection.state = ProtocolStates.CONFIGURATION
                ReconfigureScreen.open(gui, session)
            }
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)
            assertSame(screen<ReconfigureScreen>(gui)?.session, session)
            connection.state = ProtocolStates.PLAY
            awaitFrames(context, 2)
            assertTrue(gui.gui.elementOrder.isEmpty())
        } finally {
            client.stop()
        }
    }

    fun `joining a server from the list connects with a fake session`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val account = OfflineAccount("Test", null)
        profiles.account.entries[account.id] = account
        profiles.account.selected = account
        val server = ServerData("Local", "127.0.0.1:25565")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            var next = createPlaySession()
            ServerConnector.connect(guiRenderer, server, starter = {}) { next }
            assertEquals(client.state, ClientStates.CONNECTING)
            awaitFrames(context, 2)
            assertSame(screen<ConnectScreen>(guiRenderer)?.session, next)

            next.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            assertSame(context.session, next)

            next.state = PlaySessionStates.DISCONNECTED
            awaitState(client, ClientStates.DISCONNECTED)
            assertNull(context.session)
            awaitFrames(context, 2)
            assertNotNull(screen<DisconnectedScreen>(guiRenderer))

            next = createPlaySession()
            client.retry()
            assertEquals(client.state, ClientStates.CONNECTING)
            awaitFrames(context, 2)
            assertSame(screen<ConnectScreen>(guiRenderer)?.session, next)
            screen<ConnectScreen>(guiRenderer)!!.cancel()
            awaitState(client, ClientStates.TITLE)
        } finally {
            client.stop()
        }
    }

    fun `a pause menu picks up the atlas while playing`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            val session = createPlaySession()
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            guiRenderer.gui.push(PauseMenu)
            awaitFrames(context, 2)
            val pause = screen<PauseMenu>(guiRenderer)
            assertNotNull(pause)
            assertTrue(menuButtonElements(pause!!).all { normalAtlas(it) == null })

            replacement = ClientAssets.createIntegrated(client.profiles)
            replacement.assets += widgetAssets()
            client.applyEnvironment(replacement)
            awaitFrames(context, 2)

            assertSame(screen<PauseMenu>(guiRenderer), pause)
            assertTrue(menuButtonElements(pause).all { normalAtlas(it) != null })
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    fun `game menu on a native multiplayer session offers disconnect`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val session = createPlaySession()
            session::connection.forceSet(NetworkConnection(ServerAddress("localhost", 25565), native = true))
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            guiRenderer.gui.push(PauseMenu)
            awaitFrames(context, 2)
            val labels = menuButtons(screen<PauseMenu>(guiRenderer)!!)

            assertTrue(labels.contains("Disconnect"))
            assertTrue(!labels.contains("Open to LAN"))
            assertTrue(!labels.contains("Save and Quit to Title"))
            assertTrue(!labels.contains("Debug options"))
            assertTrue(!labels.contains("Exit"))
        } finally {
            client.stop()
        }
    }

    fun `leaving through the game menu returns to the multiplayer screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            val session = createPlaySession()
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            client.disconnectToMultiplayer()
            awaitState(client, ClientStates.TITLE)
            awaitFrames(context, 2)

            assertNull(context.session)
            assertNotNull(screen<MultiplayerScreen>(guiRenderer))
            assertNull(screen<DisconnectedScreen>(guiRenderer))
        } finally {
            client.stop()
        }
    }

    fun `a server that fails to build shows the reason`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val account = OfflineAccount("Test", null)
        profiles.account.entries[account.id] = account
        profiles.account.selected = account
        val server = ServerData("Broken", "127.0.0.1:25565")
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            ServerConnector.connect(guiRenderer, server) { throw RuntimeException("boom") }
            assertEquals(client.state, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertEquals(disconnected!!.reasonText.message, "boom")
            assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
        } finally {
            client.stop()
        }
    }

    fun `a refused connection shows the disconnect screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            client.connect({ throw ConnectException("Connection refused") })
            assertEquals(client.state, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertEquals(disconnected!!.reasonText.message, "Connection refused")
            assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
        } finally {
            client.stop()
        }
    }

    fun `quick play titles connector failures but not login disconnects`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            client.connect({ throw ConnectException("Connection refused") }, quickPlay = true)
            awaitFrames(context, 2)
            var disconnected = screen<DisconnectedScreen>(guiRenderer)!!
            assertEquals(disconnected.titleText.message, ScreenText.tr(context, "quickplay.error.title").message)
            assertEquals(disconnected.back.textElement.chatComponent.message, ScreenText.tr(context, "gui.toTitle").message)
            client.backToTitle()

            var session = createPlaySession().apply { server = ServerData("Quick", "127.0.0.1:25565") }
            var connection = NetworkConnection(ServerAddress("127.0.0.1", 25565), native = true)
            session::connection.forceSet(connection)
            client.connect({ session }, starter = {}, quickPlay = true)
            session.error = ConnectException("Connection refused")
            session.state = PlaySessionStates.ERROR
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            assertEquals(screen<DisconnectedScreen>(guiRenderer)!!.titleText.message, ScreenText.tr(context, "quickplay.error.title").message)
            client.backToTitle()

            session = createPlaySession().apply { server = ServerData("Quick", "127.0.0.1:25565") }
            connection = NetworkConnection(ServerAddress("127.0.0.1", 25565), native = true)
            session::connection.forceSet(connection)
            client.connect({ session }, starter = {}, quickPlay = true)
            connection.state = ProtocolStates.LOGIN
            session.events.fire(KickEvent(session, ChatComponent.of("Not whitelisted")))
            session.state = PlaySessionStates.KICKED
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            disconnected = screen<DisconnectedScreen>(guiRenderer)!!
            assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
            assertEquals(disconnected.reasonText.message, "Not whitelisted")
        } finally {
            client.stop()
        }
    }

    fun `a packet error while playing saves a report and offers the bug link`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            val session = createPlaySession().apply { server = ServerData("Linked", "127.0.0.1:25565") }
            session.serverLinks = listOf(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(6), "https://site.example"), ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://bugs.example")).mapNotNull { ServerLink.of(it) }
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            session.error = PacketHandleException(IllegalStateException("bad packet"))
            session.state = PlaySessionStates.ERROR
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)!!
            assertEquals(disconnected.titleText.message, "Lost connection to the server")
            assertEquals(disconnected.reasonText.message, "A network packet error occurred")
            assertNotNull(disconnected.report)
            assertNotNull(disconnected.openReports)
            assertEquals(menuButtons(disconnected), listOf("Reconnect", ScreenText.tr(context, "gui.report_to_server").message, ScreenText.tr(context, "gui.open_report_dir").message, ScreenText.tr(context, "gui.toMenu").message))
            val reports = RunConfiguration.home.resolve("debug").toFile().listFiles()!!.filter { it.name.matches(Regex("disconnect-\\d{4}-\\d{2}-\\d{2}_\\d{2}\\.\\d{2}\\.\\d{2}-client\\.txt")) }
            assertTrue(reports.isNotEmpty())
            client.backToTitle()

            val kicked = createPlaySession().apply { server = ServerData("Linked", "127.0.0.1:25565") }
            kicked.serverLinks = session.serverLinks
            client.connect({ kicked }, starter = {})
            kicked.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            kicked.events.fire(KickEvent(kicked, ChatComponent.of("Bye")))
            kicked.state = PlaySessionStates.KICKED
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            assertEquals(menuButtons(screen<DisconnectedScreen>(guiRenderer)!!), listOf("Reconnect", ScreenText.tr(context, "gui.toMenu").message))
        } finally {
            client.stop()
        }
    }

    fun `a disconnect screen picks up the atlas after the assets load`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!

            client.connect({ throw ConnectException("Connection refused") })
            awaitScreen<DisconnectedScreen>(guiRenderer)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertTrue(menuButtonElements(disconnected!!).all { normalAtlas(it) == null })

            val element = guiRenderer.gui.elementOrder.first() as LayoutedGUIElement<*>
            val mesh = element.mesh
            assertNotNull(mesh)

            replacement = ClientAssets.createIntegrated(client.profiles)
            replacement.assets += widgetAssets()
            client.applyEnvironment(replacement)
            awaitFrames(context, 2)

            assertSame(screen<DisconnectedScreen>(guiRenderer), disconnected)
            assertTrue(menuButtonElements(disconnected).all { normalAtlas(it) != null })
            assertNotSame(element.mesh, mesh)
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    private inline fun <reified T> screen(guiRenderer: GUIRenderer): T? {
        return (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    private fun menuButtons(menu: Element): List<String> {
        return menuButtonElements(menu).map { it.textElement.chatComponent.message }
    }

    private fun menuButtonElements(menu: Element): List<AbstractButtonElement> {
        if (menu is SpecScreen) return menu.widgets.filterIsInstance<AbstractButtonElement>()
        val rows = Menu::class.java.getDeclaredField("rows").apply { isAccessible = true }.get(menu) as List<*>
        return rows.flatMap { it as List<*> }.filterIsInstance<AbstractButtonElement>()
    }

    private fun normalAtlas(button: AbstractButtonElement): Any? {
        return AbstractButtonElement::class.java.getDeclaredMethod("getNormalAtlas").apply { isAccessible = true }.invoke(button)
    }

    private fun widgetAssets(): MemoryAssetsManager {
        val assets = MemoryAssetsManager()
        val texture = ConnectFlowTest::class.java.getResourceAsStream("/tint/grass.png")!!.readBytes()
        for (name in listOf("button", "button_disabled", "button_highlighted")) {
            assets.push(minecraft("textures/gui/sprites/widget/$name.png"), texture)
        }
        return assets
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        session.state = PlaySessionStates.LOADING
        return session
    }

    /** Waits until the render queue ran every task queued before, then for [frames] more frames, so screens those tasks pushed were prepared. */
    private fun awaitFrames(context: RenderContext, frames: Int) {
        val queued = SimpleLatch(1)
        context.queue += { queued.dec() }
        queued.await(30.seconds)
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private inline fun <reified T> awaitScreen(guiRenderer: GUIRenderer) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (screen<T>(guiRenderer) == null) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for ${T::class.simpleName}" }
            Thread.sleep(20)
        }
    }

    private fun awaitState(client: Client, state: ClientStates) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (client.state != state) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $state, got ${client.state}" }
            Thread.sleep(20)
        }
    }
}
