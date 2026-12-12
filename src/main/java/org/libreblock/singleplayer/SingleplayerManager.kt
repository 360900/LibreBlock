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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.singleplayer.management.ManagementProtocolException
import org.libreblock.singleplayer.management.ManagementSchema.Setting
import org.libreblock.singleplayer.management.ServerManagement
import org.libreblock.singleplayer.management.TypedGameRule
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.process.ServerStartException
import org.libreblock.singleplayer.runtime.FabricRuntime
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

class SingleplayerManager(
    private val store: WorldStore = WorldStore(),
    private val runtime: SingleplayerRuntime = FabricRuntime(store.root),
    private val crashes: CrashHandler = CrashHandler(),
    private val retries: RetryPolicy = RetryPolicy(),
    private val accepted: () -> Boolean = { OtherProfileManager.selected.singleplayer.eula },
    private val javaVersion: Int = Runtime.version().feature(),
    private val gameVersion: String = VersionLoader.VANILLA,
) {
    var state by observed(SingleplayerState.IDLE)
        private set
    var progress by observed(SingleplayerProgress(SingleplayerState.IDLE))
        private set
    var error by observed<SingleplayerError?>(null)
        private set
    var crash by observed<CrashReport?>(null)
        private set

    private var world: SingleplayerWorld? = null
    val worldName: String? get() = world?.name
    var directory: Path? = null
        private set
    private var lock: WorldLock? = null
    private var player = ""
    private var optimize: Optimize? = null
    private var server: ServerHandle? = null
    private var watchdog: Thread? = null
    private var hook: Thread? = null
    private var startedAt = 0L
    private var usedPorts = mutableSetOf<Int>()

    @Volatile
    private var stopping = false

    /** The bonus chest waits for the player: the server keeps no chunk at the spawn loaded before (spec ui/world-create statement 81). */
    @Volatile
    private var bonusChest = false

    /** Launch options of an optimize run (spec protocol/server-management 68: `--forceUpgrade`, `--eraseCache`); the world is not marked as played. */
    data class Optimize(val eraseCache: Boolean)

    @Synchronized
    fun start(world: SingleplayerWorld, player: String, optimize: Optimize? = null): SingleplayerEndpoint {
        check(state == SingleplayerState.IDLE || state.isTerminal) { "Singleplayer is already ${state.name.lowercase()}" }

        this.world = world
        this.optimize = optimize
        this.directory = null
        this.lock = null
        this.player = player
        this.server = null
        this.error = null
        this.crash = null
        this.stopping = false
        this.bonusChest = false
        this.startedAt = 0L
        this.usedPorts = mutableSetOf()
        this.retries.reset()

        if (!accepted()) {
            val failure = SingleplayerEulaException()
            fail(failure.message!!, failure.hint)
            throw failure
        }

        set(SingleplayerState.PREPARING, "Acquiring the world lock")
        val directory = store.directory(world)
        this.directory = directory
        installHook()
        try {
            lock = store.lock(world)
        } catch (failure: WorldLockedException) {
            removeHook()
            val error = SingleplayerException(failure.message ?: "The world is already open", "Close the running world first.")
            fail(error.message!!, error.hint)
            throw error
        } catch (failure: Throwable) {
            removeHook()
            val error = SingleplayerException(failure.message ?: "Could not lock the world", cause = failure)
            fail(error.message!!)
            throw error
        }

        try {
            val stale = StaleProcesses.detect(directory)
            if (stale.isNotEmpty()) {
                set(SingleplayerState.PREPARING, "Stopping stale server processes")
                val remaining = StaleProcesses.kill(stale)
                if (remaining.isNotEmpty()) {
                    throw SingleplayerException(
                        "Stale server process ${remaining.joinToString { it.pid.toString() }} is still running",
                        "Stop it manually and retry.",
                    )
                }
            }
            StaleProcesses.clear(directory)

            set(SingleplayerState.INSTALLING, "Checking the server runtime")
            val manifest = runtime.resolve(gameVersion)
            if (javaVersion < manifest.java) throw SingleplayerJavaException(manifest.java, javaVersion)
            val installed = runtime.install(manifest) { set(SingleplayerState.INSTALLING, it) }

            return launch(installed)
        } catch (failure: SingleplayerCrashException) {
            throw failure
        } catch (failure: IllegalArgumentException) {
            fail(failure.message ?: CrashKind.CONFIGURATION.message, CrashKind.CONFIGURATION.hint)
            cleanup(keepLock = false)
            throw SingleplayerException(failure.message ?: CrashKind.CONFIGURATION.message, CrashKind.CONFIGURATION.hint, cause = failure)
        } catch (failure: SingleplayerException) {
            fail(failure.message!!, failure.hint, report = failure.report)
            cleanup(keepLock = false)
            throw failure
        } catch (failure: Throwable) {
            fail(failure.message ?: "Could not start the world")
            cleanup(keepLock = false)
            throw SingleplayerException(failure.message ?: "Could not start the world", cause = failure)
        }
    }

    @Synchronized
    fun stop() {
        if (state == SingleplayerState.IDLE || state.isTerminal) {
            cleanup(keepLock = false)
            return
        }

        stopping = true
        watchdog?.interrupt()
        set(SingleplayerState.STOPPING, "Stopping the world")
        val server = server
        cleanup(keepLock = true)
        lock?.close()
        lock = null
        world?.let {
            directory?.let { directory -> readLevel(it, directory) }
            it.lastExit = ExitRecord(server?.exitCode, expected = true)
            ignoreAll { store.save(it) }
        }
        set(SingleplayerState.STOPPED, "Stopped")
    }

    /** Sets the world's difficulty through the management API, or with `/difficulty` on the console (spec protocol/server-management 66). */
    fun difficulty(difficulty: String) {
        require(difficulty in LevelData.DIFFICULTIES) { "Invalid difficulty: $difficulty" }
        api(Setting.DIFFICULTY.setter) { it.set(Setting.DIFFICULTY, difficulty) } ?: console("difficulty $difficulty")
    }

    /** The world's game rules, or null without the management API (statement 51). */
    fun gameRules(): List<TypedGameRule>? = api("gamerules") { it.gameRules() }

    /** Sets a game rule through the management API, or with `/gamerule` on the console (statement 52). */
    fun gameRule(key: String, value: Any) {
        require(value is Boolean || value is Int) { "Invalid game rule value: $value" }
        api("gamerules/update") { it.updateGameRule(key, value) } ?: console("gamerule $key $value")
    }

    /** Saves the world through the management API, or with `/save-all flush` on the console (statement 43). */
    fun save() {
        api("server/save") { it.save(true) } ?: console("save-all flush")
    }

    private fun <T : Any> api(method: String, call: (ServerManagement) -> T): T? {
        val management = server?.management?.takeIf { it.client.isOpen } ?: return null
        return try {
            call(management)
        } catch (error: ManagementProtocolException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: $method failed, using the console: ${error.message}" }
            null
        }
    }

    private fun console(line: String) {
        val server = server ?: throw IllegalStateException("The world is not running")
        server.console(line)
    }

    /** Copies the save's game mode, difficulty and hardcore flag into the world list entry; null when the save is unreadable. */
    private fun readLevel(world: SingleplayerWorld, directory: Path): LevelData? {
        val file = LevelData.file(directory.resolve(ServerConfig.WORLD))
        if (!Files.exists(file)) return null
        val level = try {
            LevelData.read(file)
        } catch (error: IOException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: ${error.message}" }
            return null
        }
        world.gameMode = level.gameType.replaceFirstChar { it.uppercase() }
        world.difficulty = level.difficulty.replaceFirstChar { it.uppercase() }
        world.hardcore = level.hardcore
        return level
    }

    fun attach(session: PlaySession) {
        session::state.observe(this) {
            if (stopping || state.isTerminal) return@observe
            when {
                it == PlaySessionStates.JOINING || it == PlaySessionStates.SPAWNING || it == PlaySessionStates.PLAYING -> {
                    set(SingleplayerState.RUNNING, "Connected")
                    if (it == PlaySessionStates.PLAYING && bonusChest) {
                        bonusChest = false
                        ignoreAll { console(BONUS_CHEST) }
                    }
                }

                it.disconnected -> stopAsync()
            }
        }
        session::error.observe(this) { if (it != null) stopAsync() }
    }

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
            val ports = PortAllocator.allocatePair(excluded = usedPorts)
            usedPorts += ports.server
            usedPorts += ports.management
            try {
                val endpoint = launchOnce(ports, installed)
                crash = null
                error = null
                return endpoint
            } catch (failure: StartupFailure) {
                cleanupServers()
                val report = crashes.capture(
                    directory = directory!!,
                    world = world!!.id,
                    component = failure.component,
                    exitCode = failure.exitCode,
                    uptime = uptime(),
                    sourceLog = failure.logPath,
                    lines = failure.lines,
                )
                crash = report
                val kind = report.kind
                val delay = when {
                    !kind.retryable -> null
                    kind == CrashKind.BIND_CONFLICT && bindRetries >= 1 -> null
                    kind == CrashKind.PANIC && panicRetries >= 1 -> null
                    else -> retries.nextDelay()
                }
                if (delay == null) {
                    fail(report.summary, report.hint, report = report, state = SingleplayerState.CRASHED)
                    cleanup(keepLock = false)
                    throw SingleplayerCrashException(report)
                }
                if (kind == CrashKind.BIND_CONFLICT) bindRetries++
                if (kind == CrashKind.PANIC) panicRetries++
                retries.record()
                set(SingleplayerState.PREPARING, "Restarting after ${kind.name.lowercase()} in ${delay.inWholeMilliseconds}ms")
                try {
                    Thread.sleep(delay.inWholeMilliseconds)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    fail("Interrupted while retrying", report = report, state = SingleplayerState.CRASHED)
                    cleanup(keepLock = false)
                    throw SingleplayerCrashException(report)
                }
            }
        }
    }

    private fun launchOnce(ports: PortPair, installed: InstalledRuntime): SingleplayerEndpoint {
        val world = world!!
        val directory = directory!!
        val existing = Files.exists(LevelData.file(directory.resolve(ServerConfig.WORLD)))
        val level = if (existing) readLevel(world, directory) else null
        val config = ServerConfig(
            port = ports.server,
            managementPort = ports.management,
            player = player,
            gameMode = if (existing) level?.gameType else world.gameMode.lowercase(),
            difficulty = if (existing) level?.difficulty else world.difficulty.lowercase(),
            allowCommands = world.allowCommands,
            creation = if (existing) null else creation(world),
            viewDistance = world.viewDistance.coerceIn(3, 32),
            simulationDistance = world.simulationDistance.coerceIn(3, 32),
            motd = world.name,
            forceUpgrade = optimize != null,
            eraseCache = optimize?.eraseCache == true,
        )

        set(SingleplayerState.STARTING_SERVER, "Starting the server")
        val server = runtime.server(directory, config, installed)
        this.server = server
        set(SingleplayerState.WAITING_SERVER, "Waiting for the server")
        startedAt = System.nanoTime()
        startServer(server, COMPONENT) { set(SingleplayerState.WAITING_SERVER, it) }
        recordProcesses()
        if (!existing) applyCreation(world)

        world.serverVersion = installed.manifest.serverVersion
        world.clientProtocol = VersionLoader.PROTOCOL
        if (optimize == null) store.markPlayed(world) else store.save(world)
        startWatchdog()
        set(SingleplayerState.CONNECTING, "Server ready")
        return SingleplayerEndpoint(HOST, server.port)
    }

    private fun creation(world: SingleplayerWorld): ServerConfig.Creation {
        val settings = world.creation ?: CreationSettings()
        return ServerConfig.Creation(world.name, world.seed, world.hardcore, settings.levelType, settings.generatorSettings, settings.generateStructures, settings.enabledPacks, settings.disabledPacks)
    }

    /** Spec ui/world-create statement 81: the creation game rules and the bonus chest, which the server takes only after its first start. */
    private fun applyCreation(world: SingleplayerWorld) {
        val settings = world.creation ?: return
        for ((key, value) in settings.gameRules) ignoreAll { gameRule(key, value) }
        bonusChest = settings.bonusChest
        world.creation = null
    }

    private fun startServer(handle: ServerHandle, component: String, progress: (String) -> Unit) {
        try {
            handle.start(progress)
        } catch (failure: ServerStartException) {
            throw StartupFailure(component, failure.exitCode, failure.logTail, handle.logPath, failure)
        }
    }

    private fun recordProcesses() {
        val directory = directory ?: return
        val records = listOfNotNull(server?.let { recorded(COMPONENT, it) })
        StaleProcesses.write(directory, records)
    }

    private fun recorded(component: String, handle: ServerHandle): RecordedProcess? {
        if (!handle.isAlive) return null
        val info = ProcessHandle.of(handle.pid).map { it.info() }.orElse(null) ?: return null
        if (!handle.isAlive) return null
        return RecordedProcess(
            component = component,
            pid = handle.pid,
            port = handle.port,
            command = info.command().orElse(null) ?: return null,
            started = info.startInstant().orElse(null)?.let { Instant.fromEpochMilliseconds(it.toEpochMilli()) } ?: return null,
        )
    }

    private fun startWatchdog() {
        watchdog?.interrupt()
        watchdog = Thread({
            while (!Thread.currentThread().isInterrupted) {
                if (stopping) return@Thread
                val server = server
                if (server != null && !server.isAlive) {
                    unexpectedExit(server)
                    return@Thread
                }
                try {
                    Thread.sleep(WATCHDOG_MILLIS)
                } catch (_: InterruptedException) {
                    return@Thread
                }
            }
        }, "singleplayer-watchdog").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    private fun unexpectedExit(handle: ServerHandle) {
        if (stopping) return
        val world = world ?: return
        val directory = directory ?: return
        val report = crashes.capture(
            directory = directory,
            world = world.id,
            component = COMPONENT,
            exitCode = handle.exitCode,
            uptime = uptime(),
            sourceLog = handle.logPath,
            lines = handle.logTail,
        )
        crash = report
        val retryable = report.kind.retryable && retries.nextDelay() != null
        if (retryable) retries.record()
        readLevel(world, directory)
        world.lastExit = ExitRecord(handle.exitCode, expected = false, log = report.logFile.toString())
        ignoreAll { store.save(world) }
        fail(report.summary, report.hint, retryable = retryable, report = report, state = SingleplayerState.CRASHED)
        stopping = true
        watchdog?.interrupt()
        cleanup(keepLock = false)
    }

    private fun cleanup(keepLock: Boolean) {
        val owned = lock != null
        cleanupServers()
        if (owned) directory?.let { ignoreAll { StaleProcesses.clear(it) } }
        if (!keepLock) {
            lock?.close()
            lock = null
        }
        removeHook()
    }

    private fun cleanupServers() {
        val server = server
        this.server = null
        server?.let {
            ignoreAll { it.stop() }
            ignoreAll { it.close() }
        }
    }

    private fun installHook() {
        if (hook != null) return
        val thread = Thread({ stop() }, "singleplayer-shutdown")
        hook = thread
        try {
            Runtime.getRuntime().addShutdownHook(thread)
        } catch (_: IllegalStateException) {
            hook = null
        }
    }

    private fun removeHook() {
        val thread = hook ?: return
        hook = null
        try {
            Runtime.getRuntime().removeShutdownHook(thread)
        } catch (_: IllegalStateException) {
        }
    }

    private fun fail(
        message: String,
        hint: String? = null,
        retryable: Boolean = false,
        report: CrashReport? = null,
        state: SingleplayerState = SingleplayerState.FAILED,
    ) {
        error = SingleplayerError(message, hint, retryable, report)
        set(state, message)
    }

    private fun set(state: SingleplayerState, detail: String? = null) {
        this.state = state
        progress = SingleplayerProgress(state, detail)
        Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "Singleplayer: $state${detail?.let { " ($it)" } ?: ""}" }
    }

    private fun uptime(): Duration {
        if (startedAt == 0L) return Duration.ZERO
        return (System.nanoTime() - startedAt).nanoseconds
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
        private const val WATCHDOG_MILLIS = 100L

        /** The console runs at the world spawn, where the bonus chest feature places its chest on the surface nearby once the chunk is loaded. */
        const val BONUS_CHEST = "place feature minecraft:bonus_chest"
    }
}
