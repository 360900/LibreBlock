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

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.TimeUnit.MILLISECONDS
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A process is never ended by force while it is [unkillable]: [stop], [kill] and [close] then leave it running. */
class ManagedProcess(
    private val name: String,
    private val command: List<String>,
    private val directory: Path,
    private val logFile: Path,
    private val environment: Map<String, String> = emptyMap(),
    private val capacity: Int = 200,
    private val unkillable: () -> Boolean = { false },
    private val onLine: (String) -> Unit = {},
) : AutoCloseable {
    @Volatile
    var state: ProcessState = ProcessState.NEW
        private set

    private var process: Process? = null
    private var stdin: BufferedWriter? = null
    private var log: LogTail? = null
    private val pumps = mutableListOf<Thread>()
    private var stoppingDescendants: List<ProcessHandle>? = null

    val pid: Long get() = process?.pid() ?: -1L
    val isAlive: Boolean get() = process?.isAlive == true
    val exitCode: Int? get() = process?.takeIf { !it.isAlive }?.let {
        try {
            it.exitValue()
        } catch (_: IllegalThreadStateException) {
            null
        }
    }

    @Synchronized
    fun start(): ManagedProcess {
        check(state == ProcessState.NEW) { "Process already started" }
        Files.createDirectories(directory)
        val log = LogTail(name, logFile, capacity)
        this.log = log

        val builder = ProcessBuilder(command)
            .directory(directory.toFile())
        val environment = builder.environment()
        environment.clear()
        for ((key, value) in System.getenv()) {
            if (key.uppercase(Locale.ROOT) in INHERITED_ENVIRONMENT) environment[key] = value
        }
        environment.putAll(this.environment)

        val process = try {
            builder.start()
        } catch (error: Throwable) {
            log.close()
            throw error
        }
        this.process = process
        this.stdin = BufferedWriter(OutputStreamWriter(process.outputStream, UTF_8))
        state = ProcessState.RUNNING

        pump(process.inputStream, "stdout")
        pump(process.errorStream, "stderr")
        process.onExit().thenAccept { updateAfterExit() }
        return this
    }

    @Synchronized
    fun writeLine(line: String) {
        val stdin = stdin ?: throw IllegalStateException("Process is not running")
        stdin.write(line)
        stdin.newLine()
        stdin.flush()
    }

    fun lines(): List<String> = log?.lines() ?: emptyList()

    fun awaitLine(timeout: Duration = 30.seconds, predicate: (String) -> Boolean): String? {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (System.nanoTime() < deadline) {
            lines().firstOrNull(predicate)?.let { return it }
            if (!isAlive) return lines().firstOrNull(predicate)
            Thread.sleep(POLL_MILLIS)
        }
        return lines().firstOrNull(predicate)
    }

    fun awaitExit(timeout: Duration = 30.seconds): Boolean {
        val process = process ?: return true
        val exited = waitFor(process, timeout)
        if (exited) updateAfterExit()
        return exited
    }

    private fun waitFor(process: Process, timeout: Duration): Boolean {
        if (timeout != Duration.INFINITE) return process.waitFor(timeout.inWholeMilliseconds, MILLISECONDS)
        process.waitFor()
        return true
    }

    fun awaitOutput(timeout: Duration = 500.milliseconds) {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        for (pump in pumps.toList()) {
            val remaining = (deadline - System.nanoTime()) / 1_000_000
            if (remaining <= 0) return
            pump.join(remaining)
        }
    }

    /** Writes [input]; a process that ended meanwhile is no error. */
    fun ask(input: String) {
        try {
            writeLine(input)
        } catch (error: IOException) {
            if (process?.waitFor(ENDING_MILLIS, MILLISECONDS) != false) return
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: could not write to process ${process?.pid()}: ${error.message}" }
        }
    }

    @Synchronized
    fun requestStop(input: String?) {
        val process = process ?: return
        if (!process.isAlive || stoppingDescendants != null) return
        stoppingDescendants = process.descendants().toList()
        state = ProcessState.STOPPING
        if (input != null) ask(input)
    }

    /** Asks with [input] unless that happened already. Past the [graceful] time the process is terminated, or asked again where termination would be a kill (Windows). */
    @Synchronized
    fun stop(
        input: String? = null,
        graceful: Duration = 10.seconds,
        terminate: Duration = 5.seconds,
        force: Duration = 5.seconds,
    ) {
        val process = process ?: return
        requestStop(input)
        val descendants = stoppingDescendants ?: process.descendants().toList()
        if (!process.isAlive) {
            if (stoppingDescendants != null) finish(descendants, force) else {
                killDescendants(descendants, force)
                closeLog()
            }
            return
        }
        if (waitFor(process, graceful)) {
            finish(descendants, force)
            return
        }

        if (unkillable()) return
        if (process.supportsNormalTermination()) process.destroy() else input?.let(::ask)
        if (process.waitFor(terminate.inWholeMilliseconds, MILLISECONDS)) {
            finish(descendants, force)
            return
        }

        if (unkillable()) return
        process.destroyForcibly()
        process.waitFor(force.inWholeMilliseconds, MILLISECONDS)
        finish(descendants, force)
    }

    @Synchronized
    fun kill(force: Duration = 5.seconds) {
        val process = process ?: return
        if (process.isAlive && unkillable()) return
        val descendants = process.descendants().toList()
        if (!process.isAlive) {
            killDescendants(descendants, force)
            closeLog()
            return
        }

        state = ProcessState.STOPPING
        process.destroyForcibly()
        process.waitFor(force.inWholeMilliseconds, MILLISECONDS)
        finish(descendants, force)
    }

    @Synchronized
    override fun close() {
        if (isAlive) kill()
        if (!isAlive || !unkillable()) closeLog()
    }

    private fun pump(stream: java.io.InputStream, type: String) {
        val thread = Thread({
            try {
                BufferedReader(InputStreamReader(stream, UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        log?.append(line)
                        onLine(line)
                    }
                }
            } catch (_: Throwable) {
                // stream closes when the child exits
            }
        }, "$name-$type").apply {
            isDaemon = true
            start()
        }
        pumps += thread
    }

    private fun updateAfterExit() {
        state = when (state) {
            ProcessState.RUNNING -> ProcessState.CRASHED
            ProcessState.STOPPING -> ProcessState.STOPPED
            else -> state
        }
    }

    private fun finish(descendants: List<ProcessHandle>, force: Duration) {
        killDescendants(descendants, force)
        state = if (isAlive) ProcessState.CRASHED else ProcessState.STOPPED
        closeLog()
    }

    private fun killDescendants(descendants: List<ProcessHandle>, timeout: Duration) {
        descendants.forEach { if (it.isAlive) it.destroyForcibly() }
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        while (descendants.any { it.isAlive } && System.nanoTime() < deadline) {
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun closeLog() {
        for (pump in pumps) {
            if (pump.isAlive) pump.join(500)
        }
        log?.close()
    }

    companion object {
        private const val POLL_MILLIS = 20L
        private const val ENDING_MILLIS = 200L
        private val INHERITED_ENVIRONMENT = setOf(
            "PATH",
            "HOME",
            "USER",
            "LOGNAME",
            "TMPDIR",
            "LANG",
            "LC_ALL",
            "TZ",
            "SystemRoot",
            "windir",
            "TEMP",
            "TMP",
            "USERPROFILE",
        )
    }
}
