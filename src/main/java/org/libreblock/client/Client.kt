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

import org.libreblock.config.options.GameOptionsManager
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.assets.AssetsProgress
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.notifications.PeriodicNotifications
import org.libreblock.client.quickplay.QuickPlay
import org.libreblock.client.quickplay.QuickPlayJoin
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.client.resourcepack.ClientPacks
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.accounts.AccountAccess
import org.libreblock.data.chat.ChatNarrator
import org.libreblock.data.chat.signature.ChatDisconnectException
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.JoinTimings
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.narrator.NarratorWarning
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.listener.CallbackEventListener
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.NetworkException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.ServerLink.Companion.find
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.util.DNSUtil
import org.libreblock.util.MonotonicClock
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import io.netty.handler.timeout.ReadTimeoutException
import java.io.File
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.URI
import java.net.UnknownHostException

class Client(
    val profiles: SelectedProfiles = SelectedProfiles(),
    @Volatile var environment: RenderEnvironment = ClientAssets.createIntegrated(profiles),
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()

    val rendering = Rendering(environment, this)
    val context get() = rendering.context

    lateinit var loop: RenderLoop
        private set

    @Volatile
    var state: ClientStates = ClientStates.BOOTING
        private set(value) {
            synchronized(environmentLock) {
                // Returning to the title after a connection does not restore startup ownership.
                if (value != ClientStates.TITLE) startup = null
                field = value
            }
        }

    @Volatile
    var session: PlaySession? = null
        private set(value) {
            synchronized(environmentLock) { field = value }
        }
    @Volatile
    private var retryAction: (() -> Unit)? = null
    private var kickListener: CallbackEventListener<KickEvent>? = null
    private var observers: SessionObservers? = null
    private var packs: ClientPacks? = null
    @Volatile
    private var lastReason: ChatComponent? = null
    @Volatile
    private var reportLink: URI? = null
    @Volatile
    private var reportFile: File? = null
    @Volatile
    private var connected = false
    @Volatile
    private var configured = false
    @Volatile
    private var quickPlay = false
    @Volatile
    private var serverList = false

    /** Spec other/gaps-9 Part 3. */
    val notifications = PeriodicNotifications({ title, message, argument ->
        context.queue += { gui()?.systemToast(ScreenText.tr(context, title, argument), ScreenText.tr(context, message, argument)) }
    })

    private val environmentLock = Any()
    private var pendingEnvironment: RenderEnvironment? = null
    @Volatile
    private var startup: AssetsProgress? = null

    fun start(audio: Boolean = true, assets: Boolean = true, boot: AbstractLatch? = null) {
        MonotonicClock.unfreeze()
        ClientCrashes.created = System.currentTimeMillis()
        state = ClientStates.BOOTING
        AccountAccess.of(profiles.account.selected)
        GameOptionsManager.boot(profiles) { session?.settingsManager?.sendClientSettings() }
        context.bootProgress = boot
        rendering.start(SimpleLatch(1), audio = audio)
        loop = rendering.awaitStarted()
        val narrator = context.narrator
        if (!NarratorWarning.confirm(narrator.mode, narrator.backend.active)) {
            ShutdownManager.shutdown()
            return
        }
        state = ClientStates.TITLE
        packs = ClientPacks(this).also { it.install() }

        val progress = if (assets) AssetsProgress() else null
        startup = progress
        context.assetsProgress = progress
        openTitle()
        if ((boot?.count ?: 0) > 0 || progress != null) startupOverlay(boot, progress)

        if (progress != null) {
            loadAssets(progress)
        } else {
            GameOptionsManager.finishStartup()
        }
    }

    private fun loadAssets(progress: AssetsProgress) {
        val initial = environment
        val profiles = initial.profiles
        val owner = packs
        val options = GameOptionsManager.options
        val selection = PackService.Startup(profiles.resources) {
            startup === progress && context.assetsProgress === progress && state == ClientStates.TITLE &&
                session == null && context.session == null && context.preparing == null &&
                environment === initial && context.environment === initial && initial.profiles === profiles &&
                PackService.ui === owner && GameOptionsManager.options === options
        }

        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            var accepted = false
            var committed = false
            var loaded: RenderEnvironment? = null
            try {
                loaded = ClientAssets.loadVersion(profiles, progress, selection)
                try {
                    rendering.runOnRenderThread {
                        synchronized(environmentLock) {
                            if (!selection.commit()) return@runOnRenderThread
                            accepted = true
                            committed = true
                            if (loaded != null) installEnvironment(loaded)
                            selection.finish(loaded != null)
                        }
                    }
                    val ownedCompletion = committed || (state != ClientStates.QUITTING && context.assetsProgress === progress)
                    if (ownedCompletion) {
                        if (GameOptionsManager.enabled && GameOptionsManager.options === options) GameOptionsManager.finishStartup()
                        if (state != ClientStates.QUITTING) reloadNotifications()
                    }
                } finally {
                    if (!accepted) loaded?.assets?.let(::discardAssets)
                }
            } finally {
                progress.finish()
            }
        }
    }

    private fun discardAssets(assets: org.libreblock.assets.session.SessionAssetsManager) {
        try {
            assets.unload()
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Could not discard stale startup assets: $error" }
            for (suppressed in error.suppressed) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Could not close stale startup assets: $suppressed" }
            }
        }
    }

    fun applyEnvironment(environment: RenderEnvironment) {
        if (state == ClientStates.QUITTING) {
            environment.assets.unload()
            return
        }
        val applied = rendering.runOnRenderThread {
            synchronized(environmentLock) {
                if (state == ClientStates.QUITTING) {
                    environment.assets.unload()
                    return@runOnRenderThread
                }
                if (context.session != null || context.preparing != null) {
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
                    return@runOnRenderThread
                }
                installEnvironment(environment)
            }
        }
        if (!applied) environment.assets.unload()
    }

    private fun installEnvironment(environment: RenderEnvironment) {
        pendingEnvironment?.takeIf { it !== environment }?.assets?.unload()
        pendingEnvironment = null
        val previous = this.environment
        environment.profiles = previous.profiles
        environment.account = environment.profiles.account.selected
        this.environment = environment
        rendering.environment = environment
        context.environment = environment
        context.models.updateEnvironment()
        val gui = context.renderer[GUIRenderer]
        try {
            context.reloadFonts()
            if (state == ClientStates.TITLE) {
                gui?.unload()
                gui?.reloadAtlas()
                gui?.gui?.open(TitleScreen)
            } else {
                gui?.reloadAtlas()
            }
        } finally {
            previous.assets.unload()
        }
    }

    /** Reads the notifications for the host region from the client's resources (statement 21). */
    fun reloadNotifications() {
        notifications.reload(PeriodicNotifications.list(PeriodicNotifications.load(environment.assets)))
    }

    private fun applyPendingEnvironment() {
        val environment = synchronized(environmentLock) {
            pendingEnvironment.also { pendingEnvironment = null }
        } ?: return
        applyEnvironment(environment)
    }

    /** [serverList]: a quick play join that returns to the server list (spec ui/world-options-remote statement 28). */
    fun connect(supplier: () -> PlaySession, starter: (PlaySession) -> Unit = { it.connect() }, quickPlay: Boolean = false, serverList: Boolean = false) {
        check(this.session == null) { "A session is already connecting" }
        val retry = { connect(supplier, starter, quickPlay, serverList) }
        val session = try {
            supplier()
        } catch (error: Throwable) {
            this.quickPlay = quickPlay
            this.serverList = serverList
            fail(error, retry)
            return
        }
        connect(session, retry, starter, quickPlay, serverList)
    }

    fun connect(session: PlaySession, retry: (() -> Unit)? = null, starter: (PlaySession) -> Unit = { it.connect() }, quickPlay: Boolean = false, serverList: Boolean = false) {
        check(state != ClientStates.BOOTING && state != ClientStates.QUITTING) { "The client is not running" }
        check(this.session == null) { "A session is already connecting" }
        this.session = session
        context.joinTimings = JoinTimings()
        rendering.hold(session)
        session.chat.narrator.speaker = ChatNarrator.Speaker(context.narrator::speak)
        PackService.run { PackService.bind(session) }
        retryAction = retry
        lastReason = null
        reportLink = null
        reportFile = null
        connected = false
        configured = false
        this.quickPlay = quickPlay
        this.serverList = serverList
        session.server?.let { QuickPlayLog.world = QuickPlayLog.WorldData(QuickPlayLog.Type.MULTIPLAYER, it.ip, it.name) }
        state = ClientStates.CONNECTING

        val observers = SessionObservers().also { this.observers = it }
        (session.connection as? NetworkConnection)?.let { connection ->
            connection::active.observe(observers) { if (it) connected = true }
            connection::state.observe(observers) { if (it == ProtocolStates.CONFIGURATION || it == ProtocolStates.PLAY) configured = true }
        }

        session::state.observe(observers, instant = true) { onSessionState(session, it) }
        session::error.observe(observers) { error ->
            if (error == null || fatal(session, error)) return@observe
            setError(error)
            report(session, error)
        }
        kickListener = session.events.listen<KickEvent> { event -> lastReason = event.reason }
        session.transferHandler = { host, port, properties ->
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { transfer(session, host, port, properties) }
        }

        context.queue += {
            if (this.session === session && state == ClientStates.CONNECTING) {
                val transfer = (session.connection as? NetworkConnection)?.transfer == true
                gui()?.let { ConnectScreen.open(it, session, transfer) { cancel(session) } }
            }
        }

        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            try {
                starter(session)
            } catch (error: Throwable) {
                if (fatal(session, error)) return@ThreadPoolRunnable
                if (session.error == null) session.error = error
                disconnect(session)
            }
        }
    }

    private fun onSessionState(session: PlaySession, sessionState: PlaySessionStates) {
        if (this.session !== session) return
        when {
            sessionState == PlaySessionStates.SPAWNING -> if (context.session !== session) context.joinTimings?.mark("login")
            // never block the observer lock on the render thread
            sessionState == PlaySessionStates.PLAYING -> {
                configured = true
                DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { attach(session) }
            }
            sessionState.disconnected -> {
                if (session.transferring || session.error?.let(ClientCrashes::fatalKind) == true) return
                if (sessionState == PlaySessionStates.ERROR && session.error != null) {
                    setError(session.error!!)
                }
                DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { disconnect(session) }
            }
        }
    }

    private fun attach(session: PlaySession) {
        if (this.session !== session) return
        try {
            enterPlay(session)
        } catch (error: Throwable) {
            if (fatal(session, error)) return
            Log.log(LogMessageType.RENDERING, LogLevels.FATAL) { "Could not load the world: ${error.stackTraceToString().trimEnd()}" }
            setError(error)
            disconnect(session)
        }
    }

    @Synchronized
    fun enterPlay(session: PlaySession) {
        if (context.session === session) return
        check(context.session == null) { "A session is already attached" }
        this.session = session
        state = ClientStates.CONNECTING
        try {
            rendering.attachSession(session) { this.session !== session }
        } catch (error: Throwable) {
            if (this.session === session) state = ClientStates.DISCONNECTED
            throw error
        }
        if (this.session !== session || context.session !== session) {
            if (context.session === session) ignoreAll { rendering.detachSession() }
            return
        }
        rendering.runOnRenderThread {
            gui()?.gui?.let { it.clear(); it.openNoScreen() }
            context.joinTimings?.ready = true
        }
        state = ClientStates.PLAYING
        onPlay?.takeIf { it.first === session }?.let {
            onPlay = null
            rendering.runOnRenderThread(it.second)
        }
    }

    /** Runs [action] on the render thread once [session] is attached and playing. */
    fun whenPlaying(session: PlaySession, action: () -> Unit) {
        onPlay = session to action
    }

    /** Lets go of the hosted world while its server restarts and opens a screen with [open]; the restarted world joins through [connect] again. */
    fun suspendPlay(open: (GUIRenderer) -> Unit) {
        release(session)
        state = ClientStates.TITLE
        retryAction = null
        rendering.runOnRenderThread { gui()?.let { it.gui.clear(); open(it) } }
    }

    @Synchronized
    private fun transfer(session: PlaySession, host: String, port: Int, properties: Map<String, String>) {
        if (this.session !== session) return
        release(session, transfer = true)
        this.session = null
        try {
            AddressBuilder.validateTransfer(host, port)
        } catch (error: Throwable) {
            report(session, error)
            retryAction = null
            state = ClientStates.DISCONNECTED
            showDisconnected(DisconnectMessages.title(transfer = false, configured = true, context = context), ScreenText.tr(context, "disconnect.transfer"), session.server != null)
            return
        }
        val cookies = session.cookies.copy()
        try {
            val address = if (host.contains(':') && !host.startsWith('[')) "[$host]:$port" else "$host:$port"
            val resolved = DNSUtil.resolve(address).first()
            val previous = session.connection as? NetworkConnection
            val next = PlaySession(NetworkConnection(resolved, previous?.native ?: false, host, properties, transfer = true, transferPort = port, serverProtocol = previous?.serverProtocol ?: ProtocolDefinition.PROTOCOL_VERSION), session.account, session.version, session.profiles, cookies)
            next.server = session.server
            connect(next, quickPlay = quickPlay, serverList = serverList)
        } catch (error: Throwable) {
            fail(error, null, transfer = true, server = session.server != null)
        }
    }

    @Synchronized
    private fun disconnect(session: PlaySession) {
        if (this.session !== session) return
        release(session)
        state = ClientStates.DISCONNECTED

        val title = DisconnectMessages.title((session.connection as? NetworkConnection)?.transfer == true, configured, quickPlay && !connected, context)
        val reason = lastReason ?: DisconnectMessages.reason(null, context)
        showDisconnected(title, reason, session.server != null, retryAction)
    }

    private fun showDisconnected(title: ChatComponent, reason: ChatComponent, server: Boolean, retry: (() -> Unit)? = null) {
        val toTitle = quickPlay && !serverList
        val link = reportLink
        val reports = reportFile?.parentFile?.toPath()
        context.queue += {
            if (state == ClientStates.DISCONNECTED) {
                gui()?.takeUnless { (it.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is OutOfMemoryScreen }?.let { DisconnectedScreen.open(it, title, reason, ScreenText.tr(context, if (server && !toTitle) "gui.toMenu" else "gui.toTitle"), retry, link, reports) { if (server && !toTitle) backToServerList() else backToTitle() } }
            }
        }
    }

    private fun fail(error: Throwable, retry: (() -> Unit)?, transfer: Boolean = false, server: Boolean = true) {
        retryAction = retry
        state = ClientStates.DISCONNECTED
        showDisconnected(DisconnectMessages.title(transfer, false, quickPlay, context), DisconnectMessages.connectFailed(error, context = context), server, retry)
    }

    /** Writes a disconnection report for packet handling errors and internal exceptions once configuration or play was reached. */
    private fun report(session: PlaySession, error: Throwable) {
        val pipeline = (session.connection as? NetworkConnection)?.client != null && error !is NetworkException && generateSequence(error) { it.cause }.none { it is ReadTimeoutException || it is ConnectException || it is UnknownHostException || it is NoRouteToHostException }
        if (error !is PacketHandleException && !pipeline) return
        if (!configured || !DisconnectMessages.reportable(error)) return
        reportFile = DisconnectReport.save(session, error)
        reportLink = session.serverLinks.find(ServerLink.REPORT_BUG)?.uri
    }

    /** A fatal error kind of the session this client holds goes to the main loop (spec other/gaps-9 statement 1.8.3); one of a session already left is dropped. */
    private fun fatal(session: PlaySession, error: Throwable) = ClientCrashes.fatalKind(error) && (this.session !== session || ClientCrashes.forward(error))

    private fun setError(error: Throwable) {
        generateSequence(error) { it.cause }.filterIsInstance<ChatDisconnectException>().firstOrNull()?.let { chat ->
            lastReason = runCatching { session!!.language.forceTranslate(minecraft(chat.reason), data = *chat.arguments) }.getOrElse { ChatComponent.of(chat.reason) }
            return
        }
        val connection = session?.connection as? NetworkConnection
        lastReason = if (connected || error is PacketHandleException) DisconnectMessages.reason(error, context) else DisconnectMessages.connectFailed(error, connection?.address?.toString(), connection?.address?.hostname, context = context)
    }

    private fun cancel(session: PlaySession) {
        if (this.session !== session) return
        release(session)
        state = ClientStates.TITLE
        retryAction = null
        if (session.server != null && !(quickPlay && !serverList)) openMultiplayer() else openTitle()
    }

    fun retry() {
        if (session != null) return
        retryAction?.invoke()
    }

    fun backToServerList() {
        release(session)
        state = ClientStates.TITLE
        retryAction = null
        openMultiplayer()
    }

    fun backToTitle() {
        release(session)
        state = ClientStates.TITLE
        retryAction = null
        openTitle()
    }

    /** Leaves the session for the title screen, or, with [title] false (the out-of-memory recovery, which opens its own screen), only for the title state. */
    fun leavePlay(title: Boolean = true) {
        val active = session
        release(active)
        if (title) return backToTitle()
        state = ClientStates.TITLE
        retryAction = null
    }

    /** Disconnects from [session] and shows [reason] on the disconnect screen */
    fun leave(session: PlaySession, reason: ChatComponent) {
        if (this.session === session) lastReason = reason
        session.terminate()
    }

    fun disconnectToMultiplayer() {
        val active = session
        retryAction = null
        lastReason = null
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            release(active)
            state = ClientStates.TITLE
            openMultiplayer()
        }
    }

    private fun startupOverlay(boot: AbstractLatch?, assets: AssetsProgress?) = rendering.runOnRenderThread {
        val gui = gui() ?: return@runOnRenderThread
        val booted = { if (boot == null || boot.total <= 0) 1.0f else (boot.total - boot.count).toFloat() / boot.total }
        val progress = { if (assets == null) booted() else (booted() + if (assets.finished) 1.0f else assets.fraction) / 2.0f }
        gui.overlay = ReloadOverlay(gui, fadeIn = false, progress, complete = { (boot?.count ?: 0) <= 0 && assets?.finished != false }) {
            context.queue += queue@{
                val title = (gui.gui.elementOrder.singleOrNull() as? LayoutedGUIElement<*>)?.layout is TitleScreen
                val owned = state == ClientStates.TITLE && session == null && context.session == null && context.preparing == null && title &&
                    (assets == null || (context.assetsProgress === assets && startup === assets))
                if (owned) {
                    if (GameOptionsManager.options.onboardAccessibility.value) {
                        AccessibilityOnboardingScreen.openOrNext(gui) { if (!QuickPlayJoin.run(gui, QuickPlay.requested)) gui.gui.open(TitleScreen) }
                        return@queue
                    }
                    if (QuickPlayJoin.run(gui, QuickPlay.requested)) return@queue
                    TitleScreen.fadeNext = true
                    gui.gui.open(TitleScreen)
                }
            }
        }
    }

    private fun openTitle() {
        rendering.runOnRenderThread { gui()?.gui?.open(TitleScreen) }
    }

    private fun openMultiplayer() {
        rendering.runOnRenderThread {
            val gui = gui()?.gui ?: return@runOnRenderThread
            gui.open(TitleScreen)
            gui.push(MultiplayerScreen)
        }
    }

    /** Ends [session]: it stops ticking and handling packets before the renderer lets go of it, so no session work runs against a detached render context */
    private fun release(session: PlaySession?, transfer: Boolean = false) {
        if (session == null) return
        PackService.leave(session, keep = transfer && (session.connection as? NetworkConnection)?.lastState == ProtocolStates.PLAY)
        session.transferHandler = null
        kickListener?.let { session.events.unregister(it) }
        kickListener = null
        if (this.session === session) {
            this.session = null
            observers = null
        }
        session.terminate()
        if (context.session != null) {
            ignoreAll { rendering.detachSession() }
        }
        ignoreAll { applyPendingEnvironment() }
    }

    fun stop() {
        state = ClientStates.QUITTING
        val active = session
        release(active)
        packs?.uninstall()
        packs = null
        notifications.stop()
        rendering.stop()
        MonotonicClock.freeze()
        environment.assets.unload()
        pendingEnvironment?.assets?.unload()
        if (instance === this) instance = null
    }

    private fun gui(): GUIRenderer? = context.renderer[GUIRenderer]

    @Volatile
    private var onPlay: Pair<PlaySession, () -> Unit>? = null

    fun openScreen(open: (GUIRenderer) -> Unit) {
        rendering.runOnRenderThread { gui()?.let(open) }
    }

    /** Owns the observers of one session: released with it, so the client keeps no ended session reachable. */
    private class SessionObservers : ObserverOwner {
        override val heldObservers = ObserverOwner.holder()
    }

    companion object {
        @Volatile
        private var instance: Client? = null

        val active: Client? get() = instance

        fun obtain(profiles: SelectedProfiles = SelectedProfiles(), audio: Boolean = true, boot: AbstractLatch? = null): Client {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: Client(profiles).also {
                    it.start(audio, boot = boot)
                    instance = it
                }
            }
        }
    }
}
