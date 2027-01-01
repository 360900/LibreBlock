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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.data.accounts.Account
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.language.OwnText
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.singleplayer.CrashKind
import org.libreblock.singleplayer.SingleplayerCrashException
import org.libreblock.singleplayer.SingleplayerEndpoint
import org.libreblock.singleplayer.SingleplayerEulaException
import org.libreblock.singleplayer.SingleplayerDiskSpaceException
import org.libreblock.singleplayer.SingleplayerException
import org.libreblock.singleplayer.SingleplayerJavaException
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerState
import org.libreblock.singleplayer.SingleplayerTerrainConsentException
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.terminal.cli.CLI
import java.util.concurrent.CountDownLatch

/**
 * Starts a world; with [launch], restarts the running world of [manager] instead and hands the new session to [joined] before it connects.
 * Opened by the world list's [flows], the server's world upgrade and, when it [open]s an existing world, data pack failure follow spec ui/world-list
 * statement 41 steps 6 and 7; [safeMode] starts with only the built-in data pack.
 */
class StartingWorldScreen(
    guiRenderer: GUIRenderer,
    private val world: SingleplayerWorld,
    private val store: WorldStore,
    private val manager: SingleplayerManager = SingleplayerManager(store),
    private val launch: ((Account) -> SingleplayerEndpoint)? = null,
    title: Any? = null,
    private val account: Account? = null,
    private val flows: WorldFlows? = null,
    private val open: Boolean = false,
    private val safeMode: Boolean = false,
    private val onFailure: (() -> Unit)? = null,
    private val repairTerrain: Boolean = false,
    private val joined: (PlaySession) -> Unit = {},
) : Menu(guiRenderer), EscapeHandler {
    private val status = TextElement(guiRenderer, "singleplayer.starting".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val cancelButton = ButtonElement(guiRenderer, ScreenText.tr(context, "gui.cancel")) { cancel() }

    @Volatile
    private var cancelled = false

    @Volatile
    private var stopped = false

    /** Cancelled while the server rewrites the world: the screen stays with its status until the server ended. */
    private var leaving = false
    private var worker: Thread? = null
    private val joinDecided = CountDownLatch(1)
    private var upgrading = false
    private var outcome: UpgradeWorldScreen.Outcome? = null
    private var shownDetail: String? = null

    /** The first heading, above the status line. */
    val heading = TextElement(guiRenderer, title ?: ScreenText.tr(context, when {
        world.creation != null -> PREPARING
        open -> RESOURCES
        else -> READING
    }), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))

    init {
        this += heading
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        this += status
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        this += cancelButton
    }

    override fun onOpen() {
        super.onOpen()
        if (worker != null) return
        worker = Thread({ start() }, "singleplayer-start").apply {
            isDaemon = true
            start()
        }
    }

    /** A generic message screen: Escape does nothing. */
    override fun onEscape() = Unit
    override val closesOnEscape get() = false
    override val narrateNavigation get() = false

    override fun tick() {
        super.tick()
        if (flows != null && !upgrading && manager.upgrade != null && !cancelled) {
            upgrading = true
            guiRenderer.gui.push(UpgradeWorldScreen(guiRenderer, { manager.upgrade }, { manager.state.isTerminal }, ::stop, ::upgraded))
        }
        if (leaving && stopped) return leave()
        val progress = manager.progress
        val detail = if (progress.state == SingleplayerState.BACKING_UP) ScreenText.tr(context, "selectWorld.waitingForBackup.title").message
        else progress.status?.text()?.message ?: progress.detail ?: return
        if (shownDetail == detail) return
        shownDetail = detail
        status.text = detail
    }

    private fun upgraded(outcome: UpgradeWorldScreen.Outcome) {
        if (cancelled || this.outcome == outcome || this.outcome == UpgradeWorldScreen.Outcome.ABORTED || this.outcome == UpgradeWorldScreen.Outcome.CANCELLED) return
        this.outcome = outcome
        flows?.upgraded(this, outcome)
    }

    /** Waits after an upgrade until the player chose to join now, or left. */
    private fun awaitJoin() = joinDecided.await()

    /** Statement 58: the player joins the upgraded world; the start goes on behind the screens shown since. */
    fun join() {
        joinDecided.countDown()
        val self = guiRenderer.gui.find(this) ?: return
        guiRenderer.gui.rearrange { stack -> stack.subList(0, stack.indexOf(self).coerceAtLeast(0)).clear() }
    }

    /** Shows [screen] over this one, in place of the screens shown since. */
    fun over(screen: LayoutedElement) {
        val self = guiRenderer.gui.find(this) ?: return guiRenderer.gui.push(screen)
        val layouted = guiRenderer.gui.layout(screen)
        guiRenderer.gui.rearrange { stack ->
            stack.subList(0, stack.indexOf(self).coerceAtLeast(0)).clear()
            stack.add(0, layouted)
        }
    }

    /** Stops the start and its server without leaving; the caller shows what follows. */
    fun abort() {
        if (cancelled) return
        cancelled = true
        joinDecided.countDown()
        stop()
    }

    /** Returns at once; [stopped] tells when the start and its server ended. */
    private fun stop() {
        val worker = worker
        val cancelStart = manager.requestCancel(worker)
        val stop = {
            try {
                cancelStart()
            } finally {
                stopped = true
            }
        }
        if (flows != null) flows.stop(world, stop) else Thread(stop, "singleplayer-cancel").apply {
            isDaemon = true
            start()
        }
    }

    private fun start() {
        var preload: SessionPreload? = null
        try {
            val account = this.account ?: guiRenderer.environment.account ?: guiRenderer.environment.profiles.account.selected ?: throw SingleplayerException(OwnText("singleplayer.error.no_account"))
            val version = Versions[VersionLoader.VANILLA] ?: throw SingleplayerException(OwnText("singleplayer.error.no_version", VersionLoader.VANILLA))
            val profiles = guiRenderer.environment.profiles
            val loading = context.rendering.client?.preload?.take(profiles, version) ?: SessionPreload(profiles, version).start()
            preload = loading
            val endpoint = launch?.invoke(account) ?: manager.start(world, account, safeMode = safeMode, repairTerrain = repairTerrain, requireTerrainConsent = open)
            if (flows != null && manager.upgrade != null) awaitJoin()
            if (cancelled) {
                drop(loading)
                manager.cancel()
                return
            }
            context.queue += {
                if (cancelled) {
                    // The cancel already stops the manager.
                    drop(loading)
                } else {
                    // Built only now: a session registers itself as the command line's on creation.
                    val session = PlaySession(
                        connection = NetworkConnection(ServerAddress(endpoint.host, endpoint.port), native = true, local = true),
                        account = account,
                        version = version,
                        profiles = profiles,
                        preload = loading,
                    )
                    try {
                        manager.attach(session)
                        SingleplayerSessions.attach(session, manager)
                        session.load.nextCloseDelay = if (manager.created) NEW_WORLD_CLOSE_DELAY else 0L
                        val levelName = LevelData.name(store.saveFolder(world)) ?: world.name
                        QuickPlayLog.world = QuickPlayLog.WorldData(QuickPlayLog.Type.SINGLEPLAYER, store.label(world), levelName)
                        joined(session)
                        context.rendering.client?.connect(session)
                    } catch (failure: Throwable) {
                        manager.detach()
                        SingleplayerSessions.detach(session)
                        if (CLI.session === session) CLI.session = null
                        drop(loading)
                        manager.stopAsync()
                        showError(failure)
                    }
                }
            }
        } catch (failure: Throwable) {
            preload?.let(::drop)
            if (!cancelled) failed(failure)
        }
    }

    /** No session takes [preload]: the client never left the menu, so nothing else loads for the next join. */
    private fun drop(preload: SessionPreload) {
        preload.close()
        context.rendering.client?.prepareJoin()
    }

    /** A failed upgrade aborts it, data packs that failed to load are the open flow's after the upgrade was confirmed; a created world shows the error. */
    private fun failed(failure: Throwable) {
        val flows = flows
        val upgrade = manager.upgrade
        if (flows != null && upgrade != null && failure !is SingleplayerDiskSpaceException) {
            if (upgrade.failed || !upgrade.finished) return run { context.queue += { upgraded(UpgradeWorldScreen.Outcome.ABORTED) } }
            awaitJoin()
            if (cancelled) return
        }
        if (flows != null && open && (failure as? SingleplayerCrashException)?.crashReport?.kind == CrashKind.DATA_PACKS) return run { context.queue += { if (!cancelled) flows.dataPacks(world, safeMode) } }
        context.queue += {
            if (!cancelled) {
                flows?.abandon()
                showError(failure)
            }
        }
    }

    private fun cancel() {
        if (cancelled) return
        leaving = manager.rewriting
        cancelButton.disabled = leaving
        abort()
        if (!leaving) leave()
    }

    private fun leave() {
        leaving = false
        flows?.abandon()
        guiRenderer.gui.pop()
    }

    private fun showError(failure: Throwable) {
        val error = manager.error
        val diskSpace = failure is SingleplayerDiskSpaceException || error?.kind == CrashKind.DISK_SPACE
        if (!diskSpace && failure !is SingleplayerTerrainConsentException) {
            onFailure?.let {
                it()
                return
            }
        }
        val lines = ArrayList<String>()
        when {
            diskSpace -> lines += ScreenText.tr(context, CrashKind.DISK_SPACE_TEXT).message
            failure is SingleplayerEulaException -> lines += failure.hint!!.text().message
            else -> {
                lines += (error?.text ?: OwnText.of(failure) ?: OwnText.plain(failure.toString())).text().message
                error?.hint?.let { lines += it.text().message }
            }
        }
        (error?.crash ?: (failure as? SingleplayerCrashException)?.crashReport)?.let { lines += IntegratedLanguage.ownText("singleplayer.error.log_file", it.logFile.toString()).message }
        DisconnectedScreen.open(
            guiRenderer,
            ChatComponent.of("singleplayer.error.title".i18n()),
            ChatComponent.of(lines.joinToString("\n")),
            ScreenText.tr(context, "gui.toTitle"),
        ) {
            context.rendering.client?.backToTitle() ?: guiRenderer.gui.open(TitleScreen)
        }
    }

    companion object {
        /** The first heading: a world made with the Create World screen, an existing one loading its data packs in the server, or another one. */
        const val PREPARING = "createWorld.preparing"
        const val RESOURCES = "selectWorld.resource_load"
        const val READING = "selectWorld.data_read"
        const val NEW_WORLD_CLOSE_DELAY = 500L
    }
}
