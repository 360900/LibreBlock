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

package org.libreblock.singleplayer.server

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.language.OwnText
import org.libreblock.singleplayer.SingleplayerCancelledException
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.management.ManagementClient
import org.libreblock.singleplayer.management.ManagementMessage
import org.libreblock.singleplayer.management.ManagementSchema.Notification
import org.libreblock.singleplayer.management.ServerManagement
import org.libreblock.singleplayer.process.ChunkFailure
import org.libreblock.singleplayer.process.ProcessState
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.process.ServerProcess
import org.libreblock.singleplayer.process.ServerStartException
import org.libreblock.singleplayer.process.WorldOptimize
import org.libreblock.singleplayer.process.WorldUpgrade
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeInstaller
import org.libreblock.singleplayer.runtime.RuntimeTasks
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

class FabricServer(
    val directory: Path,
    val config: ServerConfig,
    val runtime: InstalledRuntime,
    memory: Int = ServerMemory.heap(0),
    private val archive: ClassArchive? = null,
    command: List<String> = command(runtime, config, memory, archive = archive, directory = directory),
    private val readyTimeout: Duration = Duration.INFINITE,
    private val openTimeout: Duration = 5.minutes,
) : ServerHandle {
    private val process = ServerProcess(NAME, directory, command, readyTimeout = readyTimeout, unkillable = { rewriting }, onLine = ::line)

    @Volatile
    private var listening: Int? = null

    @Volatile
    private var started = false

    /** When the world has to be open; null once that was looked at. */
    private var opening: TimeSource.Monotonic.ValueTimeMark? = null

    @Volatile
    private var progress: (OwnText) -> Unit = {}

    @Volatile
    private var upgrade: WorldUpgrade? = null

    @Volatile
    private var upgrades: (WorldUpgrade) -> Unit = {}

    @Volatile
    private var optimizes: (WorldOptimize) -> Unit = {}

    @Volatile
    private var launched: () -> Unit = {}

    @Volatile
    private var listener: (ManagementMessage.Notification) -> Unit = {}

    @Volatile
    private var noticeListener: (ChunkFailure) -> Unit = {}

    @Volatile
    override var management: ServerManagement? = null
        private set

    /** An upgrade ends with its last file; optimising goes on until the server ends, since its last chunks are written by the save. */
    override val rewriting: Boolean
        get() = isAlive && (config.forceUpgrade || (!started && !process.isReady && (upgrade?.let { !it.finished } ?: config.upgrades)))

    override val port: Int get() = config.port
    override val pid: Long get() = process.pid
    override val isAlive: Boolean get() = process.isAlive
    override val state: ProcessState get() = process.state
    override val exitCode: Int? get() = process.exitCode
    override val logPath: Path get() = process.logPath
    override val logTail: List<String> get() = process.logTail

    fun prepare() {
        val files = PreparedFiles.keep(directory)
        try {
            write()
        } catch (error: Throwable) {
            files.undo(runtime.mods.map { it.fileName.toString() }.toSet() + ServerFiles.MANAGED_MODS)
            throw error
        }
    }

    private fun write() {
        ServerFiles.cleanup(directory)
        ServerFiles.eula(directory)
        ServerFiles.properties(directory, config.properties())
        ServerFiles.operators(directory, config.player, config.allowCommands, config.playerId ?: ResolvableProfile.offline(config.player))
        ServerFiles.bans(directory)
        ServerFiles.mods(directory, runtime.mods)
        val libraries = directory.resolve(RuntimeInstaller.LIBRARIES)
        ServerFiles.linkTree(runtime.unpacked.resolve(RuntimeInstaller.LIBRARIES), libraries)
        ServerFiles.linkTree(runtime.unpacked.resolve(VERSIONS), directory.resolve(VERSIONS))
        for (library in runtime.libraries) {
            ServerFiles.link(library.file, libraries.resolve(library.path))
            ServerFiles.time(library.file, libraries.resolve(library.path))
        }
        ServerFiles.link(runtime.server, directory.resolve(gameJar(runtime)))
        archive?.prepare()
    }

    /** Starts the server; ready at `server/started` through the management API, or at the console's ready line without it (statements 7 and 8). */
    override fun start(cancelled: () -> Boolean, progress: (OwnText) -> Unit) {
        this.progress = progress
        prepare()
        if (cancelled()) throw SingleplayerCancelledException()
        process.start(await = false)
        opening = TimeSource.Monotonic.markNow() + openTimeout
        launched()
        await(readyTimeout, cancelled) { listening != null || process.isReady }
        val management = listening?.let { port -> RuntimeTasks.cancellable(cancelled) { connect(port) } }
        this.management = management
        if (management == null) {
            await(readyTimeout, cancelled) { process.isReady }
            started = true
            return
        }
        try {
            awaitStarted(management, cancelled)
        } catch (failure: ServerStartException) {
            val reason = upgrade?.failure ?: throw failure
            throw ServerStartException(failure.server, failure.exitCode, failure.logTail, "could not upgrade the world: $reason", failure)
        }
    }

    private fun awaitStarted(management: ServerManagement, cancelled: () -> Boolean) {
        var next = System.nanoTime()
        await(Duration.INFINITE, cancelled) {
            if (started || management.client.notificationsFinished) return@await true
            if (management.client.isOpen && System.nanoTime() - next >= 0) {
                next = System.nanoTime() + STATUS_POLL_NANOS
                try {
                    if (RuntimeTasks.cancellable(cancelled) { management.status() }.started) started = true
                } catch (error: SingleplayerCancelledException) {
                    throw error
                } catch (error: InterruptedException) {
                    throw error
                } catch (_: Exception) {
                }
            }
            started
        }
        if (!started) throw process.startFailure("management connection closed before becoming ready")
    }

    /** Like [ServerProcess.await], and fails for a server that did not open the world in [openTimeout]: whatever it logs, it may never do so, nor end. */
    private fun await(timeout: Duration, cancelled: () -> Boolean, condition: () -> Boolean) {
        var unopened = false
        process.await(timeout, cancelled) { condition() || unopened().also { unopened = it } }
        if (unopened) throw process.startFailure("did not open the world within $openTimeout")
    }

    private fun unopened(): Boolean {
        if (opening?.hasPassedNow() != true) return false
        opening = null
        val save = config.save ?: directory.resolve(ServerConfig.WORLD)
        return upgrade == null && WorldFiles.probe(save.resolve(WorldFiles.SESSION_LOCK)) == false
    }

    private fun connect(port: Int): ServerManagement? = try {
        ServerManagement(ManagementClient.connect(ServerConfig.HOST, port, config.managementSecret, notifications = ::notification))
    } catch (error: Exception) {
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: management API unavailable, using the console: ${error.message}" }
        null
    }

    private fun line(line: String) {
        if (!started) upgrade { WorldUpgrade.line(line, it) }
        if (!started && config.forceUpgrade) WorldOptimize.line(line)?.let(optimizes)
        failure(line)?.let(noticeListener)
        if (listening != null) return
        listening(line, ServerConfig.HOST)?.let { listening = it }
    }

    override fun listen(listener: (ManagementMessage.Notification) -> Unit) {
        this.listener = listener
    }

    override fun notices(listener: (ChunkFailure) -> Unit) {
        noticeListener = listener
    }

    override fun upgrades(listener: (WorldUpgrade) -> Unit) {
        this.upgrades = listener
    }

    override fun optimizes(listener: (WorldOptimize) -> Unit) {
        this.optimizes = listener
    }

    override fun launched(listener: () -> Unit) {
        launched = listener
    }

    /** Console lines and notifications arrive on different threads; [change] gets the current state and gives the new one, or null to keep it. */
    @Synchronized
    private fun upgrade(change: (WorldUpgrade?) -> WorldUpgrade?) {
        val state = change(upgrade) ?: return
        if (state == upgrade) return
        upgrade = state
        progress(when {
            state.finished -> OwnText("singleplayer.progress.loading")
            else -> upgrading(state)
        })
        upgrades(state)
    }

    private fun notification(notification: ManagementMessage.Notification) {
        listener(notification)
        when (Notification[notification.name]) {
            Notification.SERVER_STARTED -> started = true
            Notification.WORLD_UPGRADE_STARTED -> upgrade { it ?: WorldUpgrade() }
            Notification.WORLD_UPGRADE_PROGRESS -> upgrade { (it ?: WorldUpgrade()).progress(notification.params?.asDouble()?.toFloat() ?: 0.0f) }
            Notification.WORLD_UPGRADE_FINISHED -> upgrade { (it ?: WorldUpgrade()).copy(finished = true) }
            Notification.WORLD_UPGRADE_FAILED -> upgrade { (it ?: WorldUpgrade()).copy(failure = notification.params?.asText() ?: "") }
            else -> Unit
        }
    }

    override fun console(line: String) = process.writeLine(line)

    /** An ended server's last lines are in [logTail]: a crash report may read them next. */
    override fun awaitExit(timeout: Duration): Boolean = process.awaitExit(timeout).also { if (it) process.awaitOutput() }

    /** Requests a graceful stop through the management API, falling back to the console. */
    override fun requestStop() = requestStop(ManagementClient.TIMEOUT)

    /** A management API that does not answer within [limit] is given up for the console. */
    @Synchronized
    private fun requestStop(limit: Duration) {
        if (!isAlive || state == ProcessState.STOPPING) return
        val management = management
        val requested = management != null && try {
            management.stop(limit)
        } catch (error: Exception) {
            val level = if (started) LogLevels.WARN else LogLevels.INFO // a server that still starts refuses it
            Log.log(LogMessageType.GENERAL, level) { "Singleplayer: server/stop failed, using the console: ${error.message}" }
            false
        }
        process.requestStop(if (requested) null else ServerProcess.STOP)
    }

    override fun stop(graceful: Duration, terminate: Duration, force: Duration) {
        requestStop(minOf(graceful, ManagementClient.TIMEOUT))
        process.stop(graceful, terminate, force)
        if (rewriting) return
        management?.let { ignoreAll { it.close() } }
        archive?.let { ignoreAll { it.commit(process.exitCode) } }
    }

    override fun close() {
        if (rewriting) return
        management?.let { ignoreAll { it.close() } }
        process.close()
        archive?.let { ignoreAll { it.commit(process.exitCode) } }
    }

    companion object {
        const val NAME = "server"
        const val VERSIONS = "versions"
        const val LISTENING = "Json-RPC Management connection listening on "

        private const val SERVER_ERROR = """^\[[^\]]+\] \[[^\]]+/ERROR\]: """
        private val CHUNK_FAILURE = Regex("""${SERVER_ERROR}Failed to (load|save) chunk (-?\d+),(-?\d+)\s*$""")
        private val CHUNK_STORE_FAILURE = Regex("""${SERVER_ERROR}Failed to (store) chunk \[(-?\d+), (-?\d+)\]\s*$""")

        private const val STATUS_POLL_NANOS = 250_000_000L

        private fun failure(line: String): ChunkFailure? {
            val match = CHUNK_FAILURE.matchEntire(line) ?: CHUNK_STORE_FAILURE.matchEntire(line) ?: return null
            val x = match.groupValues[2].toIntOrNull() ?: return null
            val z = match.groupValues[3].toIntOrNull() ?: return null
            return ChunkFailure(match.groupValues[1] == "load", x, z)
        }

        fun java(): Path = Path.of(System.getProperty("java.home"), "bin", if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java")

        fun gameJar(runtime: InstalledRuntime) = ".fabric/server/${runtime.manifest.gameVersion}-server.jar"

        /** The port of the confirmation line of statement 7 item 2 when it names [host]. */
        fun listening(line: String, host: String): Int? {
            val index = line.indexOf(LISTENING)
            if (index < 0) return null
            val address = line.substring(index + LISTENING.length).trim()
            if (address.substringBeforeLast(':') != host) return null
            return address.substringAfterLast(':').toIntOrNull()?.takeIf { it in 1..65535 }
        }

        fun upgrading(state: WorldUpgrade?, stopping: Boolean = false): OwnText {
            val key = if (stopping) "singleplayer.progress.upgrade_then_stop" else "singleplayer.progress.upgrading"
            val progress = state?.progress ?: return OwnText(key)
            val percent = (progress * 100.0f).toInt().coerceIn(0, 100)
            return OwnText("$key.percent", percent)
        }

        /** The class path names the world's own libraries, or the shared ones where the JVM can not load classes from the world's [directory]. */
        fun command(runtime: InstalledRuntime, config: ServerConfig, memory: Int, java: Path = java(), archive: ClassArchive? = null, directory: Path? = null): List<String> = buildList {
            add(java.toString())
            addAll(options(runtime, memory))
            val shared = directory != null && !loadable(directory)
            if (!shared) archive?.let { addAll(it.options()) }
            add("-XX:ErrorFile=${ServerProcess.LOGS}/hs_err_pid%p.log")
            add("-Dfabric.gameJarPath=${gameJar(runtime)}")
            add("-cp")
            add(runtime.libraries.joinToString(File.pathSeparator) { if (shared) it.file.toAbsolutePath().toString() else "${RuntimeInstaller.LIBRARIES}/${it.path}" })
            add(runtime.manifest.fabric.mainClass)
            addAll(config.arguments())
        }

        /** The class loader of the JVM finds nothing below a folder with a character outside the basic plane in its real path, like an emoji. */
        private fun loadable(directory: Path) = (ignoreAll { directory.toRealPath() } ?: directory.toAbsolutePath()).toString().none(Char::isSurrogate)

        /** The JVM options before the class path, without the class archive's. */
        fun options(runtime: InstalledRuntime, memory: Int) = listOf("-Xmx${memory}M") + runtime.manifest.fabric.jvm
    }
}
