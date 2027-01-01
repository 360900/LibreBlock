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

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.client.Client
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.language.OwnText
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.singleplayer.creation.CreationFiles
import org.libreblock.singleplayer.creation.GenerationRepair
import org.libreblock.singleplayer.management.KickPlayer
import org.libreblock.singleplayer.management.ManagedMessage
import org.libreblock.singleplayer.management.ManagementClient
import org.libreblock.singleplayer.management.ManagementException
import org.libreblock.singleplayer.management.ManagementProtocolException
import org.libreblock.singleplayer.management.ManagedOperator
import org.libreblock.singleplayer.management.ManagedPlayer
import org.libreblock.singleplayer.management.ManagementMessage
import org.libreblock.singleplayer.management.ManagementSchema.Notification
import org.libreblock.singleplayer.management.ManagementSchema.Setting
import org.libreblock.singleplayer.management.ServerManagement
import org.libreblock.singleplayer.management.TypedGameRule
import org.libreblock.singleplayer.process.ChunkFailure
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.process.ServerStartException
import org.libreblock.singleplayer.process.WorldOptimize
import org.libreblock.singleplayer.process.WorldUpgrade
import org.libreblock.singleplayer.runtime.FabricRuntime
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeTasks
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.server.LaunchFiles
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeSource
import kotlin.time.Instant
import kotlin.time.TimeMark

class SingleplayerManager(
    private val store: WorldStore = WorldStore(),
    private val runtime: SingleplayerRuntime = FabricRuntime(store.root),
    private val crashes: CrashHandler = CrashHandler(),
    private val retries: RetryPolicy = RetryPolicy(),
    private val accepted: () -> Boolean = { OtherProfileManager.selected.singleplayer.eula },
    private val javaVersion: Int = Runtime.version().feature(),
    private val gameVersion: String = VersionLoader.VANILLA,
    private val entityScaling: () -> Double = { GameOptionsManager.options.entityDistanceScaling.value },
    private val lowDiskNotice: () -> Unit = HostNotices::lowDiskSpace,
    private val usableSpace: (Path) -> Long? = WorldFiles::usableSpace,
    private val stopLimit: Duration = ServerHandle.STOP_LIMIT,
    private val pauseClock: TimeSource = TimeSource.Monotonic,
) : WorldHost {
    var state by observed(SingleplayerState.IDLE)
        private set
    var progress by observed(SingleplayerProgress(SingleplayerState.IDLE))
        private set
    var error by observed<SingleplayerError?>(null)
        private set
    var crash by observed<CrashReport?>(null)
        private set

    /** The world file upgrade of the current start, null while none ran. */
    var upgrade by observed<WorldUpgrade?>(null)
        private set

    /** How far the optimising server of the current start is, null until it told. */
    @Volatile
    var optimized: WorldOptimize? = null
        private set

    var world: SingleplayerWorld? = null
        private set
    val worldName: String? get() = world?.name

    /** The hosted server's message of the day: the host name and the level name. */
    val motd: String? get() = world?.let { LanHost.motd(player, it.name) }
    var directory: Path? = null
        private set
    private var lock: WorldLock? = null
    private var session: WorldLock? = null
    private var player = ""
    private var optimize: Optimize? = null
    private var safeMode = false
    @Volatile
    private var server: ServerHandle? = null

    /** The server optimises or upgrades the world, so a stop only takes effect once that is done. */
    val rewriting get() = server?.rewriting == true

    /** The client exited while the server rewrote the world: it goes on without the client, and its record stays. */
    private var left = false

    /** The server whose guests Save and Quit already removed, so stopping it does not remove them again. */
    @Volatile
    private var guestsRemoved: ServerHandle? = null
    private var watchdog: Thread? = null
    private var hook: Thread? = null
    private var startedAt = 0L

    /** The option values the running server has. */
    private val followed = ConcurrentHashMap<Setting, Int>()

    /** The pause state last handed to the running server. */
    @Volatile
    private var held = false

    @Volatile
    private var freezeRequested = false

    /** Guards [froze] and the console lines that change it. */
    private val freezing = Any()
    private val recording = Any()

    /** The running server's world was frozen because the game is paused. */
    private var froze = false
    private var pauseSaves = PauseSaves()
    private var usedPorts = mutableSetOf<Int>()
    private var installed: InstalledRuntime? = null

    /** From before the first launch of a start whose world nobody joined yet; put back when it is cancelled. */
    private var files: LaunchFiles? = null

    /** The last start created the world. */
    var created = false
        private set
    private var online = false
    private var playerId: UUID? = null
    private var lan = false
    private var broadcast: LanHost.Broadcast? = null
    private val overridden = mutableMapOf<UUID, ManagedOperator?>()
    @Volatile
    private var temporaryOperator = false

    @Volatile
    var difficultyLockClosed = false
        private set

    private val tasks = ProfilingSources.newSingleThreadExecutor("singleplayer-host") { Thread(it, "singleplayer-host").apply { isDaemon = true } }
    private val pauseTasks = ProfilingSources.newSingleThreadExecutor("singleplayer-pause") { Thread(it, "singleplayer-pause").apply { isDaemon = true } }

    @Volatile
    private var attached: PlaySession? = null

    /** A hosted world starts unpublished on every start. */
    @Volatile
    override var published = false
        private set
    @Volatile
    override var publishedPort: Int? = null
        private set

    /** Publishing was attempted since the world was opened; stays on when it failed or the world is unpublished again. */
    @Volatile
    var socialOnline = false

    /** The account's block list was asked for since [socialOnline] is on. */
    @Volatile
    var blockListAsked = false

    /**
     * Guest command access: read from the saved operator levels at every start and by [refresh], or the value handed over,
     * which is kept over publishing restarts.
     */
    @Volatile
    override var commandAccess = false
        private set

    /** Guest command access was handed over during this run: only then are the guests' operator levels rewritten. */
    @Volatile
    private var accessChosen = false

    /** Forced game mode: on at every start, not saved, kept over publishing restarts. The server's own setting also moves operators, so it stays off. */
    @Volatile
    override var forcedGameMode = true
        private set

    /** The default game mode handed over with `/defaultgamemode`, which leaves `serversettings/game_mode` stale until the next start. */
    @Volatile
    private var staleDefault: Gamemodes? = null

    @Volatile
    private var stopping = false

    /** Whether the world ends because the player or the end of the client asked for it. */
    val ending get() = stopping || exiting

    /** Stops asked for and not done yet. While there is one, a start (also one that only begins now) ends at its next step or wait and stops its server. */
    private val stops = AtomicInteger()
    private val stopRequested: () -> Boolean = { stops.get() > 0 }

    /** The server whose unexpected exit was recorded last. */
    private var crashed: ServerHandle? = null

    /** The hosted server is saving the world, from its `server/saving` to its `server/saved` notification. */
    @Volatile
    var saving = false
        private set

    /** Launch options of an optimize run (`--forceUpgrade`, `--eraseCache`); the world is not marked as played. */
    data class Optimize(val eraseCache: Boolean)

    @Synchronized
    /**
     * [online]: the account is signed in online, so the server runs in online mode and knows the player by [id].
     * [safeMode]: the server loads only the built-in data pack.
     */
    fun start(
        world: SingleplayerWorld, player: String, optimize: Optimize? = null, online: Boolean = false, id: UUID? = null,
        safeMode: Boolean = false, repairTerrain: Boolean = false, requireTerrainConsent: Boolean = false,
    ): SingleplayerEndpoint {
        check(state == SingleplayerState.IDLE || state.isTerminal) { "Singleplayer is already ${state.name.lowercase()}" }

        this.world = world
        this.optimize = optimize
        this.safeMode = safeMode
        this.upgrade = null
        this.optimized = null
        this.directory = null
        this.lock = null
        this.player = player
        this.server = null
        this.files = null
        this.left = false
        this.error = null
        this.crash = null
        this.stopping = false
        this.startedAt = 0L
        this.usedPorts = mutableSetOf()
        this.online = online
        this.playerId = id.takeIf { online }
        this.lan = false
        this.published = false
        this.publishedPort = null
        this.socialOnline = false
        this.blockListAsked = false
        this.commandAccess = false
        this.accessChosen = false
        this.forcedGameMode = true
        this.staleDefault = null
        this.overridden.clear()
        this.guestsRemoved = null
        this.attached = null
        this.pauseSaves = PauseSaves()
        this.difficultyLockClosed = false
        this.retries.reset()

        if (!accepted()) {
            val failure = SingleplayerEulaException()
            fail(failure.text, failure.hint)
            throw failure
        }

        report(SingleplayerState.PREPARING, "singleplayer.progress.locking")
        if (!installHook()) {
            report(SingleplayerState.STOPPED, "singleplayer.progress.stopped")
            throw SingleplayerCancelledException()
        }
        try {
            lock = store.lock(world)
        } catch (failure: WorldLockedException) {
            removeHook()
            val error = SingleplayerException(failure.text, if (failure is WorldInUseException) OwnText("singleplayer.error.in_use.hint", failure.server.pid.toString()) else OwnText("singleplayer.error.locked.hint"))
            fail(error.text, error.hint)
            throw error
        } catch (failure: Throwable) {
            removeHook()
            val error = if (DiskSpaceFailure.causedBy(failure)) SingleplayerDiskSpaceException(failure) else SingleplayerException(OwnText.of(failure) ?: OwnText("singleplayer.error.lock_failed"), cause = failure)
            fail(error.text, error.hint, kind = if (error is SingleplayerDiskSpaceException) CrashKind.DISK_SPACE else null)
            throw error
        }

        val directory = checkNotNull(lock).path.parent
        this.directory = directory
        return releasing {
            checkStop()
            val stale = StaleProcesses.detect(directory)
            if (stale.isNotEmpty()) {
                report(SingleplayerState.PREPARING, "singleplayer.progress.stale_processes")
                val remaining = StaleProcesses.kill(RuntimeTasks.cancellable(stopRequested) { StaleProcesses.stop(directory, stale, stopLimit) })
                if (remaining.isNotEmpty()) {
                    throw SingleplayerException(
                        OwnText("singleplayer.error.stale_process", remaining.joinToString { it.pid.toString() }),
                        OwnText("singleplayer.error.stale_process.hint"),
                    )
                }
            }
            StaleProcesses.clear(directory)
            ServerFiles.clearTemporaryOperator(directory, hostId)

            val save = store.saveFolder(world)
            if ((repairTerrain || requireTerrainConsent) && WorldFiles.initialized(save)) {
                if (repairTerrain) {
                    GenerationRepair.repair(world, save, store.backups, confirmed = true, checkStop = ::checkStop, exclude = store.exclusions(world, directory)) {
                        set(SingleplayerState.BACKING_UP, null)
                    }
                } else if (requireTerrainConsent) {
                    WorldLock.acquireSession(save).use {
                        if (GenerationRepair.needsConsent(save)) throw SingleplayerTerrainConsentException()
                    }
                }
            }
            checkStop()

            report(SingleplayerState.INSTALLING, "singleplayer.progress.checking_runtime")
            val manifest = RuntimeTasks.cancellable(stopRequested) { runtime.resolve(gameVersion) }
            if (javaVersion < manifest.java) throw SingleplayerJavaException(manifest.java, javaVersion)
            val installed = Progress(SingleplayerState.INSTALLING).use { RuntimeTasks.cancellable(stopRequested) { runtime.install(manifest, it) } }
            this.installed = installed

            readSaved(directory)
            launch(installed)
        }
    }

    /** Runs [launch]; whatever ends it early releases the world. */
    private inline fun <T> releasing(launch: () -> T): T {
        try {
            return launch()
        } catch (failure: SingleplayerCancelledException) {
            endStart()
            throw failure
        } catch (failure: SingleplayerCrashException) {
            throw failure
        } catch (failure: Throwable) {
            val error = when {
                failure is SingleplayerDiskSpaceException -> failure
                DiskSpaceFailure.causedBy(failure) -> SingleplayerDiskSpaceException(failure)
                failure is SingleplayerException -> failure
                failure is IllegalArgumentException -> SingleplayerException(OwnText.of(failure) ?: CrashKind.CONFIGURATION.text, CrashKind.CONFIGURATION.hint, cause = failure)
                else -> SingleplayerException(OwnText.of(failure) ?: OwnText("singleplayer.error.title"), cause = failure)
            }
            abandon(error.text, error.hint, error.report, kind = if (error is SingleplayerDiskSpaceException) CrashKind.DISK_SPACE else error.report?.kind)
            throw error
        }
    }

    /** Online mode follows [account]: true for an account signed in online, false for an offline one. */
    fun start(
        world: SingleplayerWorld, account: Account, optimize: Optimize? = null, safeMode: Boolean = false,
        repairTerrain: Boolean = false, requireTerrainConsent: Boolean = false,
    ) = start(world, account.username, optimize, online(account), account.uuid, safeMode, repairTerrain, requireTerrainConsent)

    /** Stops the world. A start still running ends at once, also when its server never gets ready, and its server is stopped like any other. */
    fun stop() = requestStop(cancelled = false)()

    /** [stop] for a start [worker] runs, also when it has not reached this manager yet, or whose ready world nobody joined; returns once both ended. */
    fun cancel(worker: Thread? = null) = requestCancel(worker)()

    /** Requests cancellation now; the returned action waits for the worker and releases the world off the render thread. */
    internal fun requestCancel(worker: Thread?) = requestStop(cancelled = true) { worker?.join() }

    private fun requestStop(cancelled: Boolean, wait: () -> Unit = {}): () -> Unit {
        stops.incrementAndGet()
        return {
            try {
                wait()
            } finally {
                synchronized(this) {
                    try {
                        stopNow(cancelled && attached == null)
                    } finally {
                        stops.decrementAndGet()
                    }
                }
            }
        }
    }

    private fun checkStop() {
        if (stopRequested()) throw SingleplayerCancelledException()
    }

    private fun stopNow(cancelled: Boolean) {
        if (state == SingleplayerState.IDLE || state.isTerminal) {
            cleanup(keepLock = false)
            return
        }

        beginStop()
        release(cancelled)
    }

    /** A start that was stopped: nobody joined its world and nothing was published, so its server is only stopped. */
    private fun endStart() {
        stopping = true
        watchdog?.interrupt()
        report(SingleplayerState.STOPPING, "singleplayer.progress.stopping")
        release(cancelled = true)
    }

    private fun release(cancelled: Boolean = false) {
        val server = server
        cleanup(keepLock = true, cancelled)
        lock?.close()
        lock = null
        session?.close()
        session = null
        if (server != null && !left) world?.let {
            if (directory != null) readLevel(it)
            it.lastExit = ExitRecord(server.exitCode, expected = true)
            ignoreAll { store.save(it) }
        }
        report(SingleplayerState.STOPPED, "singleplayer.progress.stopped")
    }

    private fun beginStop() {
        if (stopping) return
        // The guests lose their connection anyway, and waiting for the API would take from the time the exit has for the save.
        if (!exiting) ignoreAll { unpublish() }
        stopping = true
        releasePause()
        watchdog?.interrupt()
        report(SingleplayerState.STOPPING, "singleplayer.progress.stopping")
    }

    /** Waits on the saving screen without holding the manager lock, so shutdown can still apply its bounded stop. */
    fun saveAndStop() {
        val saving = synchronized(this) {
            val server = server ?: return
            beginStop()
            server
        }
        ignoreAll { recordProcess(saving, asked = true) }
        saving.requestStop()
        saving.awaitExit(Duration.INFINITE)
        synchronized(this) { if (server === saving) stop() }
    }

    /** Whether [endSaving] may end the server: it was asked to stop, still runs and does not rewrite the world. */
    val canEndSaving get() = stopping && server?.let { it.isAlive && !it.rewriting } == true

    /** The last lines the server wrote. */
    val serverLog get() = server?.logTail ?: emptyList()

    /** The player gives up on a server [saveAndStop] waits for: it is terminated, then killed. Returns once it ended. */
    fun endSaving() {
        val server = server ?: return
        if (!canEndSaving) return
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: the player ended the server before it had saved the world" }
        ignoreAll { server.stop(graceful = Duration.ZERO) }
    }

    /** Sets the world's difficulty through the management API, or with `/difficulty` on the console. */
    fun difficulty(difficulty: String) {
        require(difficulty in LevelData.DIFFICULTIES) { "Invalid difficulty: $difficulty" }
        api(Setting.DIFFICULTY.setter) { it.set(Setting.DIFFICULTY, difficulty) } ?: console("difficulty $difficulty")
    }

    /** Called after each unpaused tick: the server's view distance follows the render distance option, at least 2. */
    fun followViewDistance(option: Int) {
        follow(Setting.VIEW_DISTANCE, maxOf(2, option))
    }

    /** Like [followViewDistance], for the simulation distance option. */
    fun followSimulationDistance(option: Int) = follow(Setting.SIMULATION_DISTANCE, option)

    /** Like [followViewDistance], for the entity distance option. */
    fun followEntityDistance() = follow(Setting.ENTITY_BROADCAST_RANGE, entityRange())

    private fun follow(setting: Setting, value: Int) {
        val target = server ?: return
        if (followed.put(setting, value) == value) return
        tasks.execute { if (server === target) api(setting.setter) { it.set(setting, value) } } // a tick must not wait for the answer
    }

    private fun entityRange() = ServerConfig.entityRange(runCatching(entityScaling).getOrDefault(1.0))

    /** An unanswered save request must not delay a later freeze or thaw. */
    private fun saveOnPause(target: ServerHandle, session: PlaySession) {
        val saves = pauseSaves
        tasks.execute {
            if (!followingPause(target, session) || saves.next?.hasNotPassedNow() == true) return@execute
            saves.next = pauseClock.markNow() + PAUSE_SAVE_INTERVAL
            try {
                val management = target.management?.takeIf { it.client.isOpen }
                if (management == null) target.console("save-all")
                else management.save(flush = false, deadline = TimeSource.Monotonic.markNow() + PAUSE_SAVE_LIMIT)
            } catch (error: Exception) {
                if (followingPause(target, session)) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not save the paused world: $error" }
            }
        }
    }

    private class PauseSaves(var next: TimeMark? = null)

    private fun followingPause(target: ServerHandle, session: PlaySession) =
        server === target && attached === session && !ending && !stopRequested() && publishedPort == null && target.isAlive

    /**
     * Called at each client tick. The server cannot pause while a player is online, so its world is frozen while the game is [paused];
     * a world a command froze ([frozen]) stays as it is. Without an attached session (leaving, or restarting to publish) nothing is frozen.
     */
    fun followPause(paused: Boolean, frozen: Boolean) {
        val target = server ?: return
        val session = attached ?: return
        if (publishedPort != null || ending || stopRequested()) return
        val entering = paused && !held
        val freeze = paused && (!frozen || freezeRequested)
        if (paused == held && freeze == freezeRequested) return
        held = paused
        freezeRequested = freeze
        pauseTasks.execute {
            synchronized(freezing) {
                if (!followingPause(target, session)) return@execute
                if (freeze) freeze() else if (thaw()) unmark()
                if (entering) saveOnPause(target, session)
            }
        }
    }

    /** The mark is written first: a client that dies while paused leaves it for the next start. */
    private fun freeze() {
        if (froze) return
        try {
            directory?.let { Files.writeString(it.resolve(PAUSED), "") }
        } catch (error: IOException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: could not mark the world as paused: ${error.message}" }
        }
        ignoreAll {
            console(FREEZE)
            froze = true
        }
    }

    /** Whether a world frozen for the pause was released. */
    private fun thaw(): Boolean {
        if (!froze) return false
        froze = false
        return ignoreAll { console(UNFREEZE); true } == true
    }

    private fun unmark() {
        directory?.let { ignoreAll { Files.deleteIfExists(it.resolve(PAUSED)) } }
    }

    /**
     * The server is about to stop, so the pause ends for it. The mark stays, because the server may stop before it runs the line:
     * the next start releases the world again.
     */
    private fun releasePause() = synchronized(freezing) {
        held = false
        freezeRequested = false
        thaw()
    }

    /** Releases a world an earlier run froze for the pause; one a player froze has no mark and stays frozen. */
    private fun releaseMarked() = synchronized(freezing) {
        if (directory?.let { Files.exists(it.resolve(PAUSED)) } != true) return@synchronized
        if (ignoreAll { console(UNFREEZE); true } == true) unmark()
    }

    override fun setDifficulty(difficulty: Difficulties) = difficulty(difficulty.name.lowercase())

    /** The world's game rules, or null without the management API. */
    fun gameRules(): List<TypedGameRule>? = api("gamerules") { it.gameRules() }

    /** Sets a game rule through the management API, or with `/gamerule` on the console. */
    fun gameRule(key: String, value: Any) {
        require(value is Boolean || value is Int) { "Invalid game rule value: $value" }
        settleRules(setOf(key))
        api("gamerules/update") { it.updateGameRule(key, value) } ?: console("gamerule $key $value")
    }

    /** The player set the rules [keys] in the running world: the next start must not bring a pending first choice back. */
    fun settleRules(keys: Set<String>) {
        val world = world ?: return
        if (world.creation?.gameRules?.keys?.any { it in keys } != true) return
        settle(world, keys)
        if (store.get(world.id) != null) store.save(world)
    }

    /** Saves the world through the management API, or with `/save-all flush` on the console. */
    fun save(deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT) {
        save(server ?: error("The world is not running"), deadline)
    }

    private fun save(server: ServerHandle, deadline: TimeSource.Monotonic.ValueTimeMark) {
        api("server/save", server) { it.save(true, deadline) } ?: server.console("save-all flush")
    }

    override val hostName get() = player

    private val hostId get() = playerId ?: ResolvableProfile.offline(player)

    /** `serversettings/game_mode`, stale after `/defaultgamemode` until the next start; the saved value without the API. */
    override val defaultGameMode: Gamemodes
        get() {
            val name = read(Setting.GAME_MODE.getter) { it.takeIf { node -> node.isTextual }?.asText() } ?: world?.gameMode?.lowercase()
            return Gamemodes.VALUES.find { it.name.equals(name, true) } ?: Gamemodes.SURVIVAL
        }

    /** Whether the host player is in `operators`; the saved value without the API. */
    override val allowCommands: Boolean
        get() = !temporaryOperator && (api("operators") { management -> management.operators().any { it.player.id == hostId } } ?: (world?.allowCommands == true))

    /** Waits for the hosted server to confirm the lock before revoking a temporary grant. Runs off the render and packet threads. */
    @Synchronized
    fun lockDifficulty(session: PlaySession, send: () -> Unit) {
        val target = server?.takeIf { it.isAlive } ?: return
        val directory = directory ?: return
        fun playing() = attached === session && !ending && !session.state.disconnected && target.isAlive
        if (!playing()) return
        val id = hostId
        val host = ManagedPlayer(id, player)
        if (!ServerFiles.operatorAbsent(directory, id)) return send()

        val mark = ServerFiles.markTemporaryOperator(directory, id)
        temporaryOperator = true
        val management = target.management?.takeIf { it.client.isOpen }
        var consoleGrant = false
        try {
            if (management == null) {
                target.console("op $player")
                consoleGrant = awaitDifficultyLock(::playing) { session.player.permissionLevel >= GAME_MASTER }
                if (!consoleGrant) return
            } else {
                val operators = management.addOperators(listOf(ManagedOperator(host, GAME_MASTER)), lockDeadline())
                check(operators.any { it.player.id == host.id && (it.permissionLevel ?: 0) >= GAME_MASTER }) { "The server did not grant the difficulty lock permission" }
            }
            if (!playing()) return
            send()
            if (!awaitDifficultyLock(::playing) { session.world.difficulty?.locked == true } && playing()) error("The server did not confirm the difficulty lock")
        } finally {
            try {
                if (target.isAlive) {
                    val removed = try {
                        if (management == null) {
                            target.console("deop $player")
                            consoleGrant && awaitDifficultyLock({ target.isAlive }) {
                                (!playing() || session.player.permissionLevel < GAME_MASTER) && ServerFiles.operatorAbsent(directory, id)
                            }
                        } else {
                            management.removeOperators(listOf(host), lockDeadline()).none { it.player.id == host.id } &&
                                ServerFiles.operatorAbsent(directory, id)
                        }
                    } catch (error: Exception) {
                        if (target.isAlive) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not revoke the difficulty lock permission: $error" }
                        false
                    }
                    if (removed) {
                        Files.deleteIfExists(mark)
                    } else if (target.isAlive) {
                        difficultyLockClosed = true
                        stop()
                    }
                }
            } finally {
                temporaryOperator = false
            }
        }
    }

    private fun awaitDifficultyLock(waiting: () -> Boolean, confirmed: () -> Boolean): Boolean {
        val deadline = lockDeadline()
        while (waiting() && deadline.hasNotPassedNow()) {
            if (confirmed()) return true
            Thread.sleep(PAUSE_MILLIS)
        }
        return false
    }

    private fun lockDeadline() = TimeSource.Monotonic.markNow() + LOCK_TIMEOUT

    /** The operator file grants the host player level 4; the value is kept for the next start. Then the enforcement pass runs. */
    @Synchronized
    override fun setAllowCommands(allow: Boolean) {
        world?.let {
            it.allowCommands = allow
            ignoreAll { store.save(it) }
        }
        val host = ManagedPlayer(hostId, player)
        val done = if (allow) api("operators/add") { it.addOperators(listOf(ManagedOperator(host, OPERATOR))) } else api("operators/remove") { it.removeOperators(listOf(host)) }
        if (done == null) console(if (allow) "op $player" else "deop $player")
        guests()
        enforce()
    }

    /** Sets it, then runs the enforcement pass; false, with the last value kept, when the pass cannot run. */
    @Synchronized
    override fun setForcedGameMode(forced: Boolean): Boolean {
        val last = forcedGameMode
        forcedGameMode = forced
        if (enforce()) return true
        forcedGameMode = last
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: could not enforce the default game mode" }
        return false
    }

    /** `serversettings/game_mode/set`, or `/defaultgamemode` on the console, then the enforcement pass. */
    override fun setDefaultGameMode(mode: Gamemodes) {
        val name = mode.name.lowercase()
        world?.gameMode = name.replaceFirstChar { it.uppercase() }
        if (api(Setting.GAME_MODE.setter) { it.set(Setting.GAME_MODE, name) } != null) {
            staleDefault = null
        } else {
            staleDefault = mode
            console("defaultgamemode $name")
        }
        enforce()
    }

    /** No management method exists, the console sets it. */
    override fun setPersonalGameMode(mode: Gamemodes) = console("gamemode ${mode.name.lowercase()} $player")

    /** Every guest gets the level of [access] while published and commands are allowed, then the enforcement pass runs. */
    override fun setCommandAccess(access: Boolean) {
        commandAccess = access
        accessChosen = true
        guests()
        enforce()
    }

    /** Reads guest command access anew unless it was handed over; a failed or malformed answer keeps the last known value. */
    override fun refresh() {
        if (!accessChosen) liveAccess()?.let { commandAccess = it }
    }

    /** Guest command access as a start begins with it, from `ops.json`. */
    private fun readSaved(directory: Path) {
        commandAccess = ServerFiles.operators(directory).any { it.uuid != hostId && it.level >= GAME_MASTER }
    }

    /**
     * Some operator other than the host player has level 2 or more, a missing level being `serversettings/operator_user_permission_level`;
     * null when that cannot be told.
     */
    private fun liveAccess(): Boolean? {
        val guests = operators()?.filter { it.player.id != hostId } ?: return null
        if (guests.any { (it.permissionLevel ?: 0) >= GAME_MASTER }) return true
        if (guests.none { it.permissionLevel == null }) return false
        return (defaultLevel() ?: return null) >= GAME_MASTER
    }

    /** `operators`, null when unavailable or malformed. */
    private fun operators(): List<ManagedOperator>? = read("operators") { node ->
        if (!node.isArray) return@read null
        node.map { ServerManagement.decode(it, ManagedOperator::class.java) }.takeIf { operators -> operators.all { it.player.id != null } }
    }

    private fun defaultLevel(): Int? = read(Setting.OPERATOR_USER_PERMISSION_LEVEL.getter) { it.takeIf { node -> node.isInt }?.intValue() }

    /** Each listed operator's level; a missing level takes `serversettings/operator_user_permission_level`. Null when unknown. */
    private fun levels(operators: List<ManagedOperator>): Map<UUID, Int>? {
        val default = if (operators.any { it.permissionLevel == null }) defaultLevel() ?: return null else 0
        return operators.associate { it.player.id!! to (it.permissionLevel ?: default) }
    }

    /** `players`, null when unavailable or malformed. */
    private fun online(): List<ManagedPlayer>? = read("players") { node ->
        if (!node.isArray) return@read null
        node.map { ServerManagement.decode(it, ManagedPlayer::class.java) }
    }

    /**
     * Once guest command access was handed over, while the world is published and the host player is an operator, every guest
     * ([only] when given) has exactly level 2 (access on) or none, written into the operator list; the entries it replaced come
     * back once that no longer holds. Without a handed-over value the guests keep their levels.
     */
    @Synchronized
    private fun guests(only: UUID? = null) {
        if (!published) return restore()
        val operators = operators() ?: return
        if (operators.none { it.player.id == hostId }) return restore()
        if (!accessChosen) return
        val level = if (commandAccess) GAME_MASTER else 0
        val levels = levels(operators)
        for (guest in online() ?: return) {
            val id = guest.id?.takeIf { it != hostId } ?: continue
            if (only != null && id != only) continue
            val entry = operators.find { it.player.id == id }
            if ((if (entry == null) 0 else levels?.get(id)) == level) continue
            if (id !in overridden) overridden[id] = entry
            if (level > 0) api("operators/add") { it.addOperators(listOf(ManagedOperator(guest, level))) } else api("operators/remove") { it.removeOperators(listOf(guest)) }
        }
    }

    @Synchronized
    private fun restore() {
        if (overridden.isEmpty()) return
        overridden.filterValues { it == null }.keys.takeIf { it.isNotEmpty() }?.let { removed -> api("operators/remove") { management -> management.removeOperators(removed.map { ManagedPlayer(it) }) } }
        overridden.values.filterNotNull().takeIf { it.isNotEmpty() }?.let { entries -> api("operators/add") { it.addOperators(entries) } }
        overridden.clear()
    }

    /** With forced game mode on, every online player ([only] when given) whose confirmed level is below 2 is put in the default game mode; false when the levels or players cannot be read. */
    @Synchronized
    private fun enforce(only: UUID? = null): Boolean {
        if (!forcedGameMode) return true
        val levels = operators()?.let(::levels) ?: return false
        val mode = (staleDefault ?: defaultGameMode).name.lowercase()
        for (online in online() ?: return false) {
            val id = online.id ?: continue
            if (only != null && id != only) continue
            if ((levels[id] ?: 0) < GAME_MASTER) online.name?.let { console("gamemode $mode $it") }
        }
        return true
    }

    /** A joining guest gets its command access level, and the default game mode while forced, published and not hardcore. */
    private fun notification(notification: ManagementMessage.Notification) {
        when (Notification[notification.name]) {
            Notification.SERVER_SAVING -> saving = true
            Notification.SERVER_SAVED -> {
                saving = false
                checkDisk()
            }
            else -> Unit
        }
        if (Notification[notification.name] != Notification.PLAYERS_JOINED) return
        val player = notification.params?.let { ServerManagement.decode(it, ManagedPlayer::class.java) } ?: return
        if (player.id == hostId) return
        tasks.execute {
            ignoreAll { guests(player.id) }
            if (published && world?.hardcore != true) ignoreAll { enforce(player.id) }
        }
    }

    /** The host's low disk check, which its own notice reaches only operators with. */
    private fun checkDisk() {
        val save = world?.let(store::saveFolder) ?: return
        if (WorldFiles.lowDiskSpace(usableSpace(save))) lowDiskNotice()
    }

    /** Every player except the host player is kicked with "Server closed"; the call returns once the host has answered. */
    @Synchronized
    fun removeGuests() {
        online()?.filter { it.id != hostId }?.takeIf { it.isNotEmpty() }?.let { guests ->
            api("players/kick") { it.kick(guests.map { guest -> KickPlayer(guest, ManagedMessage(translatable = SERVER_CLOSED)) }) }
        }
    }

    /**
     * Save and Quit: removes every guest from the running server, so that the next [stop] does not remove them again. Reading the players and kicking
     * them share one deadline [limit] from now and do not wait for this manager, so a host that does not answer, or a thread holding
     * this manager, cannot delay the kick past it.
     */
    fun departGuests(limit: Duration = GUEST_REMOVAL_LIMIT) {
        val deadline = TimeSource.Monotonic.markNow() + limit
        val departing = server
        departing?.management?.takeIf { it.client.isOpen }?.let { management ->
            try {
                val guests = management.players(deadline).filter { it.id != hostId }
                if (guests.isNotEmpty()) management.kick(guests.map { KickPlayer(it, ManagedMessage(translatable = SERVER_CLOSED)) }, deadline)
            } catch (error: Exception) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: could not remove the guests: ${error.message}" }
            }
        }
        guestsRemoved = departing
    }

    /** Unpublish: every other player is kicked with "Server closed", the broadcast stops and guests lose the level command access gave them. */
    @Synchronized
    private fun unpublish() {
        if (guestsRemoved !== server) removeGuests()
        broadcast?.stop()
        broadcast = null
        restore()
        published = false
    }

    /** The result of a [rebind]: where the client joins again and whether the world is now published. */
    data class Rebind(val endpoint: SingleplayerEndpoint, val published: Boolean)

    /**
     * Unpublishes, then publishes on [port] when not null. The server only listens on the address it started with, so this
     * saves, stops and starts it again listening on every interface, or back on the loopback address.
     * A failed publish starts it unpublished again.
     */
    @Synchronized
    fun rebind(port: Int?): Rebind {
        check(!stopping) { "The world is stopping" }
        val installed = installed ?: throw IllegalStateException("The world is not running")
        attached = null
        releasePause()
        unpublish()
        // The host player's permission as the server holds it is the one the restarted server gets, also for later starts.
        operators()?.let { operators ->
            world?.let {
                it.allowCommands = operators.any { operator -> operator.player.id == hostId }
                ignoreAll { store.save(it) }
            }
        }
        return releasing { restart(port, installed) }
    }

    private fun restart(port: Int?, installed: InstalledRuntime): Rebind {
        publishedPort = null
        ignoreAll { save() }
        stopping = true
        watchdog?.interrupt()
        report(SingleplayerState.STOPPING, "singleplayer.progress.restarting")
        cleanupServers()
        stopping = false
        if (port != null) {
            lan = true
            try {
                val endpoint = launchOnce(PortPair(port, PortAllocator.allocate(excluded = usedPorts + port)), installed)
                publishedPort = port
                broadcast = try {
                    LanHost.Broadcast(motd!!, port).start()
                } catch (error: IOException) {
                    Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: could not announce the world: ${error.message}" }
                    return Rebind(endpoint, false)
                }
                published = true
                return Rebind(endpoint, true)
            } catch (failure: StartupFailure) {
                if (CrashHandler.classify(failure.lines, failure.exitCode, failure) == CrashKind.DISK_SPACE) throw SingleplayerDiskSpaceException(failure)
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: could not publish on port $port: ${failure.message}" }
                cleanupServers()
            }
        }
        lan = false
        return Rebind(launch(installed), false)
    }

    /** A read bounded by [READ_TIMEOUT]; null when the API is unavailable, the call fails or [decode] finds the answer malformed. */
    private fun <T : Any> read(method: String, decode: (JsonNode) -> T?): T? {
        val node = api(method) { it.call(method, timeout = READ_TIMEOUT) } ?: return null
        val value = try {
            decode(node)
        } catch (_: IllegalArgumentException) {
            null
        }
        if (value == null) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: malformed answer to $method: $node" }
        return value
    }

    private fun <T : Any> api(method: String, server: ServerHandle? = this.server, call: (ServerManagement) -> T): T? {
        if (exiting) return null
        val management = server?.management?.takeIf { it.client.isOpen } ?: return null
        return try {
            call(management)
        } catch (error: ManagementProtocolException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: $method failed, using the console: ${error.message}" }
            null
        } catch (error: ManagementException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: $method failed, using the console: ${error.message}" }
            null
        }
    }

    private fun console(line: String) {
        val server = server ?: throw IllegalStateException("The world is not running")
        server.console(line)
    }

    internal fun worldIcon(): Path? = world?.let { store.saveFolder(it).resolve(WorldSummary.ICON) }

    /** Copies the save's game mode, difficulty and hardcore flag into the world list entry; null when the save is unreadable. */
    private fun readLevel(world: SingleplayerWorld): LevelData? {
        val save = store.saveFolder(world)
        // The server also takes the old file when the current one is damaged.
        val level = listOf(LevelData.file(save), LevelData.old(save)).filter { Files.exists(it) }.firstNotNullOfOrNull { file ->
            try {
                LevelData.read(file)
            } catch (error: IOException) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: ${error.message}" }
                null
            }
        } ?: return null
        world.gameMode = level.gameType.replaceFirstChar { it.uppercase() }
        world.difficulty = level.difficulty.replaceFirstChar { it.uppercase() }
        world.hardcore = level.hardcore
        return level
    }

    /** Stops following the attached session, so closing it on purpose does not stop the world. */
    fun detach() {
        attached = null
    }

    /** Checks the disk space and queues a chunk failure notice to the client's main thread as a system toast. */
    private fun hostNotice(notice: ChunkFailure) {
        checkDisk()
        val client = Client.active ?: return
        val context = client.context
        context.queue += {
            context.renderer[GUIRenderer]?.let { renderer ->
                val key = if (notice.load) "chunk.toast.loadFailure" else "chunk.toast.saveFailure"
                val title = ScreenText.tr(context, key, "[${notice.x}, ${notice.z}]").setFallbackColor(ChatColors.RED)
                renderer.systemToast(title, ScreenText.tr(context, "chunk.toast.checkLog"), ToastsElement.Kinds.CHUNK_FAILURE)
            }
        }
    }

    fun attach(session: PlaySession) {
        attached = session
        files = null
        session::state.observe(this) {
            if (attached !== session || stopping || state.isTerminal) return@observe
            when {
                it == PlaySessionStates.JOINING || it == PlaySessionStates.SPAWNING || it == PlaySessionStates.PLAYING -> report(SingleplayerState.RUNNING, "singleplayer.progress.connected")

                it.disconnected -> lostAsync()
            }
        }
        session::error.observe(this) { if (it != null && attached === session) lostAsync() }
    }

    /** The attached session ended without the client leaving it: a server that ended meanwhile crashed, any other is stopped. */
    private fun lostAsync() {
        if (state.isTerminal || state == SingleplayerState.STOPPING) return
        Thread({ if (!lost()) stop() }, "singleplayer-stop").apply {
            isDaemon = true
            start()
        }
    }

    private fun lost() = try {
        serverLost()
    } catch (error: Exception) {
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not check whether the server of ${world?.name} crashed" }
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { error }
        state == SingleplayerState.CRASHED
    }

    /**
     * Whether the hosted server ended without a stop request, recording that crash. Its connection closes before its process
     * is reaped, so a server still running gets [LOST_GRACE] to end; one stopping on request or still running after it did not crash.
     */
    fun serverLost(): Boolean {
        val waited: SingleplayerState
        val server = synchronized(this) {
            if (state == SingleplayerState.CRASHED) return true
            if (stopping) return false
            waited = state
            server ?: return false
        }
        if (server.isAlive) {
            try {
                server.awaitExit(LOST_GRACE)
            } catch (error: Exception) {
                // A wait that could not finish still lets a server that already ended count as crashed.
                if (error is InterruptedException) Thread.currentThread().interrupt()
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not wait for the server of ${world?.name} to end" }
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { error }
            }
            if (server.isAlive) return false
        }
        // The watchdog may be recording the same exit; waiting for it returns its outcome.
        synchronized(this) {
            if (crashed === server) return true
            // A start or restart meanwhile replaced the server: its end is no crash of the running world.
            if (this.server !== server || stopping || !sameRun(waited, state)) return false
            unexpectedExit(server)
            return crashed === server
        }
    }

    /** [now] is still the run that was at [waited]: the same state, or connected since. */
    private fun sameRun(waited: SingleplayerState, now: SingleplayerState) = now == waited || (waited == SingleplayerState.CONNECTING && now == SingleplayerState.RUNNING)

    fun stopAsync() {
        if (state.isTerminal || state == SingleplayerState.STOPPING) return
        Thread({ stop() }, "singleplayer-stop").apply {
            isDaemon = true
            start()
        }
    }

    private fun launch(installed: InstalledRuntime): SingleplayerEndpoint {
        var bindRetries = 0
        var panicRetries = 0
        while (true) {
            checkStop()
            val ports = PortAllocator.allocatePair(excluded = usedPorts)
            usedPorts += ports.server
            usedPorts += ports.management
            try {
                val endpoint = launchOnce(ports, installed)
                crash = null
                error = null
                return endpoint
            } catch (failure: StartupFailure) {
                val detected = CrashHandler.classify(failure.lines, failure.exitCode, failure)
                val kind = if (detected != CrashKind.DISK_SPACE && upgrade?.let { it.failed || !it.finished } == true) CrashKind.UPGRADE else detected
                val hung = server?.let(::endUnopened) == true
                cleanupServers()
                if (hung) files?.restore()
                val report = try {
                    crashes.capture(directory!!, world!!.id, failure.component, failure.exitCode, uptime(), failure.logPath, failure.lines, kind)
                } catch (error: IOException) {
                    if (kind != CrashKind.DISK_SPACE) throw error
                    failure.addSuppressed(error)
                    null
                }
                crash = report
                if (kind == CrashKind.DISK_SPACE) throw SingleplayerDiskSpaceException(failure, report)
                checkNotNull(report)
                val delay = when {
                    hung || !kind.retryable -> null
                    kind == CrashKind.BIND_CONFLICT && bindRetries >= 1 -> null
                    kind == CrashKind.PANIC && panicRetries >= 1 -> null
                    else -> retries.nextDelay()
                }
                if (delay == null) {
                    abandon(report.summary, report.hint, report, SingleplayerState.CRASHED)
                    throw SingleplayerCrashException(report)
                }
                if (kind == CrashKind.BIND_CONFLICT) bindRetries++
                if (kind == CrashKind.PANIC) panicRetries++
                retries.record()
                report(SingleplayerState.PREPARING, "singleplayer.progress.retry.${kind.name.lowercase()}", delay.inWholeMilliseconds)
                try {
                    pause(delay)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    abandon(OwnText("singleplayer.error.interrupted"), report = report, state = SingleplayerState.CRASHED)
                    throw SingleplayerCrashException(report)
                }
            }
        }
    }

    private fun pause(delay: Duration) {
        val end = TimeSource.Monotonic.markNow() + delay
        while (end.hasNotPassedNow()) {
            checkStop()
            Thread.sleep(PAUSE_MILLIS)
        }
    }

    private fun launchOnce(ports: PortPair, installed: InstalledRuntime): SingleplayerEndpoint {
        checkStop()
        val world = world!!
        val directory = directory!!
        val save = store.saveFolder(world)
        // A world counts as new until the server has initialized it, also over retries of a start that wrote its level data;
        // `level.dat_old` alone (a replacement that failed midway) counts as a save too.
        val existing = WorldFiles.initialized(save)
        if (existing) GenerationRepair.repair(world, save, store.backups) else if (world.creation?.writesLevel() == true) CreationFiles.level(save, world)
        val level = if (existing) readLevel(world) else null
        // The start copies the save's default game mode into `server.properties`.
        staleDefault = null
        val config = ServerConfig(
            port = ports.server,
            managementPort = ports.management,
            player = player,
            gameMode = if (existing) level?.gameType else world.gameMode.lowercase(),
            host = LanHost.bindAddress(lan),
            onlineMode = online,
            playerId = playerId,
            entityRange = entityRange(),
            difficulty = if (existing) level?.difficulty else world.difficulty.lowercase(),
            allowCommands = world.allowCommands,
            creation = if (existing) null else creation(world),
            viewDistance = world.viewDistance.coerceIn(3, 32),
            simulationDistance = world.simulationDistance.coerceIn(3, 32),
            motd = world.name,
            forceUpgrade = optimize != null,
            eraseCache = optimize?.eraseCache == true,
            safeMode = safeMode,
            syncWrites = GameOptionsManager.options.syncChunkWrites.value,
            nativeTransport = GameOptionsManager.options.useNativeTransport.value,
            upgrades = existing && WorldFiles.needsUpgrade(save),
            save = save.takeUnless { it == directory.resolve(ServerConfig.WORLD) },
        )

        report(SingleplayerState.STARTING_SERVER, "singleplayer.progress.starting_server")
        upgrade = null
        optimized = null
        val server = runtime.server(directory, config, installed)
        this.server = server
        followed[Setting.VIEW_DISTANCE] = config.viewDistance
        followed[Setting.SIMULATION_DISTANCE] = config.simulationDistance
        followed[Setting.ENTITY_BROADCAST_RANGE] = config.entityRange
        synchronized(freezing) {
            held = false
            freezeRequested = false
            froze = false
        }
        saving = false
        server.listen(::notification)
        server.notices(::hostNotice)
        var rewrites = false
        server.upgrades {
            upgrade = it
            if (rewrites || !server.rewriting) return@upgrades
            rewrites = true
            ignoreAll { recordProcess(server) }
        }
        server.optimizes { optimized = it }
        server.launched { recordProcess(server) }
        if (files == null) files = LaunchFiles.keep(directory)
        report(SingleplayerState.WAITING_SERVER, "singleplayer.progress.waiting_server")
        startedAt = System.nanoTime()
        Progress(SingleplayerState.WAITING_SERVER).use { startServer(server, COMPONENT, it) }
        recordProcess(server)
        releaseMarked()
        applyCreation(world, save)
        created = !existing

        world.serverVersion = installed.manifest.serverVersion
        world.clientProtocol = VersionLoader.PROTOCOL
        if (optimize == null) store.markPlayed(world) else store.save(world)
        startWatchdog()
        report(SingleplayerState.CONNECTING, "singleplayer.progress.server_ready")
        return SingleplayerEndpoint(HOST, server.port)
    }

    private fun creation(world: SingleplayerWorld): ServerConfig.Creation {
        val settings = world.creation ?: CreationSettings()
        return ServerConfig.Creation(world.name, world.seed, world.hardcore, settings.levelType, settings.generatorSettings, settings.generateStructures, settings.enabledPacks, settings.disabledPacks, settings.bonusChest)
    }

    /**
     * The creation game rules, which the server takes only once started. A rule stays pending for the next start until the [save] on the disk
     * has its value; play waits for that, at most [RULE_LIMIT] for all requests and the save together. The creation settings are dropped once none is left.
     */
    private fun applyCreation(world: SingleplayerWorld, save: Path) {
        val settings = world.creation ?: return
        val pending = settings.gameRules.toMutableMap()
        fun settle() {
            if (pending.isEmpty()) return
            val saved = WorldRecreation.gameRules(save, plain = true)
            pending.entries.removeIf { (key, value) -> (saved[key] as? Number)?.toInt() == if (value is Boolean) (if (value) 1 else 0) else value }
        }
        settle()
        val end = TimeSource.Monotonic.markNow() + RULE_LIMIT
        RuntimeTasks.cancellable(stopRequested) {
            val taken = pending.filter { (key, value) -> end.hasNotPassedNow() && confirmRule(key, value, end) }.keys
            if (taken.isEmpty()) return@cancellable
            ignoreAll { this.save(end) }
            while (pending.keys.any { it in taken } && end.hasNotPassedNow() && server?.isAlive == true) {
                Thread.sleep(PAUSE_MILLIS)
                settle()
            }
        }
        if (pending.isNotEmpty()) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: the game rules ${pending.keys} are not saved yet and stay pending" }
        settle(world, settings.gameRules.keys - pending.keys)
    }

    /** Takes the game rules [done] out of the creation settings of [world], which are dropped once none is left. */
    private fun settle(world: SingleplayerWorld, done: Set<String>) = synchronized(world) {
        world.creation = world.creation?.let { it.copy(gameRules = it.gameRules - done) }?.takeIf { it.gameRules.isNotEmpty() }
    }

    private fun confirmRule(key: String, value: Any, deadline: TimeSource.Monotonic.ValueTimeMark): Boolean {
        if (api("gamerules/update") { it.updateGameRule(key, value, deadline) } != null) return true
        return try {
            console("gamerule $key $value")
            true
        } catch (error: Exception) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: game rule $key stays pending: ${error.message}" }
            false
        }
    }

    private fun startServer(handle: ServerHandle, component: String, progress: (OwnText) -> Unit) {
        try {
            handle.start(stopRequested, progress)
        } catch (failure: ServerStartException) {
            throw StartupFailure(component, failure.exitCode, failure.logTail, handle.logPath, failure)
        }
    }

    /** Tells the next client about the server, and how long it must leave it alone: while it rewrites the world, or once [asked] to stop for the time it has to save. */
    private fun recordProcess(server: ServerHandle, asked: Boolean = false) = synchronized(recording) {
        val directory = directory ?: return
        val keep = when {
            server.rewriting -> Instant.DISTANT_FUTURE
            asked -> Clock.System.now() + stopLimit
            else -> null
        }
        StaleProcesses.write(directory, listOfNotNull(recorded(COMPONENT, server, keep)))
    }

    private fun recorded(component: String, handle: ServerHandle, keep: Instant?): RecordedProcess? {
        if (!handle.isAlive) return null
        val process = ProcessHandle.of(handle.pid).orElse(null) ?: return null
        val command = StaleProcesses.command(process) ?: return null
        val started = process.info().startInstant().orElse(null) ?: return null
        if (!handle.isAlive) return null
        return RecordedProcess(
            component = component,
            pid = handle.pid,
            port = handle.port,
            command = command,
            started = Instant.fromEpochMilliseconds(started.toEpochMilli()),
            keep = keep,
        )
    }

    private fun startWatchdog() {
        watchdog?.interrupt()
        val server = server ?: return
        watchdog = Thread({
            try {
                server.awaitExit(Duration.INFINITE)
            } catch (_: InterruptedException) {
                return@Thread
            }
            if (!stopping) unexpectedExit(server)
        }, "singleplayer-watchdog").apply {
            isDaemon = true
            start()
        }
    }

    /** Records the crash of [handle], releases the world and stops its announcement; CRASHED is set last, once the world is released. */
    @Synchronized
    private fun unexpectedExit(handle: ServerHandle) {
        if (stopping || handle !== server) return
        val world = world ?: return
        val directory = directory ?: return
        crashed = handle
        var report: CrashReport? = null
        var kind = CrashKind.UNKNOWN
        var retryable = false
        try {
            // Nobody can join a world whose server is gone.
            broadcast?.stop()
            broadcast = null
            published = false
            publishedPort = null
            kind = CrashHandler.classify(handle.logTail, handle.exitCode)
            // The crash log is best-effort: a world folder that cannot take it still ends as a crash and is released.
            report = try {
                crashes.capture(
                    directory = directory,
                    world = world.id,
                    component = COMPONENT,
                    exitCode = handle.exitCode,
                    uptime = uptime(),
                    sourceLog = handle.logPath,
                    lines = handle.logTail,
                    kind = kind,
                )
            } catch (error: Exception) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not write the crash log of ${world.name}" }
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { error }
                null
            }
            crash = report
            retryable = kind.retryable && retries.nextDelay() != null
            if (retryable) retries.record()
            ignoreAll { readLevel(world) }
            world.lastExit = ExitRecord(handle.exitCode, expected = false, log = report?.logFile?.toString())
            ignoreAll { store.save(world) }
        } finally {
            stopping = true
            try {
                cleanup(keepLock = false)
            } finally {
                fail(kind.text, kind.hint, retryable = retryable, report = report, state = SingleplayerState.CRASHED, kind = kind)
            }
        }
    }

    private fun cleanup(keepLock: Boolean, cancelled: Boolean = false) {
        val owned = lock != null
        val stopped = server
        cleanupServers(cancelled)
        if (owned && !left) directory?.let {
            if (stopped?.isAlive != true) try {
                ServerFiles.clearTemporaryOperator(it, hostId)
            } catch (error: Exception) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not clear the difficulty lock permission: $error" }
            }
            ignoreAll { StaleProcesses.clear(it) }
        }
        if (!keepLock) {
            lock?.close()
            lock = null
            session?.close()
            session = null
        }
        removeHook()
    }

    /** Ends a failed start. The failure is set last: stopping a server that still rewrites the world shows a state of its own. */
    private fun abandon(text: OwnText, hint: OwnText? = null, report: CrashReport? = null, state: SingleplayerState = SingleplayerState.FAILED, kind: CrashKind? = report?.kind) {
        try {
            abandon()
        } finally {
            fail(text, hint, report = report, state = state, kind = kind)
        }
    }

    /**
     * A start that failed releases the world. An optimizer that can not start keeps it locked for the session as Edit World held it:
     * the client lock stays, and the save's `session.lock`, which no server holds any more, is taken here.
     */
    private fun abandon() {
        val keep = optimize != null && lock != null
        cleanup(keepLock = keep)
        val save = world?.let { store.saveFolder(it) } ?: return
        if (keep && session == null && Files.isDirectory(save, LinkOption.NOFOLLOW_LINKS)) session = try {
            WorldLock.acquireSession(save)
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Stops the server. One that rewrites the world gets all the time it needs, unless the client exits: then it is asked to stop and left running.
     * One whose start was [cancelled] is ended as soon as it does not have the world open, unless it rewrote the world, and the files it was
     * launched with are put back. Without the world open it can not rewrite it, though it was launched to.
     */
    private fun cleanupServers(cancelled: Boolean = false) {
        val server = server ?: return
        this.server = null
        ignoreAll { recordProcess(server, asked = true) }
        if (cancelled) endUnopened(server)
        var rewrote = optimize != null
        do {
            if (server.rewriting) rewrote = true
            if (server.rewriting) ignoreAll { server.requestStop() }
            while (server.rewriting) {
                if (exiting) {
                    left = true
                    Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "Singleplayer: server process ${server.pid} still rewrites the world and was asked to stop afterwards" }
                    return
                }
                val status = FabricServer.upgrading(upgrade, stopping = true)
                if (progress.status != status) set(SingleplayerState.STOPPING, status.english, status)
                ignoreAll { server.awaitExit(REWRITE_POLL) }
            }
            ignoreAll { if (cancelled && !rewrote) stopCancelled(server) else server.stop(graceful = stopLimit) }
        } while (server.rewriting)
        ignoreAll { server.close() }
        if (cancelled && !server.isAlive) files?.restore()
    }

    /**
     * A starting server reads the stop only once it is up, and its process outlives the save by seconds. While this client can take the
     * save's `session.lock` the server can not write the world, so its process is ended; otherwise it gets the time of a normal stop.
     */
    private fun stopCancelled(server: ServerHandle) {
        val stop = Thread({ ignoreAll { server.stop(graceful = stopLimit) } }, "singleplayer-cancel").apply {
            isDaemon = true
            start()
        }
        while (stop.isAlive) {
            if (endUnopened(server)) break
            stop.join(SESSION_POLL.inWholeMilliseconds)
        }
        stop.join()
    }

    /** The server began to rewrite the world, which it had open then; also true once that is done. */
    private val rewritten get() = upgrade != null || optimized != null

    /** Ends the process of [server] if it does not have the world open; the lock is held until it is gone, so that it can not open it meanwhile. */
    private fun endUnopened(server: ServerHandle): Boolean {
        if (rewritten || !server.isAlive) return false
        val process = server.pid.takeIf { it > 0 }?.let { ProcessHandle.of(it).orElse(null) } ?: return false
        val save = world?.let(store::saveFolder) ?: return false
        val existed = Files.exists(save, LinkOption.NOFOLLOW_LINKS)
        val session = try {
            WorldLock.acquireSession(save)
        } catch (_: IOException) {
            return false
        }
        try {
            if (rewritten) return false
            process.destroyForcibly()
            return ignoreAll { process.onExit().get(KILL_LIMIT.inWholeMilliseconds, TimeUnit.MILLISECONDS) } != null
        } finally {
            if (!existed && !process.isAlive) ignoreAll { // while it is held: once released it may be the lock of another client
                Files.deleteIfExists(session.path)
                Files.deleteIfExists(save)
            }
            session.close()
        }
    }

    /** From now on the client's exit stops this manager; false when it is already exiting, so that no server may be started. */
    private fun installHook(): Boolean {
        if (hook != null) return true
        synchronized(hosting) {
            if (exiting) return false
            hosting += this
        }
        val thread = Thread({ exiting = true; stop() }, "singleplayer-shutdown")
        try {
            Runtime.getRuntime().addShutdownHook(thread)
        } catch (_: IllegalStateException) {
            synchronized(hosting) { hosting -= this }
            return false
        }
        hook = thread
        return true
    }

    private fun removeHook() {
        val thread = hook ?: return
        hook = null
        synchronized(hosting) { hosting -= this }
        try {
            Runtime.getRuntime().removeShutdownHook(thread)
        } catch (_: IllegalStateException) {
        }
    }

    private fun fail(
        text: OwnText,
        hint: OwnText? = null,
        retryable: Boolean = false,
        report: CrashReport? = null,
        state: SingleplayerState = SingleplayerState.FAILED,
        kind: CrashKind? = report?.kind,
    ) {
        error = SingleplayerError(text, hint, retryable, report, kind)
        set(state, text.english, text)
    }

    private fun report(state: SingleplayerState, key: String, vararg arguments: Any) {
        val status = OwnText(key, *arguments)
        set(state, status.english, status)
    }

    private fun set(state: SingleplayerState, detail: String?, status: OwnText? = null) {
        this.state = state
        progress = SingleplayerProgress(state, detail, status)
        Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "Singleplayer: $state${detail?.let { " ($it)" } ?: ""}" }
    }

    private fun uptime(): Duration {
        if (startedAt == 0L) return Duration.ZERO
        return (System.nanoTime() - startedAt).nanoseconds
    }

    /** Takes the details of one step of a start; those a step left behind reports later are dropped. */
    private inner class Progress(private val state: SingleplayerState) : (OwnText) -> Unit, AutoCloseable {
        private var open = true

        @Synchronized
        override fun invoke(status: OwnText) {
            if (open && !stopRequested()) set(state, status.english, status)
        }

        @Synchronized
        override fun close() {
            open = false
        }
    }

    private class StartupFailure(
        val component: String,
        val exitCode: Int?,
        val lines: List<String>,
        val logPath: Path,
        cause: Throwable,
    ) : RuntimeException(cause.message, cause)

    companion object {
        const val HOST = ServerConfig.HOST
        const val COMPONENT = "server"

        /** Marks, in the world's folder, that the pause froze the world. */
        const val PAUSED = "paused"
        private const val FREEZE = "tick freeze"
        private const val UNFREEZE = "tick unfreeze"
        private const val PAUSE_MILLIS = 20L
        private val PAUSE_SAVE_INTERVAL = 10.seconds
        private val PAUSE_SAVE_LIMIT = 2.seconds

        /** Play waits this long for a new world's game rules on the disk. */
        private val RULE_LIMIT = 10.seconds
        private val LOCK_TIMEOUT = 5.seconds
        private const val GAME_MASTER = 2
        private const val OPERATOR = 4
        private const val SERVER_CLOSED = "multiplayer.disconnect.server_shutdown"
        private val READ_TIMEOUT = 2.seconds
        private val LOST_GRACE = 2.seconds
        private val REWRITE_POLL = 50.milliseconds
        private val SESSION_POLL = 50.milliseconds
        private val KILL_LIMIT = 5.seconds

        /** How long Save and Quit waits for the host to remove the guests. */
        val GUEST_REMOVAL_LIMIT = 5.seconds

        /** The managers that may have a server process. */
        private val hosting = mutableSetOf<SingleplayerManager>()
        @Volatile
        private var exiting = false

        /** More than the longest stop: a call that still waits for its answer, an unanswered stop request, [ServerHandle.STOP_LIMIT] and killing the process. */
        val EXIT_LIMIT = ManagementClient.TIMEOUT * 2 + ServerHandle.STOP_LIMIT + 30.seconds

        /**
         * The client exits: stops every hosted server, also one still starting, and starts no other. Returns once they ended, at the latest after
         * [limit]; one that rewrites its world is only asked to stop.
         */
        fun exit(limit: Duration = EXIT_LIMIT) {
            val managers = synchronized(hosting) {
                exiting = true
                hosting.toList()
            }
            val deadline = TimeSource.Monotonic.markNow() + limit
            val stopping = managers.map { manager ->
                Thread({ manager.stop() }, "singleplayer-exit").apply {
                    isDaemon = true
                    start()
                }
            }
            for (thread in stopping) thread.join((-deadline.elapsedNow()).inWholeMilliseconds.coerceAtLeast(1L))
        }

        fun online(account: Account) = AccountCapabilities.ENCRYPTION in account.capabilities
    }
}
