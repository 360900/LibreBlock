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
import org.libreblock.singleplayer.bridge.ViaProxyConfig
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.process.ServerStartException
import org.libreblock.singleplayer.pumpkin.PumpkinConfig
import org.libreblock.singleplayer.runtime.Compatibility
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeCompatibility
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

class SingleplayerManager(
    private val store: WorldStore = WorldStore(),
    private val runtime: SingleplayerRuntime = InstalledRuntime(),
    private val crashes: CrashHandler = CrashHandler(),
    private val retries: RetryPolicy = RetryPolicy(),
    private val compatibilityCheck: (Int) -> Compatibility = { runtime.compatibility(it) },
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
    var directory: Path? = null
        private set
    private var lock: WorldLock? = null
    private var pumpkin: ServerHandle? = null
    private var bridge: ServerHandle? = null
    private var watchdog: Thread? = null
    private var hook: Thread? = null
    private var startedAt = 0L
    private var usedPorts = mutableSetOf<Int>()

    @Volatile
    private var stopping = false

    @Synchronized
    fun start(world: SingleplayerWorld, clientProtocol: Int = RuntimeCompatibility.CLIENT_PROTOCOL): SingleplayerEndpoint {
        check(state == SingleplayerState.IDLE || state.isTerminal) { "Singleplayer is already ${state.name.lowercase()}" }

        this.world = world
        this.directory = null
        this.lock = null
        this.pumpkin = null
        this.bridge = null
        this.error = null
        this.crash = null
        this.stopping = false
        this.startedAt = 0L
        this.usedPorts = mutableSetOf()
        this.retries.reset()

        val compatibility = compatibilityCheck(clientProtocol)
        if (!compatibility.isSupported) {
            val failure = SingleplayerUnsupportedException(compatibility.reason!!, compatibility.recommendedAction)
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

            set(SingleplayerState.INSTALLING, "Installing the server runtime")
            runtime.installPumpkin()
            if (compatibility.requiresBridge) runtime.installBridge()

            return launch(compatibility)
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
        val exitCode = pumpkin?.exitCode
        cleanup(keepLock = true)
        lock?.close()
        lock = null
        world?.let {
            it.lastExit = ExitRecord(exitCode, expected = true)
            ignoreAll { store.save(it) }
        }
        set(SingleplayerState.STOPPED, "Stopped")
    }

    fun attach(session: PlaySession) {
        session::state.observe(this) {
            if (stopping || state.isTerminal) return@observe
            when {
                it == PlaySessionStates.JOINING || it == PlaySessionStates.SPAWNING || it == PlaySessionStates.PLAYING -> {
                    set(SingleplayerState.RUNNING, "Connected")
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

    private fun launch(compatibility: Compatibility): SingleplayerEndpoint {
        var bindRetries = 0
        var panicRetries = 0
        while (true) {
            val ports = PortAllocator.allocatePair(excluded = usedPorts)
            usedPorts += ports.pumpkin
            usedPorts += ports.proxy
            try {
                val endpoint = launchOnce(ports, compatibility)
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

    private fun launchOnce(ports: PortPair, compatibility: Compatibility): SingleplayerEndpoint {
        val world = world!!
        val directory = directory!!
        val config = PumpkinConfig(
            port = ports.pumpkin,
            seed = world.seed,
            difficulty = world.difficulty,
            gameMode = world.gameMode,
            hardcore = world.hardcore,
            allowCommands = world.allowCommands,
            allowNether = world.allowNether,
            allowEnd = world.allowEnd,
            viewDistance = world.viewDistance,
            simulationDistance = world.simulationDistance,
            chunkFormat = world.chunkFormat,
            motd = world.name,
        )

        set(SingleplayerState.STARTING_PUMPKIN, "Starting Pumpkin")
        val pumpkin = runtime.pumpkin(directory, config)
        this.pumpkin = pumpkin
        set(SingleplayerState.WAITING_PUMPKIN, "Waiting for Pumpkin")
        startedAt = System.nanoTime()
        startServer(pumpkin, "pumpkin")
        recordProcesses()

        var bridge: ServerHandle? = null
        if (compatibility.requiresBridge) {
            val bridgeConfig = ViaProxyConfig(
                bindPort = ports.proxy,
                targetPort = ports.pumpkin,
                targetVersion = compatibility.pumpkinVersion,
            )
            set(SingleplayerState.STARTING_BRIDGE, "Starting ViaProxy")
            bridge = runtime.bridge(directory.resolve("viaproxy"), bridgeConfig)
            this.bridge = bridge
            set(SingleplayerState.WAITING_BRIDGE, "Waiting for ViaProxy")
            startServer(bridge, "viaproxy")
            recordProcesses()
        }

        world.pumpkinVersion = runtime.pumpkinVersion
        world.bridgeVersion = if (bridge != null) runtime.bridgeVersion else null
        world.clientProtocol = compatibility.clientProtocol
        store.markPlayed(world)
        startWatchdog()
        set(SingleplayerState.CONNECTING, "Servers ready")
        return SingleplayerEndpoint(HOST, bridge?.port ?: pumpkin.port)
    }

    private fun startServer(handle: ServerHandle, component: String) {
        try {
            handle.start()
        } catch (failure: ServerStartException) {
            throw StartupFailure(component, failure.exitCode, failure.logTail, handle.logPath, failure)
        }
    }

    private fun recordProcesses() {
        val directory = directory ?: return
        val records = listOfNotNull(
            pumpkin?.let { recorded("pumpkin", it) },
            bridge?.let { recorded("bridge", it) },
        )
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
                val dead = listOfNotNull(pumpkin, bridge).firstOrNull { !it.isAlive }
                if (dead != null) {
                    unexpectedExit(dead)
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
        val component = if (handle === pumpkin) "pumpkin" else "viaproxy"
        val report = crashes.capture(
            directory = directory,
            world = world.id,
            component = component,
            exitCode = handle.exitCode,
            uptime = uptime(),
            sourceLog = handle.logPath,
            lines = handle.logTail,
        )
        crash = report
        val retryable = report.kind.retryable && retries.nextDelay() != null
        if (retryable) retries.record()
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
        val bridge = bridge
        this.bridge = null
        val pumpkin = pumpkin
        this.pumpkin = null
        bridge?.let {
            ignoreAll { it.stop() }
            ignoreAll { it.close() }
        }
        pumpkin?.let {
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
        const val HOST = "127.0.0.1"
        private const val WATCHDOG_MILLIS = 100L
    }
}
