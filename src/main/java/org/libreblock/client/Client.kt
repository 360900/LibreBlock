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
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import io.netty.handler.timeout.ReadTimeoutException
import org.libreblock.assets.AssetsProgress
import org.libreblock.client.account.AccountRefresh
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.notifications.PeriodicNotifications
import org.libreblock.client.quickplay.QuickPlay
import org.libreblock.client.quickplay.QuickPlayJoin
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.client.resourcepack.ClientPacks
import org.libreblock.client.resourcepack.PackService
import org.libreblock.client.server.ServerConnector
import org.libreblock.config.SettingsNotices
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountAccess
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.chat.ChatNarrator
import org.libreblock.data.chat.signature.ChatDisconnectException
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialManager
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.narrator.NarratorWarning
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.JoinTimings
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderLoader.earlyAtlases
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.MissingAssetsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.account.MicrosoftAccountScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.listener.CallbackEventListener
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.netty.pipeline.ConfigurationHold
import org.libreblock.protocol.network.session.CookieStorage
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.ServerLink.Companion.find
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.network.session.play.TransferStates
import org.libreblock.protocol.network.session.status.StatusPingException
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.singleplayer.CrashKind
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerState
import org.libreblock.util.Cleanup
import org.libreblock.util.DNSUtil
import org.libreblock.util.MonotonicClock
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.EOFException
import java.io.File
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class Client(
    val profiles: SelectedProfiles = SelectedProfiles(),
    @Volatile var environment: RenderEnvironment = ClientAssets.createIntegrated(profiles),
    private val accountRefresh: AccountRefresh = AccountRefresh.DEFAULT,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()

    val rendering = Rendering(environment, this)
    val context get() = rendering.context

    lateinit var loop: RenderLoop
        private set

    /** Guards [state], [current] and [onPlay]. Never held while calling into a session or waiting for another thread. */
    private val lock = Any()

    @Volatile
    var state: ClientStates = ClientStates.BOOTING
        private set

    /** The latest connect request; only it can own a session. */
    @Volatile
    private var current: Connection? = null
    val session: PlaySession? get() = current?.session
    private var onPlay: Pair<PlaySession, () -> Unit>? = null

    private val tasksThread = AtomicReference<Thread?>()

    /** Attaches, detaches and disconnects in order, off the render thread and the shared pool. Its idle thread must not keep the client. */
    private val tasks = sessionTasks(tasksThread)
    private var packs: ClientPacks? = null

    /** Loads ahead of the next join; idle only behind a menu. */
    val preload = JoinPreload { profiles, version ->
        ModelLoader.loadClasses()
        SessionPreload(profiles, version, loadAtlases = { context.earlyAtlases(it, profiles, ::unwanted) }).start()
    }
    private var preloads = false

    init {
        context.textures.early = ::earlyAtlases
    }

    /** Nobody used the menu for [PRELOAD_KEPT] */
    @Volatile
    private var away = false
    private val shutdownPrepared = CountDownLatch(1)
    private val shutdownFinished = AtomicBoolean()

    /** Holds the observers of the selected account and the window apart from the session observers, until [stop]. */
    private val accountObserver = object : ObserverOwner {
        override val heldObservers = ObserverOwner.holder()
    }

    /** Spec other/gaps-9 Part 3. */
    val notifications = PeriodicNotifications({ title, message, argument ->
        context.queue += { gui()?.systemToast(ScreenText.tr(context, title, argument), ScreenText.tr(context, message, argument)) }
    })

    // Written on the render thread only.
    @Volatile
    private var pendingEnvironment: RenderEnvironment? = null

    /** The startup asset load, until the first connection takes the title over. */
    @Volatile
    private var startup: AssetsProgress? = null

    /** Run-once guard for leaving the startup title. */
    @Volatile
    private var startupFinished = false

    fun start(audio: Boolean = true, assets: Boolean = true, boot: AbstractLatch? = null) {
        MonotonicClock.unfreeze()
        ClientCrashes.created = System.currentTimeMillis()
        state = ClientStates.BOOTING
        AccountAccess.of(profiles.account.selected)
        // The session join at login never refreshes the token, so the selected account's token is kept fresh in the background.
        profiles.account::selected.observe(accountObserver, instant = true) {
            synchronized(lock) { if (state != ClientStates.QUITTING) accountRefresh.watch(it) }
            SocialManager.CLIENT.use(it)
        }
        GameOptionsManager.boot(profiles) { session?.settingsManager?.sendClientSettings() }
        context.bootProgress = boot
        rendering.start(SimpleLatch(1), audio = audio)
        loop = rendering.awaitStarted()
        val narrator = context.narrator
        val confirmed = NarratorWarning.confirm(narrator.mode, narrator.backend.active, failed = {
            Log.log(LogMessageType.GENERAL, LogLevels.FATAL) { "The text-to-speech library could not be started, and the question whether to continue can not be shown: $it" }
            ShutdownWatchdog.code = 1
        })
        if (!confirmed) {
            stop()
            return
        }

        val progress = if (assets) AssetsProgress() else null
        synchronized(lock) {
            if (state == ClientStates.QUITTING) return
            packs = ClientPacks(this).also { it.install() }
            context.window::iconified.observe(accountObserver) { if (it) tasks.execute { preload.clear() } else prepareJoin() }
            startup = progress
            startupFinished = false
            context.assetsProgress = progress
            state = ClientStates.TITLE
        }
        openTitle()
        if ((boot?.count ?: 0) > 0 || progress != null) startupOverlay(boot, progress)

        if (progress != null) {
            preloads = true
            loadAssets(progress)
        } else {
            GameOptionsManager.finishStartup()
        }
        watchNotices()
    }

    /** A second try to load missing assets unloads the toasts: with that still to come, [leaveStartup] shows the notices. */
    private fun watchNotices() = afterStartup { if (state != ClientStates.TITLE || environment.assets.missing == null) showNotices() }

    private fun showNotices() = SettingsNotices.attach(::showNotice)

    private fun loadAssets(progress: AssetsProgress) {
        val initial = environment
        val profiles = initial.profiles
        val packs = packs
        val options = GameOptionsManager.options
        // A connection, a newer environment, progress, profile, options file or pack owner takes over from this startup.
        val selection = PackService.Startup(profiles.resources) {
            startup === progress && context.assetsProgress === progress && environment === initial && context.environment === initial &&
                initial.profiles === profiles && PackService.ui === packs && GameOptionsManager.options === options
        }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            try {
                val loaded = ClientAssets.loadVersion(profiles, progress, selection, ::checkPacks)
                val fonts = loaded?.let { context.prepareFonts(it.assets) }
                val atlas = loaded?.let { gui()?.prepareAtlas(it.assets) }
                val language = loaded?.let { ScreenText.prepareClient(it.assets, profiles.eros.general.language) }
                var installed = false
                // closed unless the install uploaded it: a superseded startup, a stopped render loop or a failed install drop it
                fonts.use {
                    rendering.runOnRenderThread {
                        if (!selection.commit()) return@runOnRenderThread
                        if (loaded != null) {
                            installEnvironment(loaded, fonts, atlas, language)
                            installed = true
                        }
                        selection.finish(loaded != null)
                    }
                }
                if (!installed) loaded?.assets?.let(ClientAssets::discard)
                if (state != ClientStates.QUITTING && context.assetsProgress === progress) {
                    if (GameOptionsManager.options === options) GameOptionsManager.finishStartup()
                    reloadNotifications()
                }
            } finally {
                progress.finish()
            }
        }
    }

    /** Makes what the next join needs already now, where a pack that can not be used is noticed. */
    private fun checkPacks(): Throwable? {
        val failure = preload.check(profiles, Versions[VersionLoader.VANILLA] ?: return null)
        if (session != null || context.window.iconified) preload.clear() // as in prepareJoin
        return failure
    }

    fun applyEnvironment(environment: RenderEnvironment) {
        // installed right away without a session: its fonts are built here, the render thread only uploads them
        val installs = context.session == null && context.preparing == null && Thread.currentThread() !== context.thread
        val fonts = if (installs) context.prepareFonts(environment.assets) else null
        val atlas = if (installs) gui()?.prepareAtlas(environment.assets) else null
        val language = if (installs) ScreenText.prepareClient(environment.assets, this.environment.profiles.eros.general.language) else null
        // closed unless the install uploaded it: quitting, a queued environment or a stopped render loop do not use it
        val applied = fonts.use {
            rendering.runOnRenderThread {
                when {
                    state == ClientStates.QUITTING -> environment.assets.unload()
                    context.session != null || context.preparing != null -> {
                        pendingEnvironment?.takeIf { it !== environment }?.assets?.unload()
                        pendingEnvironment = environment
                        val gui = context.renderer[GUIRenderer]
                        val sessionEnvironment = context.environment
                        context.environment = environment
                        try {
                            gui?.reloadAtlas()
                        } finally {
                            context.environment = sessionEnvironment
                        }
                    }
                    else -> installEnvironment(environment, fonts, atlas, language)
                }
            }
        }
        if (!applied) environment.assets.unload()
    }

    private fun installEnvironment(environment: RenderEnvironment, fonts: RenderContext.PreparedFonts?, atlas: AtlasManager?, language: ScreenText.ClientLoad?) {
        pendingEnvironment?.takeIf { it !== environment }?.assets?.unload()
        pendingEnvironment = null
        val previous = this.environment
        environment.profiles = previous.profiles
        environment.account = environment.profiles.account.selected
        this.environment = environment
        rendering.environment = environment
        context.environment = environment
        language?.let(ScreenText::applyClient)
        context.models.updateEnvironment()
        val gui = context.renderer[GUIRenderer]
        var failure: Exception? = null
        try {
            try {
                if (fonts == null) context.reloadFonts() else context.reloadFonts(fonts)
            } catch (error: Exception) {
                failure = error
            }
            if (state == ClientStates.TITLE) {
                gui?.unload()
                gui?.reloadAtlas(atlas)
                gui?.gui?.open(TitleScreen)
            } else {
                gui?.reloadAtlas(atlas)
            }
        } finally {
            previous.assets.unload()
        }
        failure?.let { context.reloadFailed(it) }
    }

    /** Reads the notifications for the host region from the client's resources. */
    fun reloadNotifications() {
        val list = PeriodicNotifications.list(PeriodicNotifications.load(environment.assets))
        synchronized(lock) { if (state != ClientStates.QUITTING) notifications.reload(list) }
    }

    private fun applyPendingEnvironment() {
        if (pendingEnvironment == null || state == ClientStates.QUITTING) return
        rendering.runOnRenderThread {
            if (context.session == null && context.preparing == null) pendingEnvironment?.let(::applyEnvironment)
        }
    }

    /** Runs [action] once the startup assets are in place, like quick play: a connection drops a startup load that still runs, and the title would keep the integrated assets. */
    fun afterStartup(action: () -> Unit) {
        val progress = startup ?: return action()
        progress.onFinish { if (state != ClientStates.QUITTING) action() }
    }

    /** [serverList]: a quick play join that returns to the server list. [fromList]: joined from the server list on the screen stack, which a return reopens as it was. */
    fun connect(supplier: () -> PlaySession, starter: (PlaySession) -> Unit = { it.connect() }, quickPlay: Boolean = false, serverList: Boolean = false, fromList: Boolean = false) = resolve(supplier, starter, quickPlay, serverList, fromList, null)

    private fun resolve(supplier: () -> PlaySession, starter: (PlaySession) -> Unit, quickPlay: Boolean, serverList: Boolean, fromList: Boolean, after: Connection?) {
        val conn = Connection(quickPlay, serverList)
        conn.retry = { resolve(supplier, starter, quickPlay, serverList, fromList, it) }
        conn.parent = fromList
        if (!begin(conn, after)) return
        rendering.runOnRenderThread {
            gui()?.let { conn.screen = ConnectScreen.open(it, null, onCancel = { cancel(conn, conn.session?.let { session -> session.server != null } ?: true) }) }
        }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            val session = try {
                supplier()
            } catch (error: Throwable) {
                if (live(conn)) fail(conn, error)
                return@ThreadPoolRunnable
            }
            connect(conn, session, starter)
        }
    }

    fun connect(session: PlaySession, retry: (() -> Unit)? = null, starter: (PlaySession) -> Unit = { it.connect() }, quickPlay: Boolean = false, serverList: Boolean = false, fromList: Boolean = false) {
        val conn = Connection(quickPlay, serverList, retry?.let { { _ -> it() } })
        conn.parent = fromList
        if (!begin(conn)) {
            // Ignored while another connection is in progress: the caller's session goes unused.
            ignoreAll { session.terminate() }
            ignoreAll { session.releaseAssets() }
            return
        }
        connect(conn, session, starter)
    }

    /** Makes [conn] current; with [after], only while that one still is. */
    private fun begin(conn: Connection, after: Connection? = null): Boolean = synchronized(lock) {
        if (after != null && (current !== after || state == ClientStates.QUITTING)) return false
        if (after == null && state == ClientStates.CONNECTING && (current?.session != null || current?.preparing == true)) return false
        check(state != ClientStates.BOOTING && state != ClientStates.QUITTING) { "The client is not running" }
        check(current?.session == null) { "A session is already connecting" }
        current = conn
        startup = null
        state = ClientStates.CONNECTING
        true
    }

    private fun connect(conn: Connection, session: PlaySession, starter: (PlaySession) -> Unit) {
        if ((session.connection as? NetworkConnection)?.transfer == true) conn.transfer = true
        if (!live(conn)) {
            discard(session)
            return
        }
        rendering.hold(session)
        session.chat.narrator.speaker = ChatNarrator.Speaker(context.narrator::speak)
        // Hooked before publication, so a release always finds the hooks; until then they ignore the session.
        conn.kickListener = session.events.listen<KickEvent> {
            conn.reason = it.reason
            conn.sessionExpired = it.sessionExpired
        }
        val transfer: (String, Int, Map<String, String>) -> Unit = { host, port, properties ->
            // Taken in the transfer's own phase, before a later packet could change them.
            val keep = (session.connection as? NetworkConnection)?.lastState == ProtocolStates.PLAY
            val cookies = session.cookies.copy()
            // Replies sent before the transfer still leave in the old phase; the old connection is closed before the next one starts.
            session.connection.handOff()
            withdraw(conn, keep)?.let { tasks.execute { transfer(conn, it, cookies, host, port, properties) } }
        }
        conn.transferHandler = transfer
        session.transferHandler = transfer
        session.worldPreparation = { prepareWorld(conn, session, it) }
        session::transfer.observe(conn) { if (it == TransferStates.CANCELLED) transferCancelled(conn, session) }
        (session.connection as? NetworkConnection)?.let { connection ->
            connection::active.observe(conn, instant = true) { if (it) conn.connected = true else if (conn.connected) end(conn) }
            connection::state.observe(conn, instant = true) { if (it == ProtocolStates.CONFIGURATION || it == ProtocolStates.PLAY) conn.configured = true }
        }
        session::error.observe(conn) { if (it != null && !fatal(conn, it)) end(conn) }
        session::state.observe(conn) { onState(conn, it) }

        val timings = JoinTimings()
        val published = synchronized(lock) {
            (current === conn && state != ClientStates.QUITTING).also {
                if (!it) return@also
                conn.timings = timings
                conn.session = session
                conn.preparing = false
                context.joinTimings = timings
                context.connecting = session
            }
        }
        if (!published) {
            unhook(conn, session)
            if (current?.session !== session) discard(session)
            return
        }
        preload.clear() // the session has its own
        // What changed while hooking up.
        session.error?.let { if (!fatal(conn, it)) end(conn) }
        if (conn.connected && (session.connection as? NetworkConnection)?.active == false) end(conn)
        onState(conn, session.state)
        session.server?.let { QuickPlayLog.world = QuickPlayLog.WorldData(QuickPlayLog.Type.MULTIPLAYER, it.ip, it.name) }

        session.social.manager.use(session.account)
        if (SingleplayerSessions.manager(session) == null && session.secureChat.signing) session.social.requestBlocked(session.account)

        PackService.run {
            if (!owns(conn)) return@run
            PackService.bind(session)
            // Starts behind any queued leave of the previous connection (data/resource-packs 53-54).
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
                if (!owns(conn)) return@ThreadPoolRunnable
                try {
                    starter(session)
                } catch (error: Throwable) {
                    if (fatal(conn, error)) return@ThreadPoolRunnable
                    if (session.error == null) session.error = error
                    end(conn)
                }
            }
        }
        context.queue += {
            if (owns(conn) && state == ClientStates.CONNECTING) gui()?.let {
                val existing = conn.screen
                if (existing != null && it.gui.screens.any { screen -> screen === existing }) {
                    existing.bind(session)
                } else {
                    conn.screen = ConnectScreen.open(it, session, conn.transfer, { cancel(conn, session.server != null) }, keepParent = conn.transfer)
                }
            }
        }
    }

    private fun onState(conn: Connection, value: PlaySessionStates) {
        val session = conn.session ?: return
        when {
            // the terrain loads behind the connecting screen, so the world is drawn from the login on
            value == PlaySessionStates.SPAWNING -> if (context.session !== session) {
                conn.timings?.mark("login")
                conn.spawned.countDown()
                if (!conn.prepares) tasks.execute { attach(conn) }
            }
            // never block the observer lock on the render thread
            value == PlaySessionStates.PLAYING -> {
                conn.configured = true
                conn.timings?.mark("loaded")
                conn.spawned.countDown()
                tasks.execute { attach(conn) }
            }
            value.disconnected -> end(conn)
        }
    }

    /** The session ended: [conn] gives it up at once, so no attach can still publish it, and disconnects in order. */
    private fun end(conn: Connection) {
        val session = conn.session ?: return
        // A transfer has its own handler; a fatal error kind crashes instead.
        if (session.transferring || session.error?.let(ClientCrashes::fatalKind) == true) return
        if (withdraw(conn) != null) tasks.execute { disconnected(conn, session) }
    }

    /** A transfer that will never run leaves the session to whatever ended it, decided once with the error recorded first. */
    private fun transferCancelled(conn: Connection, session: PlaySession) {
        val error = session.error
        if (error != null) {
            if (!fatal(conn, error)) end(conn)
            return
        }
        if (session.state.disconnected || conn.connected && (session.connection as? NetworkConnection)?.active == false) end(conn)
    }

    /** Gives up the session of [conn] without blocking; [keep] keeps the server packs of a transfer during play. */
    private fun withdraw(conn: Connection, keep: Boolean = false): PlaySession? {
        val session = synchronized(lock) {
            val session = conn.session ?: return null
            conn.session = null
            if (onPlay?.first === session) onPlay = null
            if (context.connecting === session) context.connecting = null
            session
        }
        dropHold(conn)
        conn.timings?.let {
            it.ready = false
            context.clearJoin(it)
        }
        PackService.leave(session, keep)
        return session
    }

    private fun owns(conn: Connection) = conn.session != null

    /** The first configuration is finished: the server's registries, tags and packs are here, and it places the player in the world once it got the answer. So the world is prepared before [finish]. */
    private fun prepareWorld(conn: Connection, session: PlaySession, finish: () -> Unit) {
        val network = (session.connection as? NetworkConnection)?.client
        if (network == null || conn.session !== session || conn.prepares || context.session === session) return finish()
        conn.timings?.mark("configured")
        val hold = network.hold { session.ticker.exclusive(finish) } ?: return finish()
        conn.prepares = true
        conn.hold = hold
        // given up meanwhile
        if (!owns(conn)) return dropHold(conn)
        tasks.execute { attach(conn) }
    }

    /** The hold refers to the session, which [conn] outlives. */
    private fun dropHold(conn: Connection) {
        conn.hold?.drop()
        conn.hold = null
    }

    /** The world is prepared: lets the server place the player, which the world is drawn with. */
    private fun awaitSpawn(conn: Connection) {
        val hold = conn.hold ?: return
        hold.release()
        while (owns(conn) && !conn.spawned.await(SPAWN_POLL, TimeUnit.MILLISECONDS)) Unit
    }

    private fun attach(conn: Connection) {
        val session = conn.session ?: return
        // Owned again while the renderer still shows it: nothing to load.
        if (context.session === session) {
            rendering.runOnRenderThread { attached(conn) }
            return
        }
        try {
            if (rendering.attachSession(session, conn.timings, { attached(conn) }, { awaitSpawn(conn) }) { !owns(conn) }) return
            // Still owned yet not attached: its assets were released, the connection ended.
            end(conn)
        } catch (error: Throwable) {
            if (!owns(conn) || fatal(conn, error)) return
            Log.log(LogMessageType.RENDERING, LogLevels.FATAL) { "Could not load the world: ${error.stackTraceToString().trimEnd()}" }
            conn.reason = errorReason(conn, session, error)
            withdraw(conn)?.let { disconnected(conn, it) }
        } finally {
            if (context.session == null) ignoreAll { applyPendingEnvironment() }
        }
    }

    /** Runs on the render thread in the last attach step; a release that won meanwhile makes it undo the attach. */
    private fun attached(conn: Connection): Boolean {
        val session = conn.session ?: return false
        // The world loads behind the connecting screen, which keeps its Cancel button and status until the session plays; that state attaches again.
        // A health packet can kill the player between the end of the load and this step.
        if (conn.timings != null && !conn.entered && session.state != PlaySessionStates.PLAYING && session.state != PlaySessionStates.DEAD) {
            gui()?.let { TerrainScreen.cover(it, session) }
            return synchronized(lock) { state != ClientStates.QUITTING && conn.session === session }
        }
        // ui/screens 7, 28 and ui/multiplayer-realms 7.5: keep a reconfiguration above the connecting screen.
        val gui = gui()?.gui
        if (conn.timings == null) {
            gui?.clear()
            gui?.openNoScreen()
        } else {
            val connecting = gui?.screens?.filterIsInstance<ConnectScreen>()?.firstOrNull { it.session === session }
            if (connecting != null) {
                if (connecting.transfer) {
                    gui.rearrange { stack ->
                        val index = stack.indexOfFirst { (it as? LayoutedGUIElement<*>)?.layout === connecting }
                        if (index >= 0) while (stack.size > index) stack.removeAt(stack.lastIndex)
                    }
                    if (gui.elementOrder.isEmpty()) gui.openNoScreen()
                } else {
                    connecting.close()
                }
            }
            conn.screen = null
        }
        // Screen callbacks can leave the session, so they run before the lock.
        val action = synchronized(lock) {
            if (state == ClientStates.QUITTING || conn.session !== session) return false
            state = ClientStates.PLAYING
            conn.timings?.ready = true
            onPlay?.takeIf { it.first === session }?.second?.also { onPlay = null }
        }
        action?.invoke()
        return true
    }

    /** Attaches [session] without a connection flow; off the render thread this waits for the attach. */
    fun enterPlay(session: PlaySession) {
        // Only a session left cleanly can be attached again.
        if (session.error != null || session.transferring || session.state.disconnected && session.state != PlaySessionStates.DISCONNECTED) return
        val conn = synchronized(lock) {
            current?.takeIf { it.session === session } ?: Connection().also {
                check(begin(it)) { "A session is already connecting" }
                it.session = session
            }
        }
        conn.entered = true
        val attaching = tasks.submit(Runnable { attach(conn) })
        if (waits) attaching.get()
    }

    /** Runs [action] on the render thread once [session] is attached and playing. */
    fun whenPlaying(session: PlaySession, action: () -> Unit) {
        synchronized(lock) { if (this.session.let { it == null || it === session }) onPlay = session to action }
    }

    /** Lets go of the hosted world while its server restarts and opens a screen with [open]; the restarted world joins through [connect] again. */
    fun suspendPlay(open: (GUIRenderer) -> Unit) {
        if (returnToMenu(current)) rendering.runOnRenderThread { if (state == ClientStates.TITLE) gui()?.let { it.gui.clear(); open(it) } }
    }

    private fun transfer(conn: Connection, session: PlaySession, cookies: CookieStorage, host: String, port: Int, properties: Map<String, String>) {
        teardown(conn, session)
        val next = Connection(conn.quickPlay, conn.serverList, conn.retry) // the destination may need the cookies of the first server: reconnect there
        next.transfer = true
        next.parent = conn.parent
        next.preparing = true
        if (!begin(next, conn)) return
        try {
            AddressBuilder.validateTransfer(host, port)
        } catch (error: Throwable) {
            next.preparing = false
            report(conn, session, error)
            return showDisconnected(next, DisconnectMessages.title(transfer = false, configured = true, context = context), ScreenText.tr(context, "disconnect.transfer"), session.server != null, realm = session.server?.isRealm == true)
        }
        val previous = session.connection as? NetworkConnection
        val native = previous?.native ?: false
        val serverProtocol = previous?.serverProtocol ?: ProtocolDefinition.PROTOCOL_VERSION
        val server = session.server
        val seen = session.tabList.exclusive { session.tabList.seen.toMap() }
        val socialSeen = session.social.seen.toMap()
        val environment = session.world.environment
        val account = session.account
        val version = session.version
        val profiles = session.profiles
        val oldScreen = conn.screen
        if (!openTransferScreen(next, oldScreen, server != null)) {
            next.preparing = false
            returnToMenu(next)
            return
        }
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            var loading: SessionPreload? = null
            val replacement = try {
                if (!live(next)) return@ThreadPoolRunnable
                loading = preload.take(profiles, version)
                val address = DNSUtil.resolveTransfer(host, port).firstOrNull() ?: throw UnknownHostException(host)
                if (!live(next)) return@ThreadPoolRunnable loading.close()
                val protocol = ServerConnector.transferProtocol(host, port, serverProtocol)
                if (!live(next)) return@ThreadPoolRunnable loading.close()
                val connection = NetworkConnection(address, native, host, properties, transfer = true, transferPort = port, serverProtocol = protocol)
                PlaySession(connection, account, version, profiles, cookies, loading).apply {
                    this.server = server
                    tabList.exclusive { tabList.seen += seen }
                    social.seen += socialSeen
                    world.environment.follow(environment)
                }
            } catch (error: Throwable) {
                loading?.close()
                if (live(next)) {
                    next.preparing = false
                    fail(next, error, transfer = true, server = server != null, realm = server?.isRealm == true)
                }
                return@ThreadPoolRunnable
            }
            if (!live(next)) {
                discard(replacement)
                return@ThreadPoolRunnable
            }
            connect(next, replacement) { it.connect() }
        }
    }

    private fun live(conn: Connection) = synchronized(lock) { current === conn && state == ClientStates.CONNECTING && conn.session == null }

    private fun discard(session: PlaySession) {
        ignoreAll { session.terminate() }
        ignoreAll { session.releaseAssets() }
    }

    private fun openTransferScreen(conn: Connection, old: ConnectScreen?, server: Boolean): Boolean {
        var opened = false
        rendering.runOnRenderThread {
            val gui = gui() ?: return@runOnRenderThread
            if (old != null) gui.gui.remove(old)
            if (gui.gui.screens.any { it is ConnectScreen }) {
                Log.log(LogMessageType.GENERAL, LogLevels.ERROR) { "Can not start a transfer while a connecting screen is open" }
                return@runOnRenderThread
            }
            conn.screen = ConnectScreen.open(gui, null, transfer = true, onCancel = { cancel(conn, server) }, keepParent = true)
            opened = true
        }
        return opened
    }

    private fun disconnected(conn: Connection, session: PlaySession) {
        // A hosted world whose server ended returns to the menu with a short reason; that is no fault of the connection, so no report either.
        val lockClosed = SingleplayerSessions.manager(session)?.difficultyLockClosed == true
        val lost = if (!lockClosed && conn.reason == null) lostWorld(session) else null
        val error = session.error.takeUnless { lockClosed || lost != null }
        val reason = when {
            lockClosed -> {
                conn.retry = null
                ScreenText.tr(context, "singleplayer.difficulty_lock.closed")
            }
            lost?.error?.kind == CrashKind.DISK_SPACE -> {
                conn.retry = null
                ScreenText.tr(context, CrashKind.DISK_SPACE_TEXT)
            }
            lost != null -> ScreenText.tr(context, if (lost.crash != null) SERVER_LOST else SERVER_LOST_NO_LOG)
            else -> error?.let { errorReason(conn, session, it) } ?: conn.reason ?: DisconnectMessages.reason(if ((session.connection as? NetworkConnection)?.ended == true) EOFException() else null, context)
        }
        val report = error?.let { report(conn, session, it) }
        teardown(conn, session)
        val transfer = (session.connection as? NetworkConnection)?.transfer == true
        val title = DisconnectMessages.title(transfer, conn.configured, conn.quickPlay && !conn.connected, context)
        val realm = session.server?.isRealm == true
        // A Realm's disconnect screen offers Back instead of the server list button. The report buttons appear only with a report, and report() writes none before configuration, so a failed Realm transfer during login gets none.
        // Only a kick for a refused session token offers Sign in again, not the account's expired state, which a failed background refresh also sets.
        val expired = session.account.takeIf { error == null && conn.sessionExpired }
        showDisconnected(conn, title, reason, session.server != null, report, realm, expired)
    }

    /** The hosted world of [session] if it lost its server. A failing check is logged; a world it still recorded as crashed counts as lost. */
    private fun lostWorld(session: PlaySession): SingleplayerManager? {
        val manager = SingleplayerSessions.manager(session) ?: return null
        val lost = try {
            manager.serverLost()
        } catch (error: Exception) {
            Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Could not check whether the hosted world's server crashed" }
            Log.log(LogMessageType.NETWORK, LogLevels.WARN) { error }
            manager.state == SingleplayerState.CRASHED
        }
        return manager.takeIf { lost }
    }

    private fun showDisconnected(conn: Connection, title: ChatComponent, reason: ChatComponent, server: Boolean, report: Report? = null, realm: Boolean = false, expired: Account? = null) {
        synchronized(lock) {
            if (current !== conn || state == ClientStates.QUITTING) return
            state = ClientStates.DISCONNECTED
        }
        prepareJoin()
        conn.screen = null // closed below, and refers to the session
        val toList = server && !conn.toTitle && AccountAccess.of(profiles.account.selected).tooltip() == null
        val label = if (!toList) "gui.toTitle" else if (realm) "gui.back" else "gui.toMenu"
        context.queue += screen@{
            val gui = gui() ?: return@screen
            if (current !== conn || state != ClientStates.DISCONNECTED || (gui.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is OutOfMemoryScreen) return@screen
            DisconnectedScreen.open(gui, title, reason, ScreenText.tr(context, label), conn.retry?.let { { retry(conn) } }, report?.link, report?.file?.parentFile?.toPath(), expired?.let { { signInAgain(conn, it, toList) } }) {
                if (returnToMenu(conn)) {
                    if (toList) openMultiplayer(conn.parent) else openTitle()
                }
            }
        }
    }

    /**
     * Sign in again on the disconnected screen: a quiet token refresh first, which reconnects (or goes back) when it works; the sign-in screen only when the account service refused it.
     * An unreachable account service keeps the account and the screen, and the background refresh tries again later.
     */
    private fun signInAgain(conn: Connection, account: Account, toList: Boolean) {
        val started = accountRefresh.refreshNow(account) { working ->
            val offline = !working && account.state == AccountStates.OFFLINE
            rendering.runOnRenderThread {
                if (current !== conn || state != ClientStates.DISCONNECTED) return@runOnRenderThread
                when {
                    offline -> accountToast("account.refresh.offline")
                    !working -> if (returnToMenu(conn)) openSignIn()
                    conn.retry != null -> retry(conn)
                    returnToMenu(conn) -> if (toList) openMultiplayer(conn.parent) else openTitle()
                }
            }
        }
        if (!started) rendering.runOnRenderThread { accountToast("account.refresh.running") }
    }

    private fun showNotice(notice: SettingsNotices.Notice) {
        context.queue += {
            val language = IntegratedLanguage.LANGUAGE
            gui()?.systemToast(language.forceTranslate(libreblock("${notice.key}.title")), language.forceTranslate(libreblock("${notice.key}.message"), notice.detail), long = true)
        }
    }

    private fun accountToast(key: String) {
        gui()?.systemToast(ScreenText.tr(context, "$key.title"), ScreenText.tr(context, "$key.message"))
    }

    private fun fail(conn: Connection, error: Throwable, transfer: Boolean = false, server: Boolean = true, realm: Boolean = false) {
        val reason = DisconnectMessages.joinFailed(error)
        Log.log(LogMessageType.NETWORK, LogLevels.WARN) { if (reason != null) "Can not connect${generateSequence(error) { it.cause }.firstOrNull { it is UnknownHostException }?.message?.let { " to $it" } ?: ""}: $reason" else error }
        showDisconnected(conn, DisconnectMessages.title(transfer, false, conn.quickPlay, context), DisconnectMessages.connectFailed((error as? StatusPingException)?.cause ?: error, context = context), server, realm = realm)
    }

    /** Writes a disconnection report for packet handling errors and internal exceptions once configuration or play was reached. */
    private fun report(conn: Connection, session: PlaySession, error: Throwable): Report? {
        val pipeline = (session.connection as? NetworkConnection)?.client != null && generateSequence(error) { it.cause }.none { it is ReadTimeoutException || it is ConnectException || it is UnknownHostException || it is NoRouteToHostException }
        if (error !is PacketHandleException && !pipeline) return null
        if (!conn.configured || !DisconnectMessages.reportable(error)) return null
        return Report(DisconnectReport.save(session, error), session.serverLinks.find(ServerLink.REPORT_BUG)?.uri)
    }

    /** A fatal error kind of the session this client holds goes to the main loop; one of a session already left is dropped. */
    private fun fatal(conn: Connection, error: Throwable) = ClientCrashes.fatalKind(error) && (!owns(conn) || ClientCrashes.forward(error))

    private fun errorReason(conn: Connection, session: PlaySession, error: Throwable): ChatComponent {
        generateSequence(error) { it.cause }.filterIsInstance<ChatDisconnectException>().firstOrNull()?.let { chat ->
            return runCatching { session.language.forceTranslate(minecraft(chat.reason), data = *chat.arguments) }.getOrElse { ChatComponent.of(chat.reason) }
        }
        val connection = session.connection as? NetworkConnection
        val login = connection != null && connection.lastState == ProtocolStates.LOGIN
        return if (conn.connected || error is PacketHandleException) DisconnectMessages.reason(error, context, login) else connection?.let { DisconnectMessages.connectFailed(error, it.address, context) } ?: DisconnectMessages.connectFailed(error, context = context)
    }

    private fun cancel(conn: Connection, server: Boolean) {
        conn.reason = ScreenText.tr(context, "connect.aborted")
        val leave = { if (returnToMenu(conn)) if (server && !conn.toTitle) openMultiplayer(conn.parent) else openTitle() }
        // The button runs in an input event, which locks the listeners that a detach removes.
        if (Thread.currentThread() === context.thread) context.queue += { leave() } else leave()
    }

    /** Leaves [conn] for a menu; false once a newer connection or the shutdown took over. */
    private fun returnToMenu(conn: Connection?): Boolean {
        conn?.let(::release)
        synchronized(lock) {
            if (current !== conn || state == ClientStates.QUITTING) return false
            current = null
            state = ClientStates.TITLE
        }
        // A session published between the first release and taking the connection away is still conn's.
        conn?.let(::release)
        prepareJoin()
        return true
    }

    fun retry() {
        current?.let(::retry)
    }

    private fun retry(conn: Connection) {
        if (current === conn && state == ClientStates.DISCONNECTED) conn.retry?.invoke(conn)
    }

    fun backToServerList() {
        if (returnToMenu(current)) openMultiplayer()
    }

    fun backToTitle() = leavePlay()

    /** Leaves the session for the title screen, or, with [title] false (the out-of-memory recovery, which opens its own screen), only for the title state. */
    fun leavePlay(title: Boolean = true) {
        if (returnToMenu(current) && title) openTitle()
    }

    /** A failed recovery reload leaves the connection whose packs are bound, or a disconnect screen, for the title (data/resource-packs 41); never a connection still resolving. */
    internal fun abortPackReload(bound: PlaySession?) {
        val conn = current
        val leaving = if (bound != null) conn?.session === bound else state == ClientStates.DISCONNECTED
        if (leaving && returnToMenu(conn)) {
            openTitle()
            return
        }
        val assets = startup ?: return
        if (state != ClientStates.TITLE || context.assetsProgress !== assets || assets.finished) return
        context.queue += { gui()?.let { finishStartup(it, assets) } }
    }

    /** A pack reload ran out of memory: gives up what else fills it, off the render thread. True if a world was left for it. */
    internal fun freeMemory(): Boolean {
        preload.release()
        val left = context.session != null || context.preparing != null || current?.session != null
        if (left) leavePlay()
        System.gc()
        return left
    }

    /** Disconnects from [session] and shows [reason] on the disconnect screen */
    fun leave(session: PlaySession, reason: ChatComponent) {
        current?.takeIf { it.session === session }?.reason = reason
        session.terminate()
    }

    fun disconnectToMultiplayer() {
        val conn = current ?: return
        tasks.execute { if (returnToMenu(conn)) openMultiplayer() }
    }

    private fun startupOverlay(boot: AbstractLatch?, assets: AssetsProgress?) = rendering.runOnRenderThread {
        val gui = gui() ?: return@runOnRenderThread
        val booted = { if (boot == null || boot.total <= 0) 1.0f else (boot.total - boot.count).toFloat() / boot.total }
        val progress = { if (assets == null) booted() else (booted() + if (assets.finished) 1.0f else assets.fraction) / 2.0f }
        gui.overlay = ReloadOverlay(gui, fadeIn = false, progress, complete = { (boot?.count ?: 0) <= 0 && assets?.finished != false }) {
            context.queue += { gui()?.let { finishStartup(it, assets) } }
        }
    }

    private fun finishStartup(gui: GUIRenderer, assets: AssetsProgress?) {
        // Only a startup still owning the title goes on from it.
        if (state != ClientStates.TITLE || startup !== assets || context.assetsProgress !== assets) return
        if (startupFinished) return
        if ((gui.gui.elementOrder.singleOrNull() as? LayoutedGUIElement<*>)?.layout !is TitleScreen) return showNotices()
        startupFinished = true
        val missing = environment.assets.missing ?: return leaveStartup(gui)
        gui.gui.open(MissingAssetsScreen(gui, missing, retry = { context.queue += { retryAssets() } }) { leaveStartup(gui) })
    }

    /** Loads the startup assets again, from the title as the first time. */
    private fun retryAssets() {
        val progress = AssetsProgress()
        synchronized(lock) {
            if (state != ClientStates.TITLE) return
            startup = progress
            startupFinished = false
            context.assetsProgress = progress
        }
        openTitle()
        startupOverlay(null, progress)
        loadAssets(progress)
        watchNotices()
    }

    private fun leaveStartup(gui: GUIRenderer) {
        showNotices()
        if (GameOptionsManager.options.onboardAccessibility.value) {
            AccessibilityOnboardingScreen.openOrNext(gui) {
                if (!QuickPlayJoin.run(gui, QuickPlay.requested)) {
                    prepareJoin()
                    TitleScreen.fadeNext = true
                    TitleScreen.logoOpaqueNext = true
                    TitleScreen.afterOnboarding = true
                    gui.gui.open(TitleScreen)
                }
            }
            return
        }
        if (QuickPlayJoin.run(gui, QuickPlay.requested)) return
        prepareJoin()
        TitleScreen.fadeNext = true
        TitleScreen.afterOnboarding = false
        gui.gui.open(TitleScreen)
    }

    /** Loads for the next join while a menu is open: behind the queued pack reloads, whose packs it needs, and any queued detach, so the last session's world is gone before. */
    fun prepareJoin() {
        if (!preloads) return
        PackService.settled {
            tasks.execute {
                if (!idle || away || context.window.iconified) return@execute
                preload.prepare(profiles, Versions[VersionLoader.VANILLA] ?: return@execute)
                if (session != null) preload.clear() // a join that started meanwhile has its own
            }
        }
    }

    /** The atlases of the next join for the texts of the menus. Between two of them, or while nobody uses the menu, they are still to come. */
    private fun earlyAtlases(): Future<EarlyAtlases>? {
        val session = session
        if (session == null && !preloads && idle) return null
        return session?.earlyAtlases() ?: preload.earlyAtlases() ?: TO_COME
    }

    /** Called at each frame with the time since the last input: a menu nobody uses does not keep what the next join needs; the first input loads it again. */
    fun followActivity(unused: Duration) {
        val away = unused >= PRELOAD_KEPT
        if (away == this.away) return
        this.away = away
        if (!away) return prepareJoin()
        tasks.execute {
            if (!idle) return@execute
            preload.clear()
            System.gc() // nobody sees the frame it costs
        }
    }

    /** Whether only a menu is open and no session exists that could have taken the preload */
    private val idle get() = synchronized(lock) { (state == ClientStates.TITLE || state == ClientStates.DISCONNECTED) && current?.session == null }

    private fun openTitle() {
        rendering.runOnRenderThread { if (state == ClientStates.TITLE) gui()?.gui?.open(TitleScreen) }
    }

    private fun openSignIn() {
        rendering.runOnRenderThread {
            if (state != ClientStates.TITLE) return@runOnRenderThread
            val gui = gui() ?: return@runOnRenderThread
            gui.gui.open(TitleScreen)
            MicrosoftAccountScreen.open(gui)
        }
    }

    /** [reopen]: back to the server list the join was made from. */
    private fun openMultiplayer(reopen: Boolean = false) {
        rendering.runOnRenderThread {
            if (state != ClientStates.TITLE) return@runOnRenderThread
            val gui = gui() ?: return@runOnRenderThread
            gui.gui.open(TitleScreen)
            MultiplayerScreen.open(gui, reopen)
        }
    }

    private fun release(conn: Connection) {
        withdraw(conn)?.let { teardown(conn, it) }
    }

    /** Ends [session] before the renderer lets go of it. Its detach is queued in order with attaches, and awaited unless called on the render or task thread. */
    private fun teardown(conn: Connection, session: PlaySession) {
        unhook(conn, session)
        val terminated = CountDownLatch(1)
        val detached = if (waits) tasks.submit(Runnable { terminated.await(); detach(session) }) else null
        // A kicked or errored session keeps its terminal state; one owned again stays open.
        if (!session.closed && current?.session !== session) ignoreAll { session.terminate() }
        terminated.countDown()
        if (detached == null) detach(session) else detached.get()
    }

    private fun unhook(conn: Connection, session: PlaySession) {
        conn.heldObservers.clear()
        // The listener lock can block: never taken while owning.
        conn.kickListener?.let { session.events.unregister(it) }
        if (session.transferHandler === conn.transferHandler) session.transferHandler = null
        session.worldPreparation = null
        conn.kickListener = null
        conn.transferHandler = null
    }

    private fun detach(session: PlaySession) {
        if (context.session === session && current?.session !== session) ignoreAll { rendering.detachSession(session) }
        ignoreAll { applyPendingEnvironment() }
    }

    private val waits get() = Thread.currentThread().let { it !== context.thread && it !== tasksThread.get() }

    fun stop() {
        if (Thread.currentThread() === context.thread) {
            if (context.state.active) context.events.fire(WindowCloseEvent(context, window = context.window))
            return
        }
        val cleanup = Cleanup()
        prepareShutdown(cleanup)
        cleanup.step { rendering.stop() }
        finishShutdown(cleanup)
        cleanup.finish()
    }

    internal fun prepareShutdown(cleanup: Cleanup) {
        val first = synchronized(lock) {
            if (state == ClientStates.QUITTING) false else {
                state = ClientStates.QUITTING
                startup = null
                true
            }
        }
        if (!first) {
            cleanup.step { shutdownPrepared.await(PREPARE_LIMIT_MS, TimeUnit.MILLISECONDS) }
            return
        }
        try {
            cleanup.step { preload.stop() }
            cleanup.step { packs?.uninstall() }
            packs = null
            val conn = current
            cleanup.step { conn?.session?.releaseAssets() }
            cleanup.step { conn?.let(::release) }
            current = null
            if (Thread.currentThread() === context.thread) {
                cleanup.step { context.session?.takeUnless { it.closed }?.terminate() }
                cleanup.step { gui()?.gui?.clear() }
            }
            cleanup.step { accountObserver.heldObservers.clear() }
            cleanup.step { accountRefresh.stop() }
            cleanup.step { notifications.stop() }
            SettingsNotices.attach(null)
        } finally {
            shutdownPrepared.countDown()
        }
    }

    internal fun finishShutdown(cleanup: Cleanup) {
        if (!shutdownFinished.compareAndSet(false, true)) return
        MonotonicClock.freeze()
        cleanup.step { environment.assets.unload() }
        cleanup.step { pendingEnvironment?.takeIf { it !== environment }?.assets?.unload() }
        pendingEnvironment = null
        if (instance === this) instance = null
    }

    private fun gui(): GUIRenderer? = context.renderer[GUIRenderer]

    fun openScreen(open: (GUIRenderer) -> Unit) {
        rendering.runOnRenderThread { gui()?.let(open) }
    }

    /** Opens a screen with one of the next frames; does not wait for it, as the render thread may wait for the caller. */
    fun queueScreen(open: (GUIRenderer) -> Unit) {
        context.queue += { gui()?.let(open) }
    }

    /** Opens a screen and waits until one frame of it was drawn. */
    fun showScreen(open: (GUIRenderer) -> Unit) {
        openScreen(open)
        // tasks queued while a frame works the queue wait for the next one
        rendering.runOnRenderThread {}
    }

    /** One connect request. It owns [session] until released, and outlives it for the disconnect screen without retaining it. */
    private class Connection(val quickPlay: Boolean = false, val serverList: Boolean = false, var retry: ((Connection) -> Unit)? = null) : ObserverOwner {
        override val heldObservers = ObserverOwner.holder()
        @Volatile var session: PlaySession? = null
        var timings: JoinTimings? = null
        @Volatile var connected = false
        @Volatile var configured = false
        @Volatile var preparing = false

        /** The world is prepared from the end of the configuration on. */
        @Volatile var prepares = false

        /** Holds the server back meanwhile; null again once the session is given up. */
        @Volatile var hold: ConfigurationHold? = null
        val spawned = CountDownLatch(1)
        @Volatile var transfer = false

        /** Attached with [enterPlay], which does not wait for the session to play. */
        @Volatile var entered = false
        @Volatile var parent = false
        @Volatile var screen: ConnectScreen? = null
        @Volatile var reason: ChatComponent? = null
        @Volatile var sessionExpired = false
        var kickListener: CallbackEventListener<KickEvent>? = null
        var transferHandler: ((String, Int, Map<String, String>) -> Unit)? = null
        val toTitle get() = quickPlay && !serverList
    }

    private class Report(val file: File?, val link: URI?)

    companion object {
        private const val PREPARE_LIMIT_MS = 10_000L
        private val TO_COME: Future<EarlyAtlases> = CompletableFuture()

        /** How long an unused menu keeps what the next join needs, about 80 MB */
        val PRELOAD_KEPT = 5.minutes

        /** The reason shown when the server of a hosted world ended while the player was in it. */
        private const val SERVER_LOST = "singleplayer.server_lost"
        private const val SERVER_LOST_NO_LOG = "singleplayer.server_lost.no_log"

        /** Milliseconds */
        private const val SPAWN_POLL = 50L

        @Volatile
        private var instance: Client? = null

        val active: Client? get() = instance

        private fun sessionTasks(thread: AtomicReference<Thread?>) = ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>()) {
            Thread(it, "Client session").apply { isDaemon = true; thread.set(this) }
        }.also { ProfilingSources.orderedExecutor("Client session", it) }

        fun obtain(profiles: SelectedProfiles = SelectedProfiles(), audio: Boolean = true, boot: AbstractLatch? = null): Client {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: Client(profiles).also {
                    it.start(audio, boot = boot)
                    instance = it
                    if (it.state == ClientStates.QUITTING) instance = null
                }
            }
        }
    }
}
