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

package org.libreblock.singleplayer.process

import org.libreblock.config.KeptFiles
import org.libreblock.singleplayer.SingleplayerCancelledException
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class ServerProcess(
    private val name: String,
    private val directory: Path,
    command: List<String>,
    private val ready: (String) -> Boolean = { READY in it },
    private val readyTimeout: Duration = Duration.INFINITE,
    unkillable: () -> Boolean = { false },
    private val onLine: (String) -> Unit = {},
) : AutoCloseable {
    private val logFile = directory.resolve(LOGS).resolve("$name.log")

    @Volatile
    var isReady = false
        private set
    private val managed = ManagedProcess(name, command, directory, logFile, unkillable = unkillable, onLine = {
        if (!isReady && ready(it)) isReady = true
        onLine(it)
    })

    val pid: Long get() = managed.pid
    val isAlive: Boolean get() = managed.isAlive
    val state: ProcessState get() = managed.state
    val exitCode: Int? get() = managed.exitCode
    val isCrashed: Boolean get() = state == ProcessState.CRASHED
    val logPath: Path get() = logFile
    val logTail: List<String> get() = managed.lines()

    fun start(await: Boolean = true) {
        Files.createDirectories(directory)
        try {
            KeptFiles.privateFolder(directory.resolve(CRASH_REPORTS))
        } catch (error: IOException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not prepare the crash reports of $directory: $error" }
        }
        managed.start()
        if (await) awaitReady()
    }

    fun awaitReady(cancelled: () -> Boolean = { false }) = await(cancelled = cancelled) { isReady }

    /** Waits until [condition] holds, failing when the process ends first, the ready timeout passes or the start is [cancelled]. */
    fun await(timeout: Duration = readyTimeout, cancelled: () -> Boolean = { false }, condition: () -> Boolean) {
        val deadline = TimeSource.Monotonic.markNow() + timeout
        while (deadline.hasNotPassedNow()) {
            if (cancelled()) throw SingleplayerCancelledException()
            if (condition()) return
            if (!managed.isAlive) {
                managed.awaitOutput()
                if (condition()) return
                throw ServerStartException(name, managed.exitCode, managed.lines(), "exited before becoming ready")
            }
            Thread.sleep(POLL_MILLIS)
        }
        managed.awaitOutput(100.milliseconds)
        throw ServerStartException(name, managed.exitCode, managed.lines(), "did not become ready within $timeout")
    }

    fun startFailure(reason: String): ServerStartException {
        managed.awaitOutput()
        return ServerStartException(name, exitCode, logTail, reason)
    }

    fun writeLine(line: String) = managed.writeLine(line)

    fun requestStop(input: String?) = managed.requestStop(input)

    fun awaitExit(timeout: Duration = 30.seconds): Boolean = managed.awaitExit(timeout)

    fun awaitOutput() = managed.awaitOutput()

    fun stop(
        graceful: Duration = ServerHandle.STOP_LIMIT,
        terminate: Duration = 5.seconds,
        force: Duration = 5.seconds,
    ) {
        managed.stop(STOP, graceful, terminate, force)
    }

    override fun close() {
        managed.close()
    }

    companion object {
        const val STOP = "stop"
        const val LOGS = "logs"

        /** Where the server itself writes its crash reports. */
        const val CRASH_REPORTS = "crash-reports"
        const val READY = "Done ("
        private const val POLL_MILLIS = 20L
    }
}

class ServerStartException(
    val server: String,
    val exitCode: Int?,
    val logTail: List<String>,
    reason: String,
    cause: Throwable? = null,
) : IOException(
    buildString {
        append(server).append(' ').append(reason)
        exitCode?.let { append(" (exit code ").append(it).append(')') }
        if (logTail.isNotEmpty()) append('\n').append(logTail.joinToString("\n"))
    },
    cause,
)
