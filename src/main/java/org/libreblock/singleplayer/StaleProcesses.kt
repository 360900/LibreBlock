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

import org.libreblock.config.KeptFiles
import org.libreblock.singleplayer.management.ManagementClient
import org.libreblock.singleplayer.management.ServerManagement
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

data class RecordedProcess(
    val component: String,
    val pid: Long,
    val port: Int,
    val command: String,
    val started: Instant,
    /** Until then the server must not be killed: it rewrites the world (no end), or has its time to save it. */
    val keep: Instant? = null,
)

object StaleProcesses {
    const val FILE = "processes"
    private const val POLL_MILLIS = 20L
    private const val ASK_MILLIS = 1000L
    private const val LAUNCH_HELPER = "jspawnhelper"
    private val LAUNCH_LIMIT = 1.seconds

    /** The system derives a start time from its clock, so a clock that was set since moves it. */
    private val START_TOLERANCE = 2.seconds

    /** The servers this client asks or asked to stop. */
    private val asked = ConcurrentHashMap.newKeySet<Pair<Long, Instant>>()
    private val ends = AtomicInteger()

    /** How many servers ended after this client asked them to stop: their worlds are free since. */
    val ended get() = ends.get()

    fun write(directory: Path, processes: List<RecordedProcess>) {
        val file = directory.resolve(FILE)
        if (processes.isEmpty()) {
            Files.deleteIfExists(file)
            return
        }
        Files.createDirectories(directory)
        KeptFiles.replace(file, serialize(processes).toByteArray(UTF_8)) // a cut off record would hide the server
    }

    fun clear(directory: Path) {
        Files.deleteIfExists(directory.resolve(FILE))
    }

    fun read(directory: Path): List<RecordedProcess> {
        val file = directory.resolve(FILE)
        if (!Files.isRegularFile(file)) return emptyList()
        val values = try {
            Files.readString(file).lineSequence().mapNotNull { line ->
                val index = line.indexOf('=')
                if (index <= 0) null else line.substring(0, index) to line.substring(index + 1)
            }.toMap()
        } catch (_: Throwable) {
            return emptyList()
        }
        val components = values.keys.mapNotNull { it.substringBefore('.', "").takeIf(String::isNotEmpty) }.toSet()
        return components.mapNotNull { component ->
            val pid = values["$component.pid"]?.toLongOrNull() ?: return@mapNotNull null
            RecordedProcess(
                component = component,
                pid = pid,
                port = values["$component.port"]?.toIntOrNull() ?: 0,
                command = values["$component.command"] ?: return@mapNotNull null,
                started = values["$component.started"]?.toLongOrNull()?.let(Instant::fromEpochMilliseconds) ?: return@mapNotNull null,
                keep = values["$component.keep"]?.toLongOrNull()?.let(Instant::fromEpochMilliseconds),
            )
        }
    }

    /** The server that an earlier client left and that still needs the world for itself, or null. */
    fun busy(directory: Path, now: Instant = Clock.System.now()): RecordedProcess? = detect(directory).find { it.keep != null && now < it.keep }

    /**
     * Asks the [busy] server of a client that is gone to stop, since that client may have died before it could. This goes on in the
     * background until the server takes the request or ends: while it rewrites the world its management API refuses. It is never killed.
     */
    fun requestStop(directory: Path, server: RecordedProcess) {
        val key = server.pid to server.started
        if (!asked.add(key)) return
        thread(name = "singleplayer-stale-stop", isDaemon = true) {
            try {
                askStop(directory, server)
                ProcessHandle.of(server.pid).orElse(null)?.takeIf { alive(server) }?.onExit()?.join()
                ends.incrementAndGet()
            } catch (error: Exception) {
                asked -= key
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: could not ask server process ${server.pid} to stop: ${error.message}" }
            }
        }
    }

    /** Asks the servers an earlier client left to save and stop, for up to [graceful]; returns the ones still running, at once when they can not be asked. */
    fun stop(directory: Path, processes: List<RecordedProcess>, graceful: Duration): List<RecordedProcess> {
        for (process in processes) requestStop(directory, process)
        val deadline = System.nanoTime() + graceful.inWholeNanoseconds
        while (System.nanoTime() < deadline && processes.any { alive(it) && (it.pid to it.started) in asked }) Thread.sleep(POLL_MILLIS)
        return processes.filter(::alive)
    }

    private fun askStop(directory: Path, server: RecordedProcess) {
        // A server alive after this read is the one the file was written for: the next start only writes it once this one ended.
        val properties = ServerFiles.read(directory)
        val port = properties["management-server-port"]?.toIntOrNull() ?: throw IOException("no management port in ${ServerFiles.PROPERTIES}")
        val secret = properties["management-server-secret"] ?: throw IOException("no management secret in ${ServerFiles.PROPERTIES}")
        while (alive(server)) {
            val accepted = try {
                ServerManagement(ManagementClient.connect(ServerConfig.HOST, port, secret)).use { it.stop() }
            } catch (_: Exception) {
                false
            }
            if (accepted) {
                Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "Singleplayer: asked server process ${server.pid}, left by an earlier client, to stop" }
                return
            }
            Thread.sleep(ASK_MILLIS)
        }
    }

    fun detect(directory: Path): List<RecordedProcess> = read(directory).filter(::alive)

    fun kill(processes: List<RecordedProcess>, timeout: Duration = 5.seconds): List<RecordedProcess> {
        val handles = processes.mapNotNull { record ->
            ProcessHandle.of(record.pid).orElse(null)?.takeIf { matches(record, it) && it.isAlive }
        }
        for (handle in handles) {
            handle.descendants().forEach { if (it.isAlive) it.destroyForcibly() }
            handle.destroyForcibly()
        }
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (handles.any { it.isAlive } && System.nanoTime() < deadline) Thread.sleep(POLL_MILLIS)
        return processes.filter(::alive)
    }

    /** The program [process] runs. On Unix a process that was just started may still be Java's launch helper. */
    fun command(process: ProcessHandle): String? {
        val deadline = System.nanoTime() + LAUNCH_LIMIT.inWholeNanoseconds
        while (true) {
            val command = process.info().command().orElse(null)
            if (command?.endsWith(LAUNCH_HELPER) != true) return command
            if (System.nanoTime() >= deadline) return null
            Thread.sleep(1)
        }
    }

    fun alive(record: RecordedProcess): Boolean {
        val handle = ProcessHandle.of(record.pid).orElse(null) ?: return false
        return handle.isAlive && matches(record, handle)
    }

    private fun matches(record: RecordedProcess, handle: ProcessHandle): Boolean {
        val info = handle.info()
        val started = info.startInstant().orElse(null) ?: return false
        val command = info.command().orElse(null) ?: return false
        return (Instant.fromEpochMilliseconds(started.toEpochMilli()) - record.started).absoluteValue <= START_TOLERANCE && command == record.command
    }

    private fun serialize(processes: List<RecordedProcess>): String = buildString {
        for (process in processes) {
            append(process.component).append(".pid=").append(process.pid).append('\n')
            append(process.component).append(".port=").append(process.port).append('\n')
            append(process.component).append(".command=").append(process.command).append('\n')
            append(process.component).append(".started=").append(process.started.toEpochMilliseconds()).append('\n')
            process.keep?.let { append(process.component).append(".keep=").append(it.toEpochMilliseconds()).append('\n') }
        }
    }
}
