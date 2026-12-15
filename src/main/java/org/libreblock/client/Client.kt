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
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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

    /** Only held to publish, withdraw or commit a join. Never wait for the render thread with this held. */
    private val sessionLock = Any()
    // A render step may itself need the shared pool. Queue the next lifecycle task instead of parking a second worker.
    private val sessionTasks = Executors.newSingleThreadExecutor { Thread(it, "Client session").apply { isDaemon = true } }
    private val sessionLocks = WeakHashMap<PlaySession, Any>()
    private var attaching: SessionOwner? = null
    private var releases = 0

    /** Serializes terminal mutations of one session with publication of a new owner of that same session. */
    private fun lockFor(session: PlaySession): Any = synchronized(sessionLock) { sessionLocks.getOrPut(session) { Any() } }
    @Volatile
    private var attempt: Attempt? = null
    @Volatile
    private var owner: SessionOwner? = null
    val session: PlaySession? get() = owner?.session
    internal val packSession: PlaySession? get() = owner?.takeIf { it.packsBound }?.session
    private var packs: ClientPacks? = null

    /** Spec other/gaps-9 Part 3. */
    val notifications = PeriodicNotifications({ title, message, argument ->
        context.queue += { gui()?.systemToast(ScreenText.tr(context, title, argument), ScreenText.tr(context, message, argument)) }
    })

    private val environmentLock = Any()
    // Only the render thread swaps environments. A cancellation with nothing pending needn't wait for its queue.
    @Volatile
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
                        var finishSuccess: Boolean? = null
                        synchronized(environmentLock) {
                            if (!selection.commit()) return@runOnRenderThread
                            accepted = true
                            committed = true
                            if (loaded != null) installEnvironment(loaded)
                            finishSuccess = loaded != null
                        }
                        // Outside environmentLock: failure handling may reach client ownership locks.
                        finishSuccess?.let(selection::finish)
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
        if (pendingEnvironment == null || state == ClientStates.QUITTING) return
        rendering.runOnRenderThread {
            if (context.session == null && context.preparing == null) pendingEnvironment?.let(::applyEnvironment)
        }
    }

    /** [serverList]: a quick play join that returns to the server list (spec ui/world-options-remote statement 28). */
    fun connect(supplier: () -> PlaySession, starter: (PlaySession) -> Unit = { it.connect() }, quickPlay: Boolean = false, serverList: Boolean = false) {
        resolve(supplier, starter, quickPlay, serverList)
    }

    private fun resolve(supplier: () -> PlaySession, starter: (PlaySession) -> Unit, quickPlay: Boolean, serverList: Boolean, retrying: Attempt? = null) {
        val request = Attempt(quickPlay, serverList)
        request.retry = { resolve(supplier, starter, quickPlay, serverList, request) }
        synchronized(sessionLock) {
            if (retrying != null && !disconnected(retrying)) return
            begin(request)
        }
        val session = try {
            supplier()
        } catch (error: Throwable) {
            fail(request, error)
            return
        }
        connect(request, session, starter)
    }

    fun connect(session: PlaySession, retry: (() -> Unit)? = null, starter: (PlaySession) -> Unit = { it.connect() }, quickPlay: Boolean = false, serverList: Boolean = false) {
        val request = Attempt(quickPlay, serverList, retry)
        synchronized(sessionLock) { begin(request) }
        connect(request, session, starter)
    }

    private fun begin(request: Attempt) {
        check(state != ClientStates.BOOTING && state != ClientStates.QUITTING) { "The client is not running" }
        check(owner == null) { "A session is already connecting" }
        attempt = request
        state = ClientStates.CONNECTING
    }

    private fun connect(request: Attempt, session: PlaySession, starter: (PlaySession) -> Unit) {
        val join = SessionOwner(session, request, JoinTimings())
        // Install everything owned by this join before publishing it; a dispatcher can otherwise finish a release first.
        rendering.hold(session)
        session.chat.narrator.speaker = ChatNarrator.Speaker(context.narrator::speak)
        (session.connection as? NetworkConnection)?.let { connection ->
            connection::active.observe(join, instant = true) {
                if (it) join.connected = true else if (join.connected) markTerminal(join)
            }
            connection::state.observe(join, instant = true) { if (it == ProtocolStates.CONFIGURATION || it == ProtocolStates.PLAY) join.configured = true }
        }
        session::error.observe(join) { error ->
            if (error == null) return@observe
            if (owner !== join || fatal(join, error)) {
                markTerminal(join)
                return@observe
            }
            end(join)
        }
        join.kickListener = session.events.listen<KickEvent> { event -> join.reason = event.reason }
        val handler: (String, Int, Map<String, String>) -> Unit = { host, port, properties ->
            markTerminal(join)
            sessionTask(join) { transfer(join, host, port, properties) }
        }
        join.transferHandler = handler
        synchronized(lockFor(session)) { session.transferHandler = handler }
        session::state.observe(join) { onSessionState(join, it) }

        var published = false
        synchronized(lockFor(session)) {
            synchronized(sessionLock) {
                if (attempt !== request || state == ClientStates.QUITTING || isTerminal(join)) {
                    published = false
                } else {
                    // Submit bind and leave in ownership order. Neither waits for the pack thread.
                    PackService.run {
                        try {
                            val valid = synchronized(sessionLock) {
                                owner === join && state != ClientStates.QUITTING && !join.ending && !join.terminal &&
                                    !session.closed && !session.state.disconnected
                            }
                            if (valid) PackService.bind(session)
                            synchronized(sessionLock) { if (valid && owner === join) join.packsBound = true }
                        } finally {
                            join.packsReady.countDown()
                        }
                    }
                    session.server?.let { QuickPlayLog.world = QuickPlayLog.WorldData(QuickPlayLog.Type.MULTIPLAYER, it.ip, it.name) }
                    context.joinTimings = join.timings
                    owner = join
                    published = true
                }
            }
        }
        if (!published) {
            discard(join)
            val stillCurrent = synchronized(sessionLock) { attempt === request && state == ClientStates.CONNECTING }
            if (stillCurrent) {
                val error = session.error
                val reason = error?.let { errorReason(join, it) } ?: join.reason ?: DisconnectMessages.reason(null, context)
                val title = DisconnectMessages.title((session.connection as? NetworkConnection)?.transfer == true, join.configured, request.quickPlay && !join.connected, context)
                showDisconnected(request, title, reason, session.server != null, error?.let { report(join, it) })
            }
            return
        }
        context.queue += {
            if (owner === join && state == ClientStates.CONNECTING) {
                val transfer = (session.connection as? NetworkConnection)?.transfer == true
                gui()?.let { ConnectScreen.open(it, session, transfer) { cancel(join) } }
            }
        }
        // The observer was installed before publication; deliver a state that changed during setup.
        if (owner === join) onSessionState(join, session.state)

        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            try {
                join.packsReady.await()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return@ThreadPoolRunnable
            }
            if (synchronized(sessionLock) { owner !== join || join.ending || join.terminal || state == ClientStates.QUITTING }) return@ThreadPoolRunnable
            try {
                starter(session)
            } catch (error: Throwable) {
                if (owner !== join || fatal(join, error)) return@ThreadPoolRunnable
                if (session.error == null) session.error = error
                end(join)
            }
        }
    }

    /** Cleans a join that was never published (or lost ownership before publication). */
    private fun discard(join: SessionOwner) {
        val session = join.session
        join.terminal = true
        join.ending = true
        join.timings?.ready = false
        join.kickListener?.let { session.events.unregister(it) }
        join.kickListener = null
        val handler = join.transferHandler
        join.transferHandler = null
        join.packsReady.countDown()
        synchronized(lockFor(session)) {
            val owned = synchronized(sessionLock) { owner?.session === session }
            if (!owned) {
                if (handler != null && session.transferHandler === handler) session.transferHandler = null
                if (!session.closed) {
                    ignoreAll { session.terminate() }
                    ignoreAll { session.releaseAssets() }
                }
            }
        }
    }

    private fun isTerminal(join: SessionOwner): Boolean {
        if (join.terminal || join.ending) return true
        val session = join.session
        if (session.transferring || session.error != null) return true
        if (join.connected && !session.connection.active) return true
        return !join.reattaching && (session.closed || session.state.disconnected)
    }

    private fun markTerminal(join: SessionOwner) {
        synchronized(sessionLock) {
            join.terminal = true
            join.ending = true
            join.timings?.ready = false
        }
    }

    private fun sessionTask(join: SessionOwner, action: () -> Unit) {
        synchronized(sessionLock) {
            if (owner !== join || state == ClientStates.QUITTING) return
            try {
                sessionTasks.execute { if (owner === join) action() }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                // stopping
            }
        }
    }

    /** A real session can notify ERROR inside the error observer, then DISCONNECTED when the connection closes. */
    private fun end(join: SessionOwner) {
        markTerminal(join)
        if (join.session.transferring || join.session.error?.let(ClientCrashes::fatalKind) == true) return
        sessionTask(join) { disconnect(join) }
    }

    private fun onSessionState(join: SessionOwner, sessionState: PlaySessionStates) {
        if (owner !== join) return
        val session = join.session
        when {
            sessionState == PlaySessionStates.SPAWNING -> if (context.session !== session) join.timings?.mark("login")
            // never block the observer lock on the render thread
            sessionState == PlaySessionStates.PLAYING -> {
                join.configured = true
                sessionTask(join) { attach(join) }
            }
            sessionState.disconnected -> end(join)
        }
    }

    private fun attach(join: SessionOwner) {
        try {
            enterPlay(join)
        } catch (error: Throwable) {
            if (owner !== join || fatal(join, error) || join.ending) return
            Log.log(LogMessageType.RENDERING, LogLevels.FATAL) { "Could not load the world: ${error.stackTraceToString().trimEnd()}" }
            join.reason = errorReason(join, error)
            disconnect(join)
        }
    }

    fun enterPlay(session: PlaySession) {
        val join: SessionOwner = synchronized(lockFor(session)) {
            synchronized(sessionLock) {
                check(this.session == null || this.session === session) { "A session is already connecting" }
                val existing = owner
                if (existing != null) {
                    existing
                } else {
                    val candidate = SessionOwner(session, Attempt(), null)
                    if (isTerminal(candidate)) return
                    begin(candidate.attempt)
                    owner = candidate
                    candidate
                }
            }
        }
        if (join.timings == null) enterPlay(join) else attach(join)
    }

    private fun enterPlay(join: SessionOwner) {
        val session = join.session
        synchronized(sessionLock) {
            if (cancelled(join) || attaching === join) return
            // Public enterPlay can run on the renderer itself, including from inside another attach or teardown.
            if (attaching != null || releases != 0) {
                join.attachPending = true
                return
            }
            if (context.session === session) return
            attaching = join
        }
        try {
            rendering.attachSession(session, join.timings, onAttached = { attached(join) }) { cancelled(join) }
        } catch (error: Throwable) {
            synchronized(sessionLock) {
                if (owner === join && join.timings == null) state = ClientStates.DISCONNECTED
            }
            throw error
        } finally {
            if (context.session == null) ignoreAll { applyPendingEnvironment() }
            synchronized(sessionLock) {
                attaching = null
                resumeAttach()
            }
        }
    }

    /** Called under sessionLock. Only the current join can still have work to resume. */
    private fun resumeAttach() {
        val join = owner ?: return
        if (attaching != null || releases != 0 || !join.attachPending) return
        join.attachPending = false
        sessionTask(join) { attach(join) }
    }

    private fun cancelled(join: SessionOwner): Boolean = owner !== join || state == ClientStates.QUITTING || isTerminal(join)

    /** Commit on the render thread: cancellation can still win during the last attachment step. */
    private fun attached(join: SessionOwner): Boolean {
        val session = join.session
        if (cancelled(join) || context.session !== session) return false
        // ui/screens 7, 28 and ui/multiplayer-realms 7.5: keep a reconfiguration above the connecting screen.
        // Screen callbacks can themselves leave the session; keep them outside the commit lock.
        val gui = gui()?.gui
        if (join.timings == null) {
            gui?.clear()
            gui?.openNoScreen()
        } else {
            gui?.screens?.filterIsInstance<ConnectScreen>()?.firstOrNull { it.session === session }?.close()
        }
        var pending: (() -> Unit)? = null
        synchronized(sessionLock) {
            if (cancelled(join) || context.session !== session) return false
            val timings = context.joinTimings
            if (timings != null && timings !== join.timings) return false
            val previous = state
            val startupBefore = synchronized(environmentLock) { startup }
            state = ClientStates.PLAYING
            timings?.ready = true
            fun rollback() {
                synchronized(environmentLock) {
                    if (state == ClientStates.PLAYING) {
                        state = previous
                        // A temporary PLAYING write must not consume a startup still owned at the title.
                        if (previous == ClientStates.TITLE && startup == null) startup = startupBefore
                    }
                }
                timings?.ready = false
            }
            // Validate again after the writes: a terminal transition outside sessionLock must win.
            if (cancelled(join) || context.session !== session) {
                rollback()
                return false
            }
            val action = onPlay?.takeIf { it.first === session }?.second
            if (action != null) {
                if (cancelled(join)) {
                    rollback()
                    return false
                }
                onPlay = null
                pending = action
            }
        }
        val action = pending
        if (action != null && !cancelled(join) && context.session === session) action()
        return true
    }

    /** Runs [action] on the render thread once [session] is attached and playing. */
    fun whenPlaying(session: PlaySession, action: () -> Unit) {
        synchronized(sessionLock) {
            if (owner == null || this.session === session) onPlay = session to action
        }
    }

    /** Lets go of the hosted world while its server restarts and opens a screen with [open]; the restarted world joins through [connect] again. */
    fun suspendPlay(open: (GUIRenderer) -> Unit) {
        if (!returnToMenu(owner)) return
        rendering.runOnRenderThread { if (state == ClientStates.TITLE) gui()?.let { it.gui.clear(); open(it) } }
    }

    private fun transfer(join: SessionOwner, host: String, port: Int, properties: Map<String, String>) {
        if (!release(join, transfer = true)) return
        val session = join.session
        val request = Attempt(join.attempt.quickPlay, join.attempt.serverList)
        synchronized(sessionLock) {
            if (attempt !== join.attempt || state == ClientStates.QUITTING) return
            begin(request)
        }
        try {
            AddressBuilder.validateTransfer(host, port)
        } catch (error: Throwable) {
            val report = report(join, error)
            showDisconnected(request, DisconnectMessages.title(transfer = false, configured = true, context = context), ScreenText.tr(context, "disconnect.transfer"), session.server != null, report)
            return
        }
        val cookies = session.cookies.copy()
        try {
            val address = if (host.contains(':') && !host.startsWith('[')) "[$host]:$port" else "$host:$port"
            val resolved = DNSUtil.resolve(address).first()
            val previous = session.connection as? NetworkConnection
            val next = PlaySession(NetworkConnection(resolved, previous?.native ?: false, host, properties, transfer = true, transferPort = port, serverProtocol = previous?.serverProtocol ?: ProtocolDefinition.PROTOCOL_VERSION), session.account, session.version, session.profiles, cookies)
            next.server = session.server
            connect(request, next) { it.connect() }
        } catch (error: Throwable) {
            fail(request, error, transfer = true, server = session.server != null)
        }
    }

    private fun disconnect(join: SessionOwner) {
        val session = join.session
        if (session.transferring) return
        join.attempt.closing = true
        val error = session.error
        val reason = error?.let { errorReason(join, it) } ?: join.reason ?: DisconnectMessages.reason(null, context)
        val report = error?.let { report(join, it) }
        if (!release(join)) return

        val title = DisconnectMessages.title((session.connection as? NetworkConnection)?.transfer == true, join.configured, join.attempt.quickPlay && !join.connected, context)
        showDisconnected(join.attempt, title, reason, session.server != null, report)
    }

    private fun disconnected(request: Attempt) = attempt === request && state == ClientStates.DISCONNECTED

    private fun showDisconnected(request: Attempt, title: ChatComponent, reason: ChatComponent, server: Boolean, report: Report? = null) {
        synchronized(sessionLock) {
            if (attempt !== request || owner != null || state == ClientStates.QUITTING) return
            state = ClientStates.DISCONNECTED
        }
        val toList = server && !request.toTitle
        context.queue += screen@{
            val gui = gui() ?: return@screen
            if (!disconnected(request) || (gui.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is OutOfMemoryScreen) return@screen
            val retry = request.retry?.let { { retry(request) } }
            DisconnectedScreen.open(gui, title, reason, ScreenText.tr(context, if (toList) "gui.toMenu" else "gui.toTitle"), retry, report?.link, report?.file?.parentFile?.toPath()) {
                if (returnToMenu(null, request)) {
                    if (toList) openMultiplayer() else openTitle()
                }
            }
        }
    }

    private fun fail(request: Attempt, error: Throwable, transfer: Boolean = false, server: Boolean = true) {
        if (attempt !== request) return
        showDisconnected(request, DisconnectMessages.title(transfer, false, request.quickPlay, context), DisconnectMessages.connectFailed(error, context = context), server)
    }

    /** Writes a disconnection report for packet handling errors and internal exceptions once configuration or play was reached. */
    private fun report(join: SessionOwner, error: Throwable): Report? {
        val session = join.session
        val pipeline = (session.connection as? NetworkConnection)?.client != null && error !is NetworkException && generateSequence(error) { it.cause }.none { it is ReadTimeoutException || it is ConnectException || it is UnknownHostException || it is NoRouteToHostException }
        if (error !is PacketHandleException && !pipeline) return null
        if (!join.configured || !DisconnectMessages.reportable(error)) return null
        return Report(DisconnectReport.save(session, error), session.serverLinks.find(ServerLink.REPORT_BUG)?.uri)
    }

    /** A fatal error kind of the session this client holds goes to the main loop (spec other/gaps-9 statement 1.8.3); one of a session already left is dropped. */
    private fun fatal(join: SessionOwner, error: Throwable) = ClientCrashes.fatalKind(error) && (owner !== join || ClientCrashes.forward(error))

    private fun errorReason(join: SessionOwner, error: Throwable): ChatComponent {
        val session = join.session
        generateSequence(error) { it.cause }.filterIsInstance<ChatDisconnectException>().firstOrNull()?.let { chat ->
            return runCatching { session.language.forceTranslate(minecraft(chat.reason), data = *chat.arguments) }.getOrElse { ChatComponent.of(chat.reason) }
        }
        val connection = session.connection as? NetworkConnection
        return if (join.connected || error is PacketHandleException) DisconnectMessages.reason(error, context) else DisconnectMessages.connectFailed(error, connection?.address?.toString(), connection?.address?.hostname, context = context)
    }

    private fun cancel(join: SessionOwner) {
        if (!returnToMenu(join)) return
        if (join.session.server != null && !join.attempt.toTitle) openMultiplayer() else openTitle()
    }

    private fun returnToMenu(join: SessionOwner?, expected: Attempt? = join?.attempt ?: attempt): Boolean {
        if (join != null && !release(join)) return false
        synchronized(sessionLock) {
            if (attempt !== expected || owner != null || state == ClientStates.QUITTING) return false
            attempt = null
            state = ClientStates.TITLE
            return true
        }
    }

    fun retry() {
        attempt?.let { retry(it) }
    }

    private fun retry(request: Attempt) {
        if (disconnected(request)) request.retry?.invoke()
    }

    fun backToServerList() {
        if (returnToMenu(owner)) openMultiplayer()
    }

    fun backToTitle() = leavePlay()

    /** Leaves the session for the title screen, or, with [title] false (the out-of-memory recovery, which opens its own screen), only for the title state. */
    fun leavePlay(title: Boolean = true) {
        if (returnToMenu(owner) && title) openTitle()
    }

    /** A failed reload on the pack thread must not abort a replacement queued behind it. */
    internal fun abortPackReload() {
        val join = owner
        if (join?.packsBound == false) return
        if (join != null) {
            if (returnToMenu(join, join.attempt)) openTitle()
            return
        }
        // No live owner: a failed recovery after disconnect must still reach the title screen (data/resource-packs 41),
        // but must not cancel a supplier or transfer still resolving a new connection.
        synchronized(sessionLock) {
            if (state == ClientStates.QUITTING) return
            if (state != ClientStates.DISCONNECTED && attempt?.closing != true) return
            attempt = null
            state = ClientStates.TITLE
        }
        openTitle()
    }

    /** Disconnects from [session] and shows [reason] on the disconnect screen */
    fun leave(session: PlaySession, reason: ChatComponent) {
        synchronized(sessionLock) {
            owner?.takeIf { it.session === session }?.let {
                it.reason = reason
                it.terminal = true
                it.ending = true
                it.timings?.ready = false
            }
        }
        session.terminate()
    }

    fun disconnectToMultiplayer() {
        val join = owner ?: return
        markTerminal(join)
        sessionTask(join) {
            if (returnToMenu(join)) openMultiplayer()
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
        rendering.runOnRenderThread { if (state == ClientStates.TITLE) gui()?.gui?.open(TitleScreen) }
    }

    private fun openMultiplayer() {
        rendering.runOnRenderThread {
            if (state != ClientStates.TITLE) return@runOnRenderThread
            val gui = gui()?.gui ?: return@runOnRenderThread
            gui.open(TitleScreen)
            gui.push(MultiplayerScreen)
        }
    }

    /** Stop the session before detaching it. Never wait for termination, pack reloads or rendering under the ownership lock. */
    private fun release(join: SessionOwner, transfer: Boolean = false): Boolean {
        val session = join.session
        synchronized(sessionLock) {
            if (owner !== join) return false
            join.terminal = true
            join.ending = true
            join.timings?.ready = false
            PackService.leave(session, keep = transfer && (session.connection as? NetworkConnection)?.lastState == ProtocolStates.PLAY)
            join.timings?.let(context::clearJoin)
            if (onPlay?.first === session) onPlay = null
            releases++
            owner = null
        }
        join.packsReady.countDown()
        try {
            // The listener lock may block; never hold ownership or the per-session lock while doing this.
            join.kickListener?.let { session.events.unregister(it) }
            join.kickListener = null
            val handler = join.transferHandler
            join.transferHandler = null
            synchronized(lockFor(session)) {
                if (handler != null && session.transferHandler === handler) session.transferHandler = null
                val newer = synchronized(sessionLock) { owner?.session === session }
                // A kicked/errored session already terminated keeps its terminal state instead of being normalized to DISCONNECTED.
                if (!newer && !session.closed) session.terminate()
            }
            if (context.session === session) {
                ignoreAll { rendering.detachSession(session) }
            }
            ignoreAll { applyPendingEnvironment() }
        } finally {
            synchronized(sessionLock) {
                releases--
                resumeAttach()
            }
        }
        return true
    }

    fun stop() {
        packs?.fence()
        val join = synchronized(sessionLock) {
            state = ClientStates.QUITTING
            attempt = null
            sessionTasks.shutdownNow()
            owner
        }
        join?.session?.let { ignoreAll { it.releaseAssets() } }
        join?.let { release(it) }
        val renderThread = runCatching { Thread.currentThread() === context.thread }.getOrDefault(false)
        if (!renderThread && Thread.currentThread().name != "Client session") {
            ignoreAll { sessionTasks.awaitTermination(30, TimeUnit.SECONDS) }
        }
        packs?.uninstall()
        packs = null
        notifications.stop()
        rendering.stop()
        MonotonicClock.freeze()
        environment.assets.unload()
        synchronized(environmentLock) {
            pendingEnvironment?.takeIf { it !== environment }?.assets?.unload()
            pendingEnvironment = null
        }
        if (instance === this) instance = null
    }

    private fun gui(): GUIRenderer? = context.renderer[GUIRenderer]

    private var onPlay: Pair<PlaySession, () -> Unit>? = null

    fun openScreen(open: (GUIRenderer) -> Unit) {
        rendering.runOnRenderThread { gui()?.let(open) }
    }

    /** Survives the supplier and the disconnected screen, without retaining an ended session or its observers. */
    private class Attempt(val quickPlay: Boolean = false, val serverList: Boolean = false, var retry: (() -> Unit)? = null) {
        val toTitle get() = quickPlay && !serverList
        @Volatile
        var closing = false
    }

    private class Report(val file: File?, val link: URI?)

    private class SessionOwner(val session: PlaySession, val attempt: Attempt, val timings: JoinTimings?) : ObserverOwner {
        override val heldObservers = ObserverOwner.holder()
        // Direct enterPlay supports re-attaching a previously detached session; ended kicked/errored sessions are terminal.
        val reattaching = timings == null && session.closed && session.state == PlaySessionStates.DISCONNECTED && session.error == null
        val packsReady = CountDownLatch(1)
        var attachPending = false
        @Volatile var packsBound = timings == null
        @Volatile var ending = false
        @Volatile var terminal = false
        @Volatile var connected = false
        @Volatile var configured = false
        @Volatile var reason: ChatComponent? = null
        var kickListener: CallbackEventListener<KickEvent>? = null
        var transferHandler: ((String, Int, Map<String, String>) -> Unit)? = null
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
