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
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import java.net.InetAddress
import java.net.ServerSocket
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.pack.server.ActivationState
import org.libreblock.assets.pack.server.PromptState
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.client.account.AccountRefresh
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.client.resourcepack.ClientPacks
import org.libreblock.client.resourcepack.PackService
import org.libreblock.client.server.ServerConnector
import org.libreblock.client.server.ServerData
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.assets.AssetsC
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.JoinTimings
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.entities.renderer.decoration.PaintingRenderer
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.FarmSkins
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ResourcePackScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.HudSprites
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.account.MicrosoftAccountScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.events.PlayerDeathEvent
import org.libreblock.modding.event.events.session.play.PlaySessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketReadException
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.common.resourcepack.RemoveResourcepackS2CP
import org.libreblock.protocol.packets.s2c.common.resourcepack.ResourcepackS2CP
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.protocol.packets.s2c.common.TransferS2CP
import org.libreblock.protocol.packets.s2c.configuration.ReadyS2CP
import org.libreblock.protocol.packets.s2c.play.entity.player.HealthS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.test.LogCapture
import org.libreblock.terminal.cli.CLI
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.embedded.EmbeddedChannel
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.ImageIO
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.util.KUtil.startInit

@Test(groups = ["rendering"])
class ConnectFlowTest {

    fun `connecting, playing, disconnect, retry, cancel, kick and error`() = withClient { client, guiRenderer ->
        val context = client.context
        val window = context.window

        var session = createPlaySession()
        client.connect({ session }, starter = {})
        assertEquals(client.state, ClientStates.CONNECTING)
        until("the session's connecting screen") { screen<ConnectScreen>(guiRenderer)?.session === session }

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
        until("the retried session's connecting screen") { screen<ConnectScreen>(guiRenderer)?.session === session }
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
    }

    /** [result]: the state a refresh leaves; [gate]: held open until counted down. */
    private class ExpiringAccount(private val result: AccountStates, private val gate: CountDownLatch? = null) : Account("Test", null) {
        val refreshes = AtomicInteger()
        override val id = "expiring"
        override val type = libreblock("expiring_account")
        override val properties: PlayerProperties? = null
        override val uuid = UUID(0, 3)
        override val capabilities = AccountCapabilities.setOfAll()
        override fun join(serverId: String) = Unit
        override fun logout() = Unit
        override fun check(latch: AbstractLatch?) = Unit

        override fun refreshSession(): Boolean {
            refreshes.incrementAndGet()
            gate?.await(30, SECONDS)
            state = result
            return result == AccountStates.WORKING
        }
    }

    /** A join with [account] that the session join kicked for a refused token ([refused]) or the server kicked otherwise, ending on the disconnected screen. */
    private fun expiredJoin(client: Client, gui: GUIRenderer, account: Account, joins: AtomicInteger, refused: Boolean = true): DisconnectedScreen {
        val session = createPlaySession()
        PlaySession::account.field.set(session, account)
        account.state = AccountStates.EXPIRED
        client.connect({ if (joins.incrementAndGet() == 1) session else createPlaySession() }, starter = {})
        until("the session") { client.session === session }
        session.events.fire(KickEvent(session, ChatComponent.of("Kicked"), sessionExpired = refused))
        session.state = PlaySessionStates.DISCONNECTED
        awaitState(client, ClientStates.DISCONNECTED)
        awaitScreen<DisconnectedScreen>(gui)
        return screen<DisconnectedScreen>(gui)!!
    }

    fun `Sign in again reconnects after a quiet refresh`() = withClient { client, gui ->
        val account = ExpiringAccount(AccountStates.WORKING)
        val joins = AtomicInteger()
        val disconnected = expiredJoin(client, gui, account, joins)
        assertEquals(menuButtons(disconnected).take(2), listOf("Reconnect", "Sign in again"))

        disconnected.signIn!!.submit()

        until("the reconnect") { joins.get() == 2 }
        assertEquals(account.refreshes.get(), 1)
        assertEquals(account.state, AccountStates.WORKING)
        assertEquals(client.state, ClientStates.CONNECTING)
    }

    fun `Sign in again opens the sign-in screen when the quiet refresh fails`() = withClient { client, gui ->
        val account = ExpiringAccount(AccountStates.EXPIRED)
        val joins = AtomicInteger()
        val disconnected = expiredJoin(client, gui, account, joins)

        disconnected.signIn!!.submit()

        awaitScreen<MicrosoftAccountScreen>(gui)
        assertEquals(client.state, ClientStates.TITLE)
        assertEquals(account.refreshes.get(), 1)
        assertEquals(joins.get(), 1)
    }

    fun `only an expired sign-in offers Sign in again`() = withClient { client, gui ->
        val session = createPlaySession()
        client.connect({ session }, starter = {})
        session.state = PlaySessionStates.DISCONNECTED
        awaitState(client, ClientStates.DISCONNECTED)
        awaitScreen<DisconnectedScreen>(gui)

        assertNull(screen<DisconnectedScreen>(gui)!!.signIn)
    }

    /** A failed background refresh also marks the account expired; a kick from a LAN or offline-mode server still offers no Sign in again. */
    fun `an expired account kicked for another reason is not offered Sign in again`() = withClient { client, gui ->
        val account = ExpiringAccount(AccountStates.WORKING)
        val disconnected = expiredJoin(client, gui, account, AtomicInteger(), refused = false)

        assertNull(disconnected.signIn)
        assertEquals(account.refreshes.get(), 0)
    }

    fun `Sign in again keeps the account and the screen when the account service is unreachable`() = withClient { client, gui ->
        val account = ExpiringAccount(AccountStates.OFFLINE)
        val joins = AtomicInteger()
        val disconnected = expiredJoin(client, gui, account, joins)

        disconnected.signIn!!.submit()

        until("the offline toast") { "Could not reach the account service" in systemToasts(gui) }
        assertEquals(account.refreshes.get(), 1)
        assertEquals(account.state, AccountStates.OFFLINE)
        assertEquals(client.state, ClientStates.DISCONNECTED)
        assertSame(screen<DisconnectedScreen>(gui), disconnected)
        assertNull(screen<MicrosoftAccountScreen>(gui))
        assertEquals(joins.get(), 1)
    }

    fun `Sign in again while a refresh runs says so`() {
        val gate = CountDownLatch(1)
        val executor = Executors.newSingleThreadScheduledExecutor()
        try {
            withClient(AccountRefresh(executor)) { client, gui ->
                val account = ExpiringAccount(AccountStates.WORKING, gate)
                val joins = AtomicInteger()
                val disconnected = expiredJoin(client, gui, account, joins)

                disconnected.signIn!!.submit()
                until("the refresh") { account.refreshes.get() == 1 }
                disconnected.signIn!!.submit()

                until("the busy toast") { "Already signing in" in systemToasts(gui) }
                assertEquals(account.refreshes.get(), 1)
                assertEquals(client.state, ClientStates.DISCONNECTED)
                gate.countDown()
                until("the reconnect") { joins.get() == 2 }
                assertEquals(account.refreshes.get(), 1)
            }
        } finally {
            gate.countDown()
            executor.shutdownNow()
        }
    }

    /** Cancel returns to the parent, unless another join has already taken its place. */
    fun `cancelling during the final attach leaves the parent screen`() = cancelAtCommit(replace = false)

    fun `cancelling during the final attach cannot complete or dismiss the next join`() = cancelAtCommit(replace = true)

    private fun cancelAtCommit(replace: Boolean) = withClient { client, gui ->
        val context = client.context
        val first = createPlaySession()
        val next = createPlaySession()
        val terminated = CountDownLatch(1)
        first::state.observe(this) { if (it == PlaySessionStates.DISCONNECTED) terminated.countDown() }
        client.connect(first, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val connecting = screen<ConnectScreen>(gui)!!
        val timings = context.joinTimings!!
        // Sampled once the world is published, before queued detach and connect tasks can change the GUI.
        val afterCommit = CompletableFuture<ConnectScreen?>()
        var replacement: JoinTimings? = null
        val cancelling = CommitPause(client, before = { context.queue += { afterCommit.complete(screen<ConnectScreen>(gui)) } }).use {
            first.state = PlaySessionStates.PLAYING
            it.await()
            assertSame(context.session, first)
            val cancelling = background { connecting.cancel() }
            assertTrue(terminated.await(30, SECONDS))
            assertNull(client.session)
            assertFalse(cancelling.isDone)
            if (replace) client.connect(next, starter = {})
            replacement = context.joinTimings
            cancelling
        }
        cancelling.get(30, SECONDS)
        assertSame(afterCommit.get(30, SECONDS), connecting, "A cancelled attach cleared the GUI")
        awaitFrames(context, 2)
        assertFalse(timings.ready)
        assertNull(context.session)
        if (!replace) {
            assertEquals(client.state, ClientStates.TITLE)
            assertNull(context.joinTimings)
            assertNotNull(screen<TitleScreen>(gui))
            return@withClient
        }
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
        assertTrue(replacement!!.ready)
        assertNull(context.joinTimings)
        assertTrue(gui.gui.elementOrder.isEmpty())
    }

    fun `terminal state during the final attach cannot start play`() = endAtCommit { it.state = PlaySessionStates.KICKED }

    fun `an error during the final attach cannot start play`() = endAtCommit { it.error = ConnectException("first") }

    fun `inactive connection during the final attach cannot start play`() = endAtCommit { it.network.state = null }

    fun `transfer during the final attach cannot start play`() = endAtCommit { transfer(it) }

    /** The session ends inside the last attach step, before its teardown can run. */
    private fun endAtCommit(end: (PlaySession) -> Unit) = withClient { client, gui ->
        val session = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        val played = AtomicBoolean()
        client.whenPlaying(session) { played.set(true) }
        client.connect(session, starter = {})
        session.network.state = ProtocolStates.PLAY
        awaitScreen<ConnectScreen>(gui)
        val timings = client.context.joinTimings!!
        val after = CompletableFuture<ClientStates>()
        CommitPause(client, before = { client.context.queue += { after.complete(client.state) } }).use {
            session.state = PlaySessionStates.PLAYING
            it.await()
            end(session)
        }
        val state = after.get(30, SECONDS)
        // This synthetic session has no transport to follow inactive with the terminal state.
        if (!session.network.active) session.state = PlaySessionStates.DISCONNECTED
        awaitScreen<DisconnectedScreen>(gui)
        assertEquals(listOf(state == ClientStates.PLAYING, timings.ready, played.get()), listOf(false, false, false), "PLAYING, ready, onPlay")
        assertNull(client.context.joinTimings)
        assertNull(client.context.session)
    }

    fun `the world is attached behind the connecting screen from the login on`() = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession()
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val connecting = screen<ConnectScreen>(gui)!!
        val timings = context.joinTimings!!
        val played = CompletableFuture<PlaySessionStates>()
        client.whenPlaying(session) { played.complete(session.state) }
        for (state in listOf(PlaySessionStates.SPAWNING, PlaySessionStates.JOINING, PlaySessionStates.SPAWNING)) {
            session.state = state
            until("the world is drawn") { context.session === session }
            awaitFrames(context, 2)
            assertEquals(gui.gui.screens, listOf<Any>(connecting))
            assertTrue(gui.levelLoading)
            assertEquals(client.state, ClientStates.CONNECTING)
            assertFalse(timings.ready)
            assertFalse(played.isDone)
        }
        session.state = PlaySessionStates.PLAYING
        assertEquals(played.get(30, SECONDS), PlaySessionStates.PLAYING)
        assertEquals(client.state, ClientStates.PLAYING)
        awaitFrames(context, 2)
        assertTrue(timings.ready)
        assertNull(context.joinTimings)
        assertTrue(gui.gui.elementOrder.isEmpty())
        assertFalse(gui.levelLoading)
    }

    fun `a health packet between the load and the attach of a dead player opens the death screen`() = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession()
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        session.state = PlaySessionStates.SPAWNING
        until("the world is drawn") { context.session === session }
        val out = PlayOutByteBuffer(session)
        out.writeFloat(0.0f)
        out.writeVarInt(20)
        out.writeFloat(5.0f)
        // both before the render thread attaches again
        context.rendering.runOnRenderThread {
            session.state = PlaySessionStates.PLAYING
            HealthS2CP(PlayInByteBuffer(out.toArray(), session)).handle(session)
        }
        assertEquals(session.state, PlaySessionStates.DEAD)
        awaitState(client, ClientStates.PLAYING)
        awaitScreen<RespawnMenu>(gui)
        awaitFrames(context, 2)
        assertFalse(gui.gui.screens.any { it is ConnectScreen }, gui.gui.screens.toString())
        assertNull(context.joinTimings)
    }

    fun `cancelling a login while its world is prepared leaves nothing behind`() = cancelLogin { client, session, cancel ->
        val cancelled = AtomicBoolean()
        duringAttach(client, init = {
            assertSame(client.context.preparing, session)
            cancel()
            cancelled.set(true)
        })
        session.state = PlaySessionStates.SPAWNING
        until("the cancel") { cancelled.get() }
    }

    fun `cancelling a login in its last attach step leaves nothing behind`() = cancelLogin { client, session, cancel ->
        val cancelling = CommitPause(client).use {
            session.state = PlaySessionStates.SPAWNING
            it.await()
            val cancelling = background { cancel() }
            until("the session is given up") { client.session == null }
            cancelling
        }
        cancelling.get(30, SECONDS)
    }

    fun `cancelling a login behind which the world is already drawn leaves nothing behind`() = cancelLogin { client, session, cancel ->
        session.state = PlaySessionStates.SPAWNING
        until("the world is drawn") { client.context.session === session }
        awaitFrames(client.context, 2)
        client.context.queue += { cancel() }
    }

    fun `cancelling a login by key behind which the world is already drawn leaves nothing behind`() = cancelLogin { client, session, _ ->
        val context = client.context
        session.state = PlaySessionStates.SPAWNING
        until("the world is drawn") { context.session === session }
        awaitFrames(context, 2)
        for (code in listOf(KeyCodes.KEY_TAB, KeyCodes.KEY_ENTER)) {
            for (change in listOf(KeyChangeTypes.PRESS, KeyChangeTypes.RELEASE)) context.queue += { context.events.fire(KeyInputEvent(context, code, change)) }
        }
    }

    /** Cancels the join of a server from its list with the button of the connecting screen, then joins again. */
    private fun cancelLogin(join: (Client, PlaySession, () -> Unit) -> Unit) = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        val played = AtomicBoolean()
        client.whenPlaying(session) { played.set(true) }
        client.connect(session, starter = {}, fromList = true)
        session.network.state = ProtocolStates.PLAY
        awaitScreen<ConnectScreen>(gui)
        val connecting = screen<ConnectScreen>(gui)!!
        val timings = context.joinTimings!!
        join(client, session) {
            assertSame(screen<ConnectScreen>(gui), connecting)
            connecting.cancel()
        }
        awaitState(client, ClientStates.TITLE)
        awaitScreen<MultiplayerScreen>(gui)
        until("the world is gone") { context.session == null && context.preparing == null }
        awaitFrames(context, 2)
        assertFalse(gui.gui.screens.any { it is ConnectScreen || it is TerrainScreen || it is DisconnectedScreen }, gui.gui.screens.toString())
        assertNull(client.session)
        assertNull(context.connecting)
        assertNull(context.joinTimings)
        assertFalse(timings.ready)
        assertFalse(played.get())
        assertTrue(session.state.disconnected, session.state.toString())

        val next = createPlaySession()
        client.connect(next, starter = {})
        until("the next connecting screen") { screen<ConnectScreen>(gui)?.session === next }
        next.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        assertSame(context.session, next)
    }

    fun `a dialog opened during the attach stays open`() = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession()
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        CommitPause(client, after = { DialogScreens.open(gui, DialogFlowHarness.dialog(session), session) }).use {
            session.state = PlaySessionStates.SPAWNING
            it.await()
        }
        awaitScreen<DialogScreen>(gui)
        awaitFrames(context, 2)
        val dialog = screen<DialogScreen>(gui)
        assertEquals(gui.gui.screens.map { it::class }, listOf(DialogScreen::class, ConnectScreen::class))
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        awaitFrames(context, 2)
        assertEquals(gui.gui.screens, listOf<Any?>(dialog))
    }

    fun `the terrain screen goes below a dialog that replaced the connecting screen during the attach`() = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession()
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val dialog = CompletableFuture<Any>()
        duringAttach(client, postInit = {
            gui.gui.clear()
            DialogScreens.open(gui, DialogFlowHarness.dialog(session), session)
            dialog.complete(gui.gui.screens.single())
        })
        session.state = PlaySessionStates.SPAWNING
        until("the world is drawn") { context.session === session }
        awaitFrames(context, 2)
        assertSame(gui.gui.screens.first(), dialog.get(30, SECONDS))
        assertEquals(gui.gui.screens.drop(1).map { it::class }, listOf(TerrainScreen::class))
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        awaitFrames(context, 2)
        assertEquals(gui.gui.screens, listOf(dialog.get()))
    }

    fun `menus the server opens and closes during the join leave the connecting screen`() = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession()
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val connecting = screen<ConnectScreen>(gui)!!
        session.state = PlaySessionStates.SPAWNING
        until("the world is drawn") { context.session === session }
        val items = session.player.items
        items.openFromServer(ContainerTestUtil.createChest(session, 5))
        awaitFrames(context, 3)
        assertEquals((gui.gui.screens.first() as ContainerScreen<*>).container.id, 5)
        assertEquals(gui.gui.screens.drop(1), listOf<Any>(connecting))
        assertTrue(gui.levelLoading)
        items.closeFromServer(5)
        awaitFrames(context, 3)
        assertEquals(gui.gui.screens, listOf<Any>(connecting))
        assertTrue(gui.levelLoading)

        items.openFromServer(ContainerTestUtil.createChest(session, 6))
        awaitFrames(context, 3)
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        awaitFrames(context, 3)
        assertEquals((gui.gui.screens.single() as ContainerScreen<*>).container.id, 6)
        assertFalse(gui.levelLoading)
    }

    fun `a death during the join after a transfer shows the death screen with the world`() = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession()
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        client.rendering.runOnRenderThread {
            gui.gui.clear()
            ConnectScreen.open(gui, session, transfer = true, keepParent = true)
        }
        until("the transfer screen") { screen<ConnectScreen>(gui)?.transfer == true }
        val shown = CompletableFuture<List<Any>>()
        client.whenPlaying(session) { shown.complete(gui.gui.screens) }
        session.state = PlaySessionStates.SPAWNING
        until("the world is drawn") { context.session === session }
        awaitFrames(context, 2)
        val cause = ChatComponent.of("Tester was slain")
        session.player.healthCondition = HealthCondition(hp = 0.0f)
        session.player.unshownDeath = cause
        session.events.fire(PlayerDeathEvent(session, cause))
        awaitFrames(context, 2)
        assertTrue(screen<ConnectScreen>(gui)?.transfer == true)
        session.state = PlaySessionStates.PLAYING
        val death = shown.get(30, SECONDS).single() as RespawnMenu
        assertEquals(death.cause?.message, "Tester was slain")
    }

    /** Every join prepares its assets from the login on, so a reconfiguration can replace the registries at any point of it. */
    fun `registries replaced during the attach get their entity models`() = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        session::util.forceSet(SessionUtil(session))
        client.connect(session, starter = {})
        session.network.state = ProtocolStates.PLAY
        awaitScreen<ConnectScreen>(gui)
        /** The server's finish configuration, handled off the render thread as every packet is. */
        fun replace(name: String) = background {
            val entry = minecraft(name)
            session.configuration = SyncedRegistryCollector().apply {
                addEntries(minecraft("cow_variant"), listOf(entry to mapOf("asset_id" to "minecraft:entity/test/$name", "baby_asset_id" to "minecraft:entity/test/${name}_baby", "model" to "cold")))
                addEntries(minecraft("painting_variant"), listOf(entry to mapOf("asset_id" to "minecraft:$name", "width" to 2, "height" to 1)))
                addEntries(minecraft("jukebox_song"), JukeboxSong.REQUIRED.map { it to mapOf("sound_event" to "minecraft:test", "description" to "test", "length_in_seconds" to 1.0f, "comparator_output" to 1) })
            }
            session.ticker.exclusive { ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session) }
        }.get(30, SECONDS)

        fun assertModels(name: String) {
            val entry = minecraft(name)
            val models = FarmSkins.COW_SKINS[session.registries.cowVariants[entry]]!!.models.map { it.name } + PaintingRenderer.model(session.registries.motif[entry]!!).names
            for (model in models) assertNotNull(context.models.skeletal[model], model.toString())
        }

        val steps = Collections.synchronizedList(ArrayList<String>())
        fun step(name: String) {
            replace(name)
            steps += name
        }
        duringAttach(client, init = { step("before_read") }, postInit = { step("before_commit") })
        session.state = PlaySessionStates.SPAWNING
        until("the world is drawn") { context.session === session || client.state == ClientStates.DISCONNECTED }
        awaitFrames(context, 2)
        assertEquals(steps, listOf("before_read", "before_commit"))
        assertNull(session.error)
        client.rendering.runOnRenderThread { assertModels("before_commit") }

        replace("while_loading")
        awaitFrames(context, 2)
        client.rendering.runOnRenderThread { assertModels("while_loading") }

        session.state = PlaySessionStates.SPAWNING
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        replace("while_playing")
        awaitFrames(context, 2)
        client.rendering.runOnRenderThread { assertModels("while_playing") }
        assertNull(session.error)
        assertSame(context.session, session)
    }

    /** A failure after configuration shows the disconnect screen. */
    fun `a failed final attach does not signal a world frame`() = withClient { client, gui ->
        val context = client.context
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
    }

    fun `disconnect while attaching leaves a worker for a nested render load`() = withClient { client, gui ->
        val session = createPlaySession()
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val release = CountDownLatch(1)
        val loaded = CompletableFuture<Boolean>()
        val nestedLoad: () -> Unit = {
            val done = CountDownLatch(1)
            DefaultThreadPool += ThreadPoolRunnable(ThreadPool.Priorities.LOW, forcePool = true) { done.countDown() }
            loaded.complete(done.await(20, SECONDS))
        }
        try {
            CommitPause(client, after = nestedLoad).use {
                session.state = PlaySessionStates.PLAYING
                it.await()
                // Leave exactly two pool slots, including any worker already waiting for this render task.
                val busy = CountDownLatch((DefaultThreadPool.threadCount - 2).coerceAtLeast(0))
                repeat(busy.count.toInt()) { DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { busy.countDown(); release.await(30, SECONDS) } }
                assertTrue(busy.await(30, SECONDS))
                session.state = PlaySessionStates.DISCONNECTED
            }
            assertTrue(loaded.get(30, SECONDS), "The renderer could not run a nested load with two workers")
        } finally {
            release.countDown()
        }
        awaitScreen<DisconnectedScreen>(gui)
    }

    /** start_configuration can arrive while the renderer is still preparing the first world. */
    fun `attaching closes the connection screen beneath reconfiguration`() = withClient { client, gui ->
        val session = createPlaySession().networked(ServerData("First", "localhost"))
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        client.rendering.runOnRenderThread {
            session.network.state = ProtocolStates.PLAY
            session.state = PlaySessionStates.PLAYING
            session.network.state = ProtocolStates.CONFIGURATION
            ReconfigureScreen.open(gui, session)
        }
        awaitState(client, ClientStates.PLAYING)
        awaitFrames(client.context, 2)
        assertSame(screen<ReconfigureScreen>(gui)?.session, session)
        assertLoginEnds(client, gui, session)
    }

    /** Finishing the configuration alone keeps the screen: the login takes it away and loads the terrain. */
    private fun assertLoginEnds(client: Client, gui: GUIRenderer, session: PlaySession) {
        session.network.state = ProtocolStates.PLAY
        session.state = PlaySessionStates.JOINING
        awaitFrames(client.context, 2)
        assertEquals(gui.gui.screens.map { it::class }, listOf(ReconfigureScreen::class))
        session.state = PlaySessionStates.SPAWNING
        awaitFrames(client.context, 2)
        assertEquals(gui.gui.screens.map { it::class }, listOf(TerrainScreen::class))
        session.state = PlaySessionStates.PLAYING
        awaitFrames(client.context, 2)
        assertTrue(gui.gui.elementOrder.isEmpty())
    }

    fun `start_configuration shows the reconfiguring screen until the next login`() = withClient { client, gui ->
        val session = createPlaySession().networked(ServerData("First", "localhost"))
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        session.network.state = ProtocolStates.PLAY
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        awaitFrames(client.context, 2)

        session::util.forceSet(SessionUtil(session))
        client.asActive { ReconfigureS2CP(PlayInByteBuffer(byteArrayOf(), session)).handle(session) }
        assertEquals(session.network.state, ProtocolStates.CONFIGURATION)
        awaitFrames(client.context, 2)
        assertSame(screen<ReconfigureScreen>(gui)?.session, session)
        assertLoginEnds(client, gui, session)
    }

    fun `attaching before the world loaded keeps the reconfiguration above the connecting screen`() = withClient { client, gui ->
        val context = client.context
        val session = createPlaySession().networked(ServerData("First", "localhost"))
        client.connect(session, starter = {})
        awaitScreen<ConnectScreen>(gui)
        client.rendering.runOnRenderThread {
            session.network.state = ProtocolStates.PLAY
            session.state = PlaySessionStates.SPAWNING
            session.network.state = ProtocolStates.CONFIGURATION
            ReconfigureScreen.open(gui, session)
        }
        until("the world is drawn") { context.session === session }
        awaitFrames(context, 2)
        val reconfigure = gui.gui.screens.first()
        assertSame((reconfigure as ReconfigureScreen).session, session)
        assertTrue(menuButtons(reconfigure).isNotEmpty(), "Disconnect")
        assertEquals(gui.gui.screens.drop(1).map { it::class }, listOf(ConnectScreen::class))
        session.network.state = ProtocolStates.PLAY
        awaitFrames(context, 2)
        assertSame(gui.gui.screens.first(), reconfigure)
        session.state = PlaySessionStates.JOINING
        session.state = PlaySessionStates.SPAWNING
        awaitFrames(context, 2)
        assertEquals(gui.gui.screens.map { it::class }, listOf(ConnectScreen::class))
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        awaitFrames(context, 2)
        assertTrue(gui.gui.elementOrder.isEmpty())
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
        background { client.enterPlay(session) }.get(30, SECONDS)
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
            if (it != PlaySessionStates.DISCONNECTED) return@observe
            terminating.countDown()
            check(resume.await(30, SECONDS))
        }
        val leaving = background { client.leavePlay() }
        val played = CompletableFuture<PlaySession?>()
        try {
            assertTrue(terminating.await(30, SECONDS))
            assertNull(client.session)
            assertSame(client.context.session, first)
            client.whenPlaying(next) { played.complete(client.context.session) }
            client.connect(next, starter = {})
            awaitScreen<ConnectScreen>(gui)
            background { client.rendering.runOnRenderThread { client.enterPlay(next) } }.get(20, SECONDS)
            assertFalse(played.isDone)
        } finally {
            resume.countDown()
        }
        leaving.get(30, SECONDS)
        assertSame(played.get(30, SECONDS), next)
        assertSame(client.session, next)
        assertEquals(client.state, ClientStates.PLAYING)
    }

    /** Releasing an old join must never terminate or detach a newer owner of the same session. */
    fun `an old release cannot terminate a replacement owner of the same session`() = withClient { client, _ ->
        val session = createPlaySession().networked()
        session.network.state = ProtocolStates.PLAY
        session.state = PlaySessionStates.PLAYING
        client.connect(session, starter = {})
        awaitState(client, ClientStates.PLAYING)
        // A kick holds the event lock, so the release blocks removing its listener.
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val block = session.events.listen<KickEvent> {
            blocked.countDown()
            check(resume.await(30, SECONDS))
        }
        val fire = background { session.events.fire(KickEvent(session, ChatComponent.EMPTY)) }
        assertTrue(blocked.await(30, SECONDS))
        val leaving = background { client.leavePlay() }
        try {
            until("leavePlay to withdraw the old owner") { client.session == null }
            client.enterPlay(session)
        } finally {
            resume.countDown()
        }
        fire.get(30, SECONDS)
        leaving.get(30, SECONDS)
        awaitFrames(client.context, 2)
        assertEquals(client.state, ClientStates.PLAYING)
        assertSame(client.session, session)
        assertSame(client.context.session, session)
        assertFalse(session.closed)
        session.events.unregister(block)
    }

    fun `public enterPlay cannot reattach a closed kicked or errored session`() = withClient { client, _ ->
        for (terminal in listOf(PlaySessionStates.KICKED, PlaySessionStates.ERROR)) {
            val session = createPlaySession()
            session.terminate()
            if (terminal == PlaySessionStates.ERROR) session.error = ConnectException("ended")
            session.state = terminal
            val played = AtomicBoolean()
            client.whenPlaying(session) { played.set(true) }
            client.enterPlay(session)
            awaitFrames(client.context, 2)
            assertNotEquals(client.state, ClientStates.PLAYING)
            assertFalse(played.get())
            assertNull(client.context.session)
            assertNull(client.session)
        }
    }

    /** A real kick terminates before the client releases the session; public enterPlay must still reject it. */
    fun `public enterPlay cannot reattach a session released after kick`() = withClient { client, gui ->
        val session = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        session.network.state = ProtocolStates.PLAY
        session.state = PlaySessionStates.PLAYING
        client.connect(session, starter = {})
        awaitState(client, ClientStates.PLAYING)
        val played = AtomicBoolean()
        client.whenPlaying(session) { played.set(true) }
        session.events.fire(KickEvent(session, ChatComponent.of("Kicked")))
        session.terminate()
        session.state = PlaySessionStates.KICKED
        awaitScreen<DisconnectedScreen>(gui)
        assertNull(client.session)
        client.enterPlay(session)
        awaitFrames(client.context, 2)
        assertNotEquals(client.state, ClientStates.PLAYING)
        assertFalse(played.get())
        assertNull(client.context.session)
        assertNull(client.session)
    }

    /** The playing callback must not hold the client lock while it runs. */
    fun `a playing callback runs outside the client lock`() = withClient { client, _ ->
        val session = createPlaySession()
        client.connect(session, starter = {})
        val other = CompletableFuture<Boolean>()
        client.whenPlaying(session) { other.complete(runCatching { background { client.whenPlaying(session) {} }.get(20, SECONDS) }.isSuccess) }
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        assertTrue(other.get(30, SECONDS))
    }

    /** A connect blocked while installing its kick listener is cancelled by leavePlay and leaves no handler on the session. */
    fun `leaving during connect listener setup leaves no handler on the cancelled session`() = withClient { client, gui ->
        val session = createPlaySession()
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val block = session.events.listen<KickEvent> {
            blocked.countDown()
            check(resume.await(30, SECONDS))
        }
        val fire = background { session.events.fire(KickEvent(session, ChatComponent.EMPTY)) }
        assertTrue(blocked.await(30, SECONDS))
        val listeners = session.events.toList().size
        val connecting = Thread { client.connect(session, starter = {}) }.apply { start() }
        try {
            until("connect to wait for the event lock") { client.state == ClientStates.CONNECTING && connecting.parked }
            client.leavePlay()
            assertEquals(client.state, ClientStates.TITLE)
            assertNull(client.session)
        } finally {
            resume.countDown()
        }
        fire.get(30, SECONDS)
        connecting.join(30_000)
        awaitFrames(client.context, 2)
        assertEquals(client.state, ClientStates.TITLE)
        assertNotNull(screen<TitleScreen>(gui))
        assertNull(session.transferHandler)
        assertEquals(session.events.toList().size, listeners)
        session.events.unregister(block)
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
        val applying = background { client.applyEnvironment(replacement) }
        try {
            until("the environment to queue on the renderer") { client.context.queue.size > 0 }
            background { client.leavePlay(title = false) }.get(20, SECONDS)
            assertEquals(client.state, ClientStates.TITLE)
        } finally {
            resume.countDown()
        }
        applying.get(30, SECONDS)
        assertSame(client.environment, replacement)
    }

    /** Buttons belong to the disconnect that supplied them, including LibreBlock's Reconnect. */
    fun `old retry and Back buttons cannot replace a new connection`() = withClient { client, gui ->
        val calls = AtomicInteger()
        client.connect({ calls.incrementAndGet(); throw ConnectException("first") })
        awaitScreen<DisconnectedScreen>(gui)
        val first = screen<DisconnectedScreen>(gui)!!
        val next = createPlaySession()
        client.connect(next, starter = {})
        awaitScreen<ConnectScreen>(gui)
        menuButtonElements(first).first().submit()
        first.back.submit()
        assertSame(client.session, next)
        assertFalse(next.closed)
        assertEquals(calls.get(), 1)
        assertSame(screen<ConnectScreen>(gui)?.session, next)
    }

    fun `an old retry cannot replace a more recent disconnect`() = withClient { client, gui ->
        val calls = AtomicInteger()
        client.connect({ calls.incrementAndGet(); throw ConnectException("first") })
        awaitScreen<DisconnectedScreen>(gui)
        val retry = menuButtonElements(screen<DisconnectedScreen>(gui)!!).first()
        client.connect({ throw ConnectException("second") })
        until("the second disconnect") { screen<DisconnectedScreen>(gui).let { it != null && it.reasonText.message == "second" } }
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
        val failure = background {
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
        val older = background { client.connect({ throw failure }) }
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
        // The session's own observers stay on its original connection: no handshake or socket.
        val first = PlaySession(NetworkConnection(ServerAddress("127.0.0.1"), native = true), next.account, next.version, next.profiles).networked()
        val paused = CountDownLatch(1)
        val resume = CountDownLatch(1)
        first::error.observe(this) {
            paused.countDown()
            check(resume.await(30, SECONDS))
        }
        client.connect(first, starter = {})
        awaitScreen<ConnectScreen>(gui)
        val error = background { first.error = ConnectException("first") }
        try {
            assertTrue(paused.await(30, SECONDS))
            awaitScreen<DisconnectedScreen>(gui)
            assertEquals(screen<DisconnectedScreen>(gui)!!.reasonText.message, "first")
            client.connect(next, starter = {}, quickPlay = true)
            awaitScreen<ConnectScreen>(gui)
            first.network.state = ProtocolStates.CONFIGURATION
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

    /** Reporting may outlive a connection, but its bug link and report directory must not. */
    fun `a report finishing after cancellation cannot supply buttons to the next disconnect`() = withClient { client, gui ->
        val first = createPlaySession().networked()
        val next = createPlaySession()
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
        first.network.state = ProtocolStates.CONFIGURATION
        awaitScreen<ConnectScreen>(gui)
        val report = background { first.error = PacketHandleException(IllegalStateException("first")) }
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
    fun `a draw cannot expire a join installed after it`() = withClient { client, _ ->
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
    }

    /** stop waits for an attach blocked in preparePlay and its rollback. */
    fun `stop cleans a preparing session while rendering is blocked`() = withClient { client, gui ->
        val context = client.context
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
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
        val stopping = background { client.stop() }
        try {
            assertTrue(terminated.await(30, SECONDS), "stop did not reach the session teardown")
            assertFalse(stopping.isDone, "stop did not wait for the blocked attach")
        } finally {
            resume.countDown()
        }
        stopping.get(30, SECONDS)
        assertNull(context.preparing)
        assertNull(context.session)
        assertTrue(session.closed)
        session.events.fire(KickEvent(session, ChatComponent.EMPTY))
        assertEquals(kicks.get(), 0, "session event parent survived stop")
        assertFalse(session.assets.loaded)
    }

    /** A failed attach rolls back and releases the claimed session when the loop stops before its commit task. */
    fun `a loop stop before commit rolls back the claimed session`() = withClient { client, _ ->
        val context = client.context
        val held = CompletableFuture<AbstractLatch>()
        client.rendering.runOnRenderThread {
            context.renderer.register(object : Renderer {
                override val context = client.context
                override val framebuffer = null

                override fun init(latch: AbstractLatch) {
                    latch.inc()
                    held.complete(latch)
                }
            })
        }
        val session = createPlaySession()
        client.connect(session, starter = {})
        session.state = PlaySessionStates.PLAYING
        val latch = held.get(30, SECONDS)
        val lines = LogCapture.errors {
            try {
                // preparePlay's final wait decrements its initial count; only this test's hold is left.
                until("preparePlay to reach its final wait") { latch.count == 1 }
                client.rendering.stop()
            } finally {
                latch.dec()
            }
            awaitState(client, ClientStates.DISCONNECTED)
        }
        assertEquals(lines.filter { "Could not load the world" in it }, emptyList<String>(), "closing the client during a join is no error")
        assertNull(context.preparing, "failed commit left the preparing session behind")
        assertNull(context.session)
        session.releaseAssets()
        assertFalse(session.assets.loaded, "failed commit did not release the claimed session assets")
    }

    fun `fonts that can not be built once the loop has ended are no warning`() = withClient { client, _ ->
        val context = client.context
        fun warnings() = LogCapture.warnings("Could not build the fonts") { context.prepareFonts(MemoryAssetsManager()).close() }
        assertEquals(warnings().size, 1)

        client.rendering.stop()
        until("the end of the loop") { context.state == RenderingStates.QUITTING || context.state == RenderingStates.STOPPED }
        assertEquals(warnings(), emptyList<String>())
    }

    /** The next session inherits the entry, cookies and seen players, but not the insecure-server toast flag; only its ordinary disconnect clears the packs. */
    fun `a play transfer keeps the server pack until the new connection disconnects`() = withClient { client, gui ->
        val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        val key = minecraft("test")
        first.cookies[key] = byteArrayOf(42)
        first.secureChat.toastShown = true
        val alex = UUID.randomUUID()
        first.tabList.seen["Alex"] = alex
        first.social.seen[alex] = "Alex"
        val pack = testPack(Files.createTempDirectory("play-transfer"))
        val created = CompletableFuture<PlaySession>()
        val kept = CompletableFuture<ActivationState?>()
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            val next = event.session
            if ((next.connection as? NetworkConnection)?.transfer != true) return@listen
            // Fail the starter's initial precondition, before any socket or asset work.
            next.established = true
            PackService.run { kept.complete(PackService.manager.entries.singleOrNull()?.activation) }
            created.complete(next)
        }
        try {
            client.connect(first, starter = {})
            first.network.state = ProtocolStates.PLAY
            awaitScreen<ConnectScreen>(gui)
            activatePack(pack)
            transfer(first, port = 25566)
            val next = created.get(30, SECONDS)
            assertEquals(kept.get(30, SECONDS), ActivationState.ACTIVE)
            awaitScreen<DisconnectedScreen>(gui)
            assertTrue(first.closed)
            assertSame(next.server, first.server)
            assertEquals(next.cookies[key], byteArrayOf(42))
            assertFalse(next.secureChat.toastShown)
            assertEquals(next.tabList.seen, mapOf("Alex" to alex))
            assertEquals(next.social.seen, mapOf(alex to "Alex"))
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

    fun `Reconnect after a failed transfer joins the first server again`() = withClient { client, gui ->
        val joined = Collections.synchronizedList(ArrayList<PlaySession>())
        client.connect({ createPlaySession().networked(ServerData("First", "127.0.0.1")).also { joined += it } }, starter = {})
        until("the first join") { joined.size == 1 && screen<ConnectScreen>(gui)?.session === joined[0] }
        joined[0].network.state = ProtocolStates.PLAY
        transfer(joined[0])
        awaitScreen<DisconnectedScreen>(gui)
        assertEquals(menuButtons(screen<DisconnectedScreen>(gui)!!).first(), "Reconnect")

        client.retry()
        until("the second join") { joined.size == 2 && screen<ConnectScreen>(gui)?.session === joined[1] }
        assertEquals(client.state, ClientStates.CONNECTING)
        client.leavePlay()
    }

    /** A transfer opens its connecting screen before resolving and building the replacement session on a worker thread. */
    fun `a transfer opens its connecting screen before building the session`() = withClient { client, gui ->
        val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val created = CompletableFuture<PlaySession>()
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            val next = event.session
            if ((next.connection as? NetworkConnection)?.transfer != true) return@listen
            created.complete(next)
            entered.countDown()
            check(release.await(30, SECONDS))
        }
        try {
            client.connect(first, starter = {})
            first.network.state = ProtocolStates.PLAY
            awaitScreen<ConnectScreen>(gui)
            val before = screen<ConnectScreen>(gui)!!
            transfer(first, port = 25566)
            until("transfer connecting screen") { screen<ConnectScreen>(gui).let { it != null && it !== before } }
            assertTrue(entered.await(30, SECONDS))
            val connecting = screen<ConnectScreen>(gui)!!
            assertNull(connecting.session)
            assertEquals((connecting.status.text as ChatComponent).message, ScreenText.tr(client.context, "connect.transferring").message)
            release.countDown()
            val next = created.get(30, SECONDS)
            until("bound transfer session") { screen<ConnectScreen>(gui)?.session === next }
            assertSame(screen<ConnectScreen>(gui)?.session, next)
        } finally {
            release.countDown()
            GlobalEventMaster.unregister(listener)
            client.leavePlay()
        }
    }

    /** If another connecting screen is already open, a transfer logs an error and starts no new connection. */
    fun `a transfer aborts when a connecting screen is already open`() = withClient { client, gui ->
        val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        val dummy = createPlaySession()
        val blocker = ConnectScreen(gui, dummy)
        val created = AtomicInteger()
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            if ((event.session.connection as? NetworkConnection)?.transfer == true) created.incrementAndGet()
        }
        try {
            client.connect(first, starter = {})
            first.network.state = ProtocolStates.PLAY
            awaitScreen<ConnectScreen>(gui)
            client.openScreen { it.gui.push(blocker) }
            awaitFrames(client.context, 1)
            transfer(first, port = 25566)
            until("old transfer torn down") { first.closed }
            awaitFrames(client.context, 2)
            assertEquals(created.get(), 0)
            assertNull(client.session)
            assertEquals(client.state, ClientStates.TITLE)
            assertSame(screen<ConnectScreen>(gui), blocker)
        } finally {
            GlobalEventMaster.unregister(listener)
            client.leavePlay()
            dummy.terminate()
            dummy.releaseAssets()
        }
    }

    /** Cancel on a transfer connecting screen returns to the server list, where a disconnect would have gone, and discards the transferred cookies. */
    fun `a transfer cancel returns to the server list and discards cookies`() = withClient { client, gui ->
        val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        val key = minecraft("test")
        first.cookies[key] = byteArrayOf(1)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val created = CompletableFuture<PlaySession>()
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            val next = event.session
            if ((next.connection as? NetworkConnection)?.transfer != true) return@listen
            next.established = true
            created.complete(next)
            entered.countDown()
            check(release.await(30, SECONDS))
        }
        try {
            client.connect(first, starter = {})
            first.network.state = ProtocolStates.PLAY
            first.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(client.context, 2)
            client.openScreen { it.gui.push(PauseMenu) }
            awaitFrames(client.context, 2)
            val parent = screen<PauseMenu>(gui)!!
            transfer(first, port = 25566)
            until("transfer connecting screen") { screen<ConnectScreen>(gui)?.transfer == true }
            val connecting = screen<ConnectScreen>(gui)!!
            assertTrue(entered.await(30, SECONDS))
            assertEquals(gui.gui.screens.size, 2)
            assertSame(gui.gui.screens.last(), parent)
            client.rendering.runOnRenderThread { connecting.cancel() }
            awaitState(client, ClientStates.TITLE)
            awaitScreen<MultiplayerScreen>(gui)
            assertNull(client.session)
            val next = created.get(30, SECONDS)
            release.countDown()
            until("cancelled replacement closed") { next.closed }
            assertNotNull(screen<MultiplayerScreen>(gui))
            assertTrue(gui.gui.screens.none { it === parent })

            val fresh = createPlaySession()
            client.connect(fresh, starter = {})
            awaitScreen<ConnectScreen>(gui)
            assertNull(fresh.cookies[key])
        } finally {
            release.countDown()
            GlobalEventMaster.unregister(listener)
            client.leavePlay()
        }
    }

    /** A quick play join, whose disconnect returns to the title screen, also returns there from a cancelled transfer. */
    fun `a transfer cancel of a quick play join returns to the title screen`() = withClient { client, gui ->
        val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            val next = event.session
            if ((next.connection as? NetworkConnection)?.transfer != true) return@listen
            next.established = true
            entered.countDown()
            check(release.await(30, SECONDS))
        }
        try {
            client.connect(first, starter = {}, quickPlay = true)
            first.network.state = ProtocolStates.PLAY
            first.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(client.context, 2)
            assertTrue(gui.gui.screens.isEmpty())
            transfer(first, port = 25566)
            until("transfer connecting screen") { screen<ConnectScreen>(gui)?.transfer == true }
            assertTrue(entered.await(30, SECONDS))
            client.rendering.runOnRenderThread { screen<ConnectScreen>(gui)!!.cancel() }
            awaitState(client, ClientStates.TITLE)
            awaitFrames(client.context, 2)
            assertEquals(gui.gui.elementOrder.size, 1)
            assertNotNull(screen<TitleScreen>(gui))
        } finally {
            release.countDown()
            GlobalEventMaster.unregister(listener)
            client.leavePlay()
        }
    }

    /** Cancel after the worker's live check closes and discards the replacement without hooking or connecting it. */
    fun `a transfer cancel after the worker's live check never hooks the replacement`() = withClient { client, gui ->
        val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val created = CompletableFuture<PlaySession>()
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            val next = event.session
            if ((next.connection as? NetworkConnection)?.transfer != true) return@listen
            next.established = true
            created.complete(next)
            entered.countDown()
            check(release.await(30, SECONDS))
        }
        try {
            client.connect(first, starter = {})
            first.network.state = ProtocolStates.PLAY
            awaitScreen<ConnectScreen>(gui)
            transfer(first, port = 25566)
            until("transfer connecting screen") { screen<ConnectScreen>(gui)?.transfer == true }
            assertTrue(entered.await(30, SECONDS))
            client.rendering.runOnRenderThread { screen<ConnectScreen>(gui)!!.cancel() }
            awaitState(client, ClientStates.TITLE)
            val next = created.get(30, SECONDS)
            release.countDown()
            until("cancelled replacement closed") { next.closed }
            awaitFrames(client.context, 2)
            assertNull(next.world.particle)
            assertNull(client.session)
            assertEquals(client.state, ClientStates.TITLE)
            assertNotNull(screen<MultiplayerScreen>(gui))
        } finally {
            release.countDown()
            GlobalEventMaster.unregister(listener)
            client.leavePlay()
        }
    }

    /** A configuration transfer unloads A's packs, even if B is already connecting. */
    fun `a configuration transfer unloading packs cannot recover against the next connection`() = withClient { client, gui ->
        withChoicePack { pack, options ->
            val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
            val next = PlaySession(NetworkConnection(first.network.address, native = true, transfer = true), first.account, first.version, first.profiles)
            val unloading = CountDownLatch(1)
            val resume = CountDownLatch(1)
            val block: () -> Unit = {
                unloading.countDown()
                check(resume.await(30, SECONDS))
            }
            try {
                client.connect(first, starter = {})
                first.network.state = ProtocolStates.CONFIGURATION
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
            }
        }
    }

    /** The next starter waits until the old pack leave and its bind were applied. */
    fun `a blocked reload delays the replacement starter until packs are bound`() = withClient { client, gui ->
        withChoicePack { pack, _ ->
            val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
            val next = PlaySession(NetworkConnection(first.network.address, native = true, transfer = true), first.account, first.version, first.profiles)
            val blocked = CountDownLatch(1)
            val resume = CountDownLatch(1)
            val block: () -> Unit = {
                blocked.countDown()
                check(resume.await(30, SECONDS))
            }
            val packsAtStart = CompletableFuture<Pair<Int, Int>>()
            try {
                client.connect(first, starter = {})
                first.network.state = ProtocolStates.CONFIGURATION
                awaitScreen<ConnectScreen>(gui)
                activatePack(pack)
                PackService.reloadListeners.add(0, block)
                PackService.run { PackService.reloads.reload() }
                assertTrue(blocked.await(30, SECONDS))
                transfer(first)
                awaitScreen<DisconnectedScreen>(gui)
                client.connect(next, starter = { packsAtStart.complete(PackService.manager.entries.size to PackService.server.packs.size) })
                PackService.reloadListeners.remove(block)
                resume.countDown()
                assertEquals(packsAtStart.get(30, SECONDS), 0 to 0, "the replacement starter ran before the old pack leave completed")
                assertSame(client.session, next)
                assertFalse(next.closed)
                assertTrue(PackService.repository.selectedIds.none { it.startsWith("server/") })
            } finally {
                resume.countDown()
                PackService.reloadListeners.remove(block)
                client.leavePlay()
                PackService.run { PackService.handler.leave(false) }
                awaitPacks()
            }
        }
    }

    /** A recovery abort belongs to the connection whose packs are bound. */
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
            until("the supplied session") { client.session === next }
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

    /** Failed recovery after disconnect still returns to the title. */
    fun `failed recovery after disconnect returns to title`() = withClient { client, gui ->
        withChoicePack { _, _ ->
            val failure: () -> Unit = { throw IllegalStateException("reload failed") }
            try {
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
            }
        }
    }

    /** A Realm connection binds the server pack manager with packs allowed. */
    fun `a realms connection binds packs with the realms policy`() = withClient { _, _ ->
        awaitPacks()
        val session = createPlaySession().apply {
            server = ServerData("Realm", "127.0.0.1", ServerData.Kinds.REALM).apply { resourcePackPolicy = ServerData.ResourcePackPolicy.DISABLED }
        }
        try {
            PackService.run { PackService.bind(session) }
            awaitPacks()
            assertEquals(PackService.manager.promptState, PromptState.ALLOWED)
        } finally {
            PackService.run { PackService.leave(session, false) }
            awaitPacks()
        }
    }

    fun `pack downloads name the account of the start, not the one of the login`() = withClient { _, _ ->
        awaitPacks()
        val session = createPlaySession()
        val account = object : Account("A", null) {
            override val id = "a"
            override val type = TestAccount.type
            override val properties = PlayerProperties()
            override val uuid = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")
            override val capabilities = emptySet<AccountCapabilities>()
            override fun join(serverId: String) = Unit
            override fun logout() = Unit
            override fun check(latch: AbstractLatch?) = Unit
        }
        session::account.forceSet(account)
        val player = LocalPlayerEntity(account, session, session.player.keyManagement, PlayerAdditional("B"))
        player.startInit()
        session::player.forceSet(player)
        session.world.entities.add(1, UUID.randomUUID(), player)
        assertNotEquals(player.uuid, account.uuid)
        try {
            PackService.run { PackService.bind(session) }
            awaitPacks()
            val headers = PackService.headers()
            assertEquals(headers["X-Minecraft-Username"], "A")
            assertEquals(headers["X-Minecraft-UUID"], "069a79f444e94726a5befca90e38aaf5")
        } finally {
            PackService.run { PackService.leave(session, false) }
            awaitPacks()
        }
    }

    /** Old play packet tasks must not rebind the manager or change the replacement connection. */
    fun `old resource pack packets cannot rebind or affect a new connection`() = withClient { _, _ ->
        awaitPacks()
        val pack = testPack(Files.createTempDirectory("pack-owner"))
        val idC = UUID.randomUUID()
        try {
            val a = createPlaySession().apply { server = ServerData("A", "127.0.0.1").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.PROMPT } }
            val b = createPlaySession().apply { server = ServerData("B", "127.0.0.1").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.ENABLED } }
            PackService.run {
                PackService.bind(a)
                PackService.handler.push(UUID.randomUUID(), "https://example.invalid/a.zip", "", false, null)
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

    /** The pack thread may only get to a pack once the connection reconfigures: the server that asks then did not send it. */
    fun `a pack sent before a reconfiguration is not answered after it`() = withClient { _, _ ->
        awaitPacks()
        val session = createPlaySession().apply { server = ServerData("A", "127.0.0.1").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.DISABLED } }
        val new = UUID.randomUUID()
        try {
            PackService.run { PackService.bind(session) }
            awaitPacks()
            while (session.test().take() != null) Unit
            val blocked = CountDownLatch(1)
            val resume = CountDownLatch(1)
            PackService.run {
                blocked.countDown()
                check(resume.await(30, SECONDS))
            }
            assertTrue(blocked.await(30, SECONDS))
            PackService.push(session, UUID.randomUUID(), "https://example.invalid/old.zip", "", false, null)
            PackService.dropPrompt(session)
            PackService.push(session, new, "https://example.invalid/new.zip", "", false, null)
            resume.countDown()
            awaitPacks()
            assertEquals(session.assertPacket(ResourcepackC2SP::class.java).let { it.uuid to it.status }, new to ResourcepackC2SP.ResourcePackStates.DECLINED)
            session.assertNoPacket()
        } finally {
            PackService.run { PackService.leave(session, false) }
            awaitPacks()
        }
    }

    fun `an invalid pack address is answered while the pack thread is busy`() = withClient { _, _ ->
        awaitPacks()
        val session = createPlaySession().apply { server = ServerData("A", "127.0.0.1").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.ENABLED } }
        val id = UUID.randomUUID()
        val resume = CountDownLatch(1)
        try {
            PackService.run { PackService.bind(session) }
            awaitPacks()
            while (session.test().take() != null) Unit
            PackService.run { check(resume.await(30, SECONDS)) }
            PackService.push(session, id, "ftp://example.invalid/a.zip", "", false, null)
            assertEquals(session.assertPacket(ResourcepackC2SP::class.java).let { it.uuid to it.status }, id to ResourcepackC2SP.ResourcePackStates.INVALID_URL)
            resume.countDown()
            awaitPacks()
            session.assertNoPacket()
        } finally {
            resume.countDown()
            PackService.run { PackService.leave(session, false) }
            awaitPacks()
        }
    }

    /** A prompt and progress toast end with their connection and their callbacks are fenced. */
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
            assertNotNull(screen<ResourcePackScreen>(gui))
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
            PackService.progress().title("download.pack.title", 1, 1)
            awaitFrames(client.context, 2)
            assertTrue(packToasts(gui).any { !toastDismissed(gui, it) }, "replacement toast did not appear")
            oldProgress.title("download.pack.failed", 1, 1)
            oldProgress.hide()
            awaitFrames(client.context, 2)
            assertTrue(packToasts(gui).any { !toastDismissed(gui, it) }, "old completion dismissed or overwrote the replacement toast")
        } finally {
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
        }
    }

    /** Leaves [session] by a transfer while a pack is applied; [test] runs before that ended. */
    private fun transferWhileApplying(session: PlaySession, before: () -> Unit = {}, test: () -> Unit) {
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        PackService.run {
            blocked.countDown()
            check(resume.await(60, SECONDS))
        }
        try {
            assertTrue(blocked.await(30, SECONDS))
            before()
            PackService.leave(session, true)
            test()
        } finally {
            resume.countDown()
        }
        awaitPacks()
    }

    private fun packSession(name: String, policy: ServerData.ResourcePackPolicy) = createPlaySession().apply { server = ServerData(name, "127.0.0.1").apply { resourcePackPolicy = policy } }

    fun `a connection bound before the previous one left still gets its pack question`() = withClient { client, gui ->
        awaitPacks()
        val a = packSession("A", ServerData.ResourcePackPolicy.PROMPT)
        val b = packSession("B", ServerData.ResourcePackPolicy.PROMPT)
        try {
            PackService.run { PackService.bind(a) }
            awaitPacks()
            transferWhileApplying(a, { PackService.run { PackService.bind(b) } }) {}
            resourcePackPacket(b, UUID.randomUUID()).handle(b)
            awaitPacks()
            awaitFrames(client.context, 2)
            assertNotNull(screen<ResourcePackScreen>(gui))
        } finally {
            PackService.leave(b, false)
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
        }
    }

    fun `a pack question closes at once at a transfer while another pack is applied`() = withClient { client, gui ->
        awaitPacks()
        val a = packSession("A", ServerData.ResourcePackPolicy.PROMPT)
        val b = packSession("B", ServerData.ResourcePackPolicy.PROMPT)
        try {
            PackService.run { PackService.bind(a) }
            // A real connection starts after the pack service has bound it.
            awaitPacks()
            resourcePackPacket(a, UUID.randomUUID()).handle(a)
            awaitPacks()
            awaitFrames(client.context, 2)
            assertNotNull(screen<ResourcePackScreen>(gui))
            transferWhileApplying(a, { resourcePackPacket(a, UUID.randomUUID()).handle(a) }) {
                awaitFrames(client.context, 2)
                assertNull(screen<ResourcePackScreen>(gui))
            }
            awaitFrames(client.context, 2)
            assertNull(screen<ResourcePackScreen>(gui))
            assertNull(PackService.handler.prompt)
            assertTrue(PackService.manager.entries.isEmpty())
            assertEquals(a.server!!.resourcePackPolicy, ServerData.ResourcePackPolicy.PROMPT)

            PackService.run { PackService.bind(b) }
            awaitPacks()
            resourcePackPacket(b, UUID.randomUUID()).handle(b)
            awaitPacks()
            awaitFrames(client.context, 2)
            assertNotNull(screen<ResourcePackScreen>(gui))
        } finally {
            PackService.leave(b, false)
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
        }
    }

    fun `a pack question answered before the transfer keeps its answer while another pack is applied`() = withClient { client, _ ->
        awaitPacks()
        val home = RunConfiguration.home
        val temporary = Files.createTempDirectory("pack-answer")
        RunConfiguration.home = temporary
        val a = packSession("A", ServerData.ResourcePackPolicy.PROMPT)
        val id = UUID.randomUUID()
        try {
            PackService.run { PackService.bind(a) }
            awaitPacks()
            resourcePackPacket(a, id).handle(a)
            awaitPacks()
            transferWhileApplying(a, { PackService.answerPrompt(PackService.handler.prompt!!, true) }) { awaitFrames(client.context, 1) }
            assertEquals(PackService.manager.entries.single().id, id)
            assertTrue(PackService.manager.entries.single().accepted)
            assertEquals(a.server!!.resourcePackPolicy, ServerData.ResourcePackPolicy.ENABLED)
        } finally {
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
            RunConfiguration.home = home
            temporary.toFile().deleteRecursively()
        }
    }

    fun `a pack download toast goes at once at a transfer while another pack is applied`() = withClient { client, gui ->
        awaitPacks()
        val a = packSession("A", ServerData.ResourcePackPolicy.ENABLED)
        try {
            PackService.run { PackService.bind(a) }
            awaitPacks()
            val progress = PackService.progress()
            progress.title("download.pack.title", 1, 1)
            awaitFrames(client.context, 2)
            val toasts = packToasts(gui)
            assertTrue(toasts.isNotEmpty())
            transferWhileApplying(a) {
                awaitFrames(client.context, 2)
                assertTrue(toasts.all { toastDismissed(gui, it) })
                progress.message("download.pack.progress.percent", 50)
                awaitFrames(client.context, 2)
                assertTrue(packToasts(gui).all { toastDismissed(gui, it) })
            }
        } finally {
            PackService.run { PackService.handler.leave(false) }
            awaitPacks()
        }
    }

    fun `a pack download ends at once at a transfer while another pack is applied and starts over for the next server`() = withClient { _, _ ->
        awaitPacks()
        val a = packSession("A", ServerData.ResourcePackPolicy.ENABLED)
        val b = packSession("B", ServerData.ResourcePackPolicy.ENABLED)
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 30_000
            val id = UUID.randomUUID()
            try {
                PackService.run { PackService.bind(a) }
                resourcePackPacket(a, id, "http://127.0.0.1:${server.localPort}/a.zip").handle(a)
                server.accept().use { download ->
                    download.soTimeout = 10_000
                    val input = download.getInputStream()
                    transferWhileApplying(a) {
                        while (input.read() >= 0) continue // the client hangs up
                        PackService.run { PackService.bind(b) } // before the update the leave schedules
                    }
                }
                server.accept().close()
                awaitPacks()
                assertSame(PackService.session, b)
            } finally {
                PackService.run { PackService.handler.leave(false) }
                awaitPacks()
            }
        }
    }

    /** A prompt answered on a connection without a server entry neither changes an earlier entry nor stops the next prompt. */
    fun `a pack prompt without a server entry keeps prompting and leaves earlier entries`() = withClient { _, _ ->
        awaitPacks()
        val home = RunConfiguration.home
        val temporary = Files.createTempDirectory("pack-entry")
        RunConfiguration.home = temporary
        val a = createPlaySession().apply { server = ServerData("A", "127.0.0.1") }
        val b = createPlaySession()
        try {
            PackService.run {
                PackService.bind(a)
                PackService.handler.push(UUID.randomUUID(), "https://example.invalid/a.zip", "", true, null)
                PackService.handler.decline()
            }
            awaitPacks()
            assertEquals(a.server!!.resourcePackPolicy, ServerData.ResourcePackPolicy.PROMPT)
            PackService.run {
                PackService.bind(b)
                PackService.handler.push(UUID.randomUUID(), "https://example.invalid/b.zip", "", false, null)
                PackService.handler.accept()
                PackService.handler.push(UUID.randomUUID(), "https://example.invalid/c.zip", "", false, null)
            }
            awaitPacks()
            assertEquals(a.server!!.resourcePackPolicy, ServerData.ResourcePackPolicy.PROMPT)
            assertNotNull(PackService.handler.prompt)
        } finally {
            PackService.leave(b, false)
            awaitPacks()
            RunConfiguration.home = home
            temporary.toFile().deleteRecursively()
        }
    }

    /** Stop fences pack ownership before blocking on the renderer, so an old reload cannot apply or clear options. */
    fun `stop fences packs before blocking on the renderer`() = withClient { client, _ ->
        withChoicePack { _, options ->
            val reloadEntered = CountDownLatch(1)
            val resumeReload = CountDownLatch(1)
            val resumeRender = CountDownLatch(1)
            val probeApplied = AtomicInteger()
            val probe: () -> Unit = { probeApplied.incrementAndGet() }
            val failure: () -> Unit = {
                reloadEntered.countDown()
                check(resumeReload.await(30, SECONDS))
                throw IllegalStateException("old reload failed")
            }
            try {
                val session = createPlaySession().networked()
                session.network.state = ProtocolStates.PLAY
                session.state = PlaySessionStates.PLAYING
                client.connect(session, starter = {})
                awaitState(client, ClientStates.PLAYING)
                awaitPacks()
                PackService.reloadListeners.add(0, failure)
                PackService.reloadListeners.add(1, probe)
                PackService.run { PackService.reloads.reload() }
                assertTrue(reloadEntered.await(30, SECONDS))
                PackService.run { PackService.reloads.reload() }
                parkRenderer(client, resumeRender)
                val stopping = Thread { client.stop() }.apply { start() }
                until("stop to block on the renderer") { stopping.parked && PackService.ui === PackService.NOOP_UI }
                assertSame(client.context.session, session)
                resumeReload.countDown()
                awaitPacks()
                assertEquals(probeApplied.get(), 0, "fenced reload applied its listener")
                assertTrue(options.selectedPacks.contains("file/Choice"), "fenced reload cleared the user's pack options")
                assertTrue(stopping.isAlive, "stop finished before the renderer was released")
                resumeRender.countDown()
                stopping.join(30_000)
            } finally {
                resumeReload.countDown()
                resumeRender.countDown()
                PackService.reloadListeners.remove(failure)
                PackService.reloadListeners.remove(probe)
            }
        }
    }

    /** Teardown fences reloads and listeners without waiting for the renderer. */
    fun `uninstalling a client fences packs without waiting for the renderer`() = withClient { client, _ ->
        awaitPacks()
        val packs = PackService.ui as ClientPacks
        val listeners = PackService.reloadListeners.size
        val resume = CountDownLatch(1)
        parkRenderer(client, resume)
        try {
            background { packs.uninstall() }.get(20, SECONDS)
            assertSame(PackService.ui, PackService.NOOP_UI)
            assertEquals(PackService.reloadListeners.size, listeners - 1, "the reload listener was not removed")
        } finally {
            resume.countDown()
        }
    }

    /** A stopped client's reload snapshot cannot restart notifications. */
    fun `a blocked reload listener cannot restart notifications after stop`() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.KOREA)
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val block: () -> Unit = {
            blocked.countDown()
            check(resume.await(30, SECONDS))
        }
        try {
            withClient { client, _ ->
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
            }
        } finally {
            resume.countDown()
            PackService.reloadListeners.remove(block)
            Locale.setDefault(previousLocale)
        }
    }

    /** A reload queued by an old client must not run for the next one. */
    fun `a queued old reload cannot act for a client installed after a switch`() {
        val applied = AtomicInteger()
        val listener: () -> Unit = { applied.incrementAndGet() }
        val resume = CountDownLatch(1)
        try {
            withClient { first, _ ->
                val blocked = CountDownLatch(1)
                PackService.run {
                    blocked.countDown()
                    check(resume.await(30, SECONDS))
                }
                assertTrue(blocked.await(30, SECONDS))
                PackService.run { PackService.reloads.reload() }
                first.stop()
                withClient { _, _ ->
                    PackService.reloadListeners += listener
                    resume.countDown()
                    awaitPacks()
                    assertEquals(applied.get(), 0)
                }
            }
        } finally {
            resume.countDown()
            PackService.reloadListeners -= listener
        }
    }

    /** An old client's failing reload cannot abort or toast a second client. */
    fun `an old failing reload cannot abort or toast a second client`() {
        val blocked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val failure: () -> Unit = {
            blocked.countDown()
            check(resume.await(30, SECONDS))
            throw IllegalStateException("old reload failed")
        }
        try {
            withChoicePack { _, _ ->
                withClient { first, _ ->
                    PackService.reloadListeners.add(0, failure)
                    PackService.run { PackService.reloads.reload() }
                    assertTrue(blocked.await(30, SECONDS))
                    first.stop()
                    withClient { second, gui ->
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
                        assertNotNull(screen<TitleScreen>(gui))
                    }
                }
            }
        } finally {
            resume.countDown()
            PackService.reloadListeners.remove(failure)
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
            until("the session's connecting screen") { screen<ConnectScreen>(guiRenderer)?.session === next }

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

    /** Attaching rebuilds the GUI atlas from the session's assets; detaching restores the client's. */
    fun `attaching a session rebuilds the gui atlas from its assets`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val client = Client(profiles)
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            assertNull(gui.atlas[ButtonElement.ATLAS]?.get("normal"))

            session = createSession()
            val assets = AssetsLoader.createIntegrated(session.profiles.resources, session.version)
            assets.load()
            val memory = widgetAssets()
            memory.push(minecraft("textures/gui/sprites/hud/hotbar.png"), png(182, 22, 0xFF336699.toInt()))
            memory.push(minecraft("atlases/gui.json"), """{"sources":[{"type":"single","resource":"gui/sprites/hud/hotbar","sprite":"hud/hotbar"}]}""")
            assets += memory
            session::assets.forceSet(assets)
            session::error.forceSet(DataObserver(null))
            session.state = PlaySessionStates.LOADING

            client.enterPlay(session)
            assertSame(context.session, session)
            val normal = gui.atlas[ButtonElement.ATLAS]?.get("normal")
            assertNotNull(normal)
            assertTrue(normal!!.texture.uploaded)
            assertEquals(normal.texture.data.collect()[0].getRGBA(8, 0), RGBAColor(0x24, 0x53, 0x8B))
            val hotbar = HudSprites[gui, "hud/hotbar"]
            assertNotNull(hotbar)
            assertTrue(hotbar!!.texture.uploaded)
            assertEquals(hotbar.texture.data.collect()[0].getRGBA(8, 0), RGBAColor(0x33, 0x66, 0x99))

            client.leavePlay()
            assertSame(context.environment, client.environment)
            assertNull(gui.atlas[ButtonElement.ATLAS]?.get("normal"))
        } finally {
            session?.releaseAssets()
            client.stop()
        }
    }

    private fun png(width: Int, height: Int, color: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, color)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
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

            val session = createSession()
            val assets = AssetsLoader.createIntegrated(session.profiles.resources, session.version)
            assets.load()
            session::assets.forceSet(assets)
            session::error.forceSet(DataObserver(null))
            session.state = PlaySessionStates.LOADING
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context, 2)

            guiRenderer.gui.push(PauseMenu)
            awaitFrames(context, 2)
            val pause = screen<PauseMenu>(guiRenderer)
            assertNotNull(pause)
            assertTrue(menuButtonElements(pause!!).all { normalAtlas(it) == null })
            val beforeAtlas = guiRenderer.atlas
            val before = menuButtonElements(pause).map { normalAtlas(it) }

            replacement = ClientAssets.createIntegrated(client.profiles)
            replacement.assets += widgetAssets()
            client.applyEnvironment(replacement)
            awaitFrames(context, 2)

            assertSame(screen<PauseMenu>(guiRenderer), pause)
            assertNotSame(guiRenderer.atlas, beforeAtlas)
            val buttons = menuButtonElements(pause)
            for ((index, element) in buttons.withIndex()) {
                val after = normalAtlas(element)
                assertNotNull(after)
                assertNotSame(after, before[index])
            }
            assertEquals(guiRenderer.atlas[ButtonElement.ATLAS]!!["normal"]!!.texture.data.collect()[0].getRGBA(8, 0), RGBAColor(0x24, 0x53, 0x8B))
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    fun `game menu on a native multiplayer session offers disconnect`() = withClient { client, guiRenderer ->
        val context = client.context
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
    }

    fun `leaving through the game menu returns to the multiplayer screen`() = withClient { client, guiRenderer ->
        val context = client.context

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
    }

    /** Cancel and the disconnected screen's back return to the server list the join was made from, with its selection and LAN listener. */
    fun `cancel and back return to the same server list`() = withClient { client, gui ->
        val server = ServerData("Local", "127.0.0.1:25565")
        val lan = MultiplayerScreen::class.java.getDeclaredField("lan").apply { isAccessible = true }
        MultiplayerScreen.open(gui)
        val list = screen<MultiplayerScreen>(gui)!!
        val selected = list.entries.last()
        list.select(selected)
        val listener = lan.get(list)
        for (cancel in listOf(true, false)) {
            val session = createPlaySession()
            ServerConnector.connect(gui, server, starter = {}, fromList = true) { session }
            awaitScreen<ConnectScreen>(gui)
            if (cancel) {
                screen<ConnectScreen>(gui)!!.cancel()
            } else {
                session.state = PlaySessionStates.DISCONNECTED
                awaitScreen<DisconnectedScreen>(gui)
                screen<DisconnectedScreen>(gui)!!.back.submit()
            }
            awaitState(client, ClientStates.TITLE)
            awaitScreen<MultiplayerScreen>(gui)
            assertSame(screen<MultiplayerScreen>(gui), list)
            assertSame(list.selected, selected)
            assertSame(lan.get(list), listener)
        }
        gui.gui.pop()
        MultiplayerScreen.open(gui)
        assertNull(list.selected)
        assertNotSame(lan.get(list), listener)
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
            awaitState(client, ClientStates.DISCONNECTED)
            awaitFrames(context, 2)
            val disconnected = screen<DisconnectedScreen>(guiRenderer)
            assertNotNull(disconnected)
            assertEquals(disconnected!!.reasonText.message, "boom")
            assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
        } finally {
            client.stop()
        }
    }

    fun `the address is resolved off the calling thread behind a connecting screen that cancels it`() = withClient { client, gui ->
        val resolving = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val resolved = createPlaySession()
        val caller = Thread.currentThread()
        var thread: Thread? = null
        client.connect({
            thread = Thread.currentThread()
            resolving.countDown()
            check(resume.await(30, SECONDS))
            resolved
        }, starter = {})
        try {
            assertTrue(resolving.await(30, SECONDS))
            assertNotSame(thread, caller)
            awaitScreen<ConnectScreen>(gui)
            awaitFrames(client.context, 2)
            val connecting = screen<ConnectScreen>(gui)!!
            assertNull(connecting.session)
            assertEquals((connecting.status.text as ChatComponent).message, ScreenText.tr(client.context, "connect.connecting").message)
            connecting.cancel()
            awaitState(client, ClientStates.TITLE)
        } finally {
            resume.countDown()
        }
        until("the resolved session is discarded") { resolved.closed }
        assertNull(client.session)
        assertEquals(client.state, ClientStates.TITLE)
    }

    /** A join while the connecting screen shows is ignored, and a session handed to the ignored join is ended. */
    fun `a join while connecting is ignored`() = withClient { client, gui ->
        val first = createPlaySession()
        client.connect(first, starter = {})
        awaitScreen<ConnectScreen>(gui)
        var supplied = false
        client.connect({ supplied = true; createPlaySession() }, starter = {})
        val dropped = createPlaySession()
        var started = false
        client.connect(dropped, starter = { started = true })
        assertFalse(supplied)
        assertFalse(started)
        assertTrue(dropped.closed)
        assertEquals(dropped.state, PlaySessionStates.DISCONNECTED)
        assertFalse(first.closed)
        assertSame(client.session, first)
        awaitFrames(client.context, 2)
        assertSame(screen<ConnectScreen>(gui)?.session, first)
    }

    /** With multiplayer disallowed the disconnected screen leads to the title screen. */
    fun `a disconnect with multiplayer disallowed returns to the title screen`() = withClient { client, gui ->
        val disabled = ClientOptions.disableMultiplayer
        ClientOptions.disableMultiplayer = true
        try {
            val session = createPlaySession().networked(ServerData("Server", "127.0.0.1"))
            client.connect(session, starter = {})
            session.state = PlaySessionStates.DISCONNECTED
            awaitScreen<DisconnectedScreen>(gui)
            val disconnected = screen<DisconnectedScreen>(gui)!!
            assertEquals(disconnected.back.textElement.chatComponent.message, ScreenText.tr(client.context, "gui.toTitle").message)
            disconnected.back.submit()
            awaitState(client, ClientStates.TITLE)
            awaitFrames(client.context, 2)
            assertNotNull(screen<TitleScreen>(gui))
            assertNull(screen<MultiplayerScreen>(gui))
        } finally {
            ClientOptions.disableMultiplayer = disabled
        }
    }

    fun `a refused connection shows the disconnect screen`() = withClient { client, guiRenderer ->
        val context = client.context

        client.connect({ throw ConnectException("Connection refused") })
        awaitState(client, ClientStates.DISCONNECTED)
        awaitFrames(context, 2)
        val disconnected = screen<DisconnectedScreen>(guiRenderer)
        assertNotNull(disconnected)
        assertEquals(disconnected!!.reasonText.message, "Connection refused")
        assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
    }

    fun `a long offline name shows a friendly error instead of failing the packet`() = withClient { client, guiRenderer ->
        val account = OfflineAccount("a".repeat(17), null)
        val session = PlaySession(NetworkConnection(ServerAddress("127.0.0.1"), native = true), account, Versions[VersionLoader.VANILLA]!!, client.profiles)
        client.connect({ session }, starter = { it.connect() })
        awaitScreen<DisconnectedScreen>(guiRenderer)
        awaitFrames(client.context, 2)
        val disconnected = screen<DisconnectedScreen>(guiRenderer)!!
        assertEquals(disconnected.titleText.message, ScreenText.tr(client.context, "connect.failed").message)
        assertEquals(disconnected.reasonText.message, "Player name is too long (maximum 16 characters)")
        assertNull(disconnected.report)
    }

    fun `quick play titles connector failures but not login disconnects`() = withClient { client, guiRenderer ->
        val context = client.context

        client.connect({ throw ConnectException("Connection refused") }, quickPlay = true)
        awaitScreen<DisconnectedScreen>(guiRenderer)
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
        until("the session") { client.session === session }
        connection.state = ProtocolStates.LOGIN
        session.events.fire(KickEvent(session, ChatComponent.of("Not whitelisted")))
        session.state = PlaySessionStates.KICKED
        awaitState(client, ClientStates.DISCONNECTED)
        awaitFrames(context, 2)
        disconnected = screen<DisconnectedScreen>(guiRenderer)!!
        assertEquals(disconnected.titleText.message, "Couldn't connect to the server.")
        assertEquals(disconnected.reasonText.message, "Not whitelisted")
    }

    fun `a packet error while playing saves a report and offers the bug link`() = withClient { client, guiRenderer ->
        val context = client.context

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
    }

    /** A decode error in the network pipeline also saves a report and offers the bug link. */
    fun `a packet read error while playing saves a report and offers the bug link`() = withClient { client, guiRenderer ->
        val session = createPlaySession().networked(ServerData("Linked", "127.0.0.1:25565"))
        session.network::client.forceSet(NettyClient(session.network, session))
        session.serverLinks = listOfNotNull(ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://bugs.example")))
        client.connect({ session }, starter = {})
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        session.error = PacketReadException(IllegalStateException("bad bytes"))
        session.state = PlaySessionStates.ERROR
        awaitState(client, ClientStates.DISCONNECTED)
        awaitFrames(client.context, 2)
        val disconnected = screen<DisconnectedScreen>(guiRenderer)!!
        assertNotNull(disconnected.report)
        assertNotNull(disconnected.openReports)
    }

    /** The login packet has an error hook, which ends the session before the network pipeline does. */
    fun `a login packet that can not be read shows its specified reason`() = withClient { client, guiRenderer ->
        val session = createPlaySession().networked(ServerData("Broken", "127.0.0.1:25565"))
        val netty = NettyClient(session.network, session)
        session.network::client.forceSet(netty)
        client.connect({ session }, starter = {})
        until("the session") { client.session === session }
        session.network.state = ProtocolStates.PLAY
        val id = (0..0xFF).first { session.version.s2c[ProtocolStates.PLAY, it]?.name == "login" }
        val channel = EmbeddedChannel(PacketDecoder(netty), object : ChannelInboundHandlerAdapter() {
            @Deprecated("netty")
            override fun exceptionCaught(context: ChannelHandlerContext, cause: Throwable) = netty.handleError(cause)
        })
        channel.writeInbound(ArbitraryByteArray(0, 2, byteArrayOf(id.toByte(), 0)))
        awaitState(client, ClientStates.DISCONNECTED)
        awaitFrames(client.context, 2)
        assertEquals(screen<DisconnectedScreen>(guiRenderer)!!.reasonText.message, "Internal Exception: io.netty.handler.codec.DecoderException: Failed to decode packet 'clientbound/minecraft:login'")
    }

    /** A Realm's packet error goes back and still offers the report buttons. */
    fun `a realm packet error uses back and keeps the report buttons`() = withClient { client, guiRenderer ->
        val session = createPlaySession().apply { server = ServerData("Realm", "127.0.0.1:25565", ServerData.Kinds.REALM) }
        session.serverLinks = listOfNotNull(ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://bugs.example")))
        client.connect({ session }, starter = {})
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        session.error = PacketHandleException(IllegalStateException("bad packet"))
        session.state = PlaySessionStates.ERROR
        awaitState(client, ClientStates.DISCONNECTED)
        awaitFrames(client.context, 2)
        val disconnected = screen<DisconnectedScreen>(guiRenderer)!!
        assertEquals(menuButtons(disconnected), listOf("Reconnect", ScreenText.tr(client.context, "gui.report_to_server").message, ScreenText.tr(client.context, "gui.open_report_dir").message, ScreenText.tr(client.context, "gui.back").message))
    }

    /** A Realm's network pipeline error also keeps the report buttons. */
    fun `a realm packet read error keeps the report buttons`() = withClient { client, guiRenderer ->
        val session = createPlaySession().networked(ServerData("Realm", "127.0.0.1:25565", ServerData.Kinds.REALM))
        session.network::client.forceSet(NettyClient(session.network, session))
        session.serverLinks = listOfNotNull(ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://bugs.example")))
        client.connect({ session }, starter = {})
        session.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        session.error = PacketReadException(IllegalStateException("bad bytes"))
        session.state = PlaySessionStates.ERROR
        awaitState(client, ClientStates.DISCONNECTED)
        awaitFrames(client.context, 2)
        val disconnected = screen<DisconnectedScreen>(guiRenderer)!!
        assertNotNull(disconnected.report)
        assertNotNull(disconnected.openReports)
        assertEquals(menuButtons(disconnected).last(), ScreenText.tr(client.context, "gui.back").message)
    }

    /** A transfer to an invalid address stays on the plain transfer disconnect screen. */
    fun `a transfer to an invalid address shows no report buttons`() = withClient { client, gui ->
        val first = createPlaySession().networked(ServerData("First", "127.0.0.1"))
        first.network::client.forceSet(NettyClient(first.network, first))
        first.serverLinks = listOfNotNull(ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://bugs.example")))
        try {
            client.connect(first, starter = {})
            first.network.state = ProtocolStates.PLAY
            awaitScreen<ConnectScreen>(gui)
            transfer(first)
            awaitScreen<DisconnectedScreen>(gui)
            awaitFrames(client.context, 2)
            val disconnected = screen<DisconnectedScreen>(gui)!!
            assertEquals(disconnected.reasonText.message, ScreenText.tr(client.context, "disconnect.transfer").message)
            assertNull(disconnected.report)
            assertNull(disconnected.openReports)
        } finally {
            client.leavePlay()
        }
    }

    /** A Realm transfer whose new connection disconnects during login goes back without report buttons. */
    fun `a realm transfer failing during login goes back without report buttons`() = withClient { client, gui ->
        val first = createPlaySession().networked(ServerData("Realm", "127.0.0.1", ServerData.Kinds.REALM))
        first.serverLinks = listOfNotNull(ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://bugs.example")))
        val created = CompletableFuture<PlaySession>()
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            val next = event.session
            if ((next.connection as? NetworkConnection)?.transfer != true) return@listen
            next.serverLinks = first.serverLinks
            // Fail the starter during login with a packet handling error.
            next.established = true
            next.error = PacketHandleException(IllegalStateException("bad login packet"))
            created.complete(next)
        }
        try {
            client.connect(first, starter = {})
            first.network.state = ProtocolStates.PLAY
            awaitScreen<ConnectScreen>(gui)
            transfer(first, port = 25566)
            created.get(30, SECONDS)
            awaitScreen<DisconnectedScreen>(gui)
            awaitFrames(client.context, 2)
            val disconnected = screen<DisconnectedScreen>(gui)!!
            assertEquals(disconnected.titleText.message, ScreenText.tr(client.context, "connect.failed.transfer").message)
            assertNull(disconnected.report)
            assertNull(disconnected.openReports)
            assertEquals(menuButtons(disconnected).last(), ScreenText.tr(client.context, "gui.back").message)
        } finally {
            GlobalEventMaster.unregister(listener)
            client.leavePlay()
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

    private fun withClient(refresh: AccountRefresh = AccountRefresh(), test: (Client, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles(), accountRefresh = refresh)
        val previous = CLI.session
        val world = QuickPlayLog.world
        try {
            client.start(audio = false, assets = false)
            test(client, client.context.renderer[GUIRenderer]!!)
        } finally {
            if (client.state != ClientStates.QUITTING) client.stop()
            CLI.session = previous
            QuickPlayLog.world = world
        }
    }

    /** Holds the render thread in the last attach step, after the world was published, from [await] until closed. */
    private class CommitPause(client: Client, before: () -> Unit = {}, after: () -> Unit = {}) : AutoCloseable {
        private val paused = CountDownLatch(1)
        private val resume = CountDownLatch(1)

        init {
            val shader = (client.context.system as DummyRenderSystem).shader
            shader.onRemember = {
                shader.onRemember = null
                before()
                paused.countDown()
                check(resume.await(30, SECONDS))
                after()
            }
        }

        fun await() = assertTrue(paused.await(30, SECONDS))

        override fun close() = resume.countDown()
    }

    /** Runs [init] on the render thread before the next attach loads its entity models, and [postInit] once they are uploaded and the world is not drawn yet. */
    @Suppress("UNCHECKED_CAST")
    private fun duringAttach(client: Client, init: () -> Unit = {}, postInit: () -> Unit = {}) = client.rendering.runOnRenderThread {
        val manager = client.context.renderer
        val pending = manager.javaClass.getDeclaredField("pending").apply { isAccessible = true }.get(manager) as MutableCollection<Renderer>
        manager.register(object : Renderer {
            override val context = client.context
            override val framebuffer = null
            private var done = false

            override fun init(latch: AbstractLatch) {
                if (done) return
                done = true
                pending += object : Renderer {
                    override val context = client.context
                    override val framebuffer = null

                    override fun postInit(latch: AbstractLatch) = postInit()
                }
                init()
            }
        })
    }

    private fun parkRenderer(client: Client, resume: CountDownLatch) {
        val parked = CountDownLatch(1)
        client.context.queue += {
            parked.countDown()
            check(resume.await(30, SECONDS))
        }
        assertTrue(parked.await(30, SECONDS))
    }

    /** A network connection only the client observes: the session itself starts no handshake or socket. */
    private fun PlaySession.networked(server: ServerData? = null) = apply {
        this::connection.forceSet(NetworkConnection(ServerAddress("127.0.0.1"), native = true))
        this.server = server
    }

    private val PlaySession.network get() = connection as NetworkConnection

    private val Thread.parked get() = state != Thread.State.RUNNABLE && state != Thread.State.NEW

    /** Stop at transfer validation by default. */
    private fun transfer(session: PlaySession, port: Int = 65536) {
        val out = PlayOutByteBuffer(session)
        out.writeString("127.0.0.1")
        out.writeVarInt(port)
        out.writeVarInt(0)
        TransferS2CP(PlayInByteBuffer(out.toArray(), session)).handle(session)
    }

    /** Waits until the pack thread ran every task queued before and every task those queued in turn (leave, scheduled updates). */
    private fun awaitPacks() {
        val queue = (PackService::class.java.getDeclaredField("executor").apply { isAccessible = true }.get(PackService) as ThreadPoolExecutor).queue
        do {
            val drained = CountDownLatch(1)
            val idle = AtomicBoolean()
            PackService.run {
                idle.set(queue.isEmpty())
                drained.countDown()
            }
            assertTrue(drained.await(30, SECONDS))
        } while (!idle.get())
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

    /** Selects a user folder pack in the bound options for [test], then restores folder, selection and options. */
    private fun withChoicePack(test: (Path, AssetsC) -> Unit) {
        LibreBlockSIT.setup()
        PackService.init(createProfiles().resources)
        val options = (PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(PackService) as ResourcesProfile).assets
        val root = Files.createTempDirectory("choice-pack")
        val folder = PackService.folder
        val selected = PackService.repository.selectedIds
        val choices = options.selectedPacks.toList()
        val incompatible = options.incompatiblePacks.toList()
        try {
            val pack = testPack(Files.createDirectory(root.resolve("Choice")))
            PackService.folder = root
            PackService.refresh()
            PackService.repository.select(listOf("file/Choice"))
            options.selectedPacks += "file/Choice"
            test(pack, options)
        } finally {
            PackService.folder = folder
            PackService.refresh()
            PackService.repository.select(selected)
            options.selectedPacks.clear()
            options.selectedPacks.addAll(choices)
            options.incompatiblePacks.clear()
            options.incompatiblePacks.addAll(incompatible)
            root.toFile().deleteRecursively()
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
            val visible = ToastsElement::class.java.getDeclaredField("visible").apply { isAccessible = true }.get(layout) as List<*>
            val queue = ToastsElement::class.java.getDeclaredField("queue").apply { isAccessible = true }.get(layout) as List<*>
            result.set(visible.map { entry -> entry!!::class.java.getDeclaredField("toast").apply { isAccessible = true }.get(entry)!! } + queue.filterNotNull())
        })
        return result.get()
    }

    private fun systemToasts(gui: GUIRenderer): List<String> = packToasts(gui).filterIsInstance<ToastsElement.SystemToast>().map { it.title.message }

    private fun toastDismissed(gui: GUIRenderer, toast: Any): Boolean {
        val result = AtomicBoolean()
        check(gui.context.rendering.runOnRenderThread {
            result.set(runCatching { toast.javaClass.getDeclaredField("dismissed").apply { isAccessible = true }.getBoolean(toast) }.getOrDefault(false))
        })
        return result.get()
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
        val texture = png(200, 20, 0xFF24538B.toInt())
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

    /** Runs [task] on a thread of its own: with two processors the common pool has one worker, which a waiting task keeps from all others. */
    private fun background(task: () -> Unit): CompletableFuture<Void> = CompletableFuture.runAsync(task) { Thread(it, "Test background").apply { isDaemon = true }.start() }

    private fun until(what: String, condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    /** Waits until the render queue ran every task queued before, then for [frames] more frames, so screens those tasks pushed were prepared. */
    private fun awaitFrames(context: RenderContext, frames: Int) {
        val queued = SimpleLatch(1)
        context.queue += { queued.dec() }
        queued.await(30.seconds)
        val start = context.renderStats.totalFrames
        until("$frames frames") { context.renderStats.totalFrames >= start + frames }
    }

    private inline fun <reified T> awaitScreen(guiRenderer: GUIRenderer) = until(T::class.simpleName!!) { screen<T>(guiRenderer) != null }

    private fun awaitState(client: Client, state: ClientStates) = until("client state $state") { client.state == state }
}
