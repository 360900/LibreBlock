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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import java.io.BufferedReader
import java.io.BufferedWriter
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

class ManagedProcess(
    private val name: String,
    private val command: List<String>,
    private val directory: Path,
    private val logFile: Path,
    private val environment: Map<String, String> = emptyMap(),
    private val capacity: Int = 200,
    private val onLine: (String) -> Unit = {},
) : AutoCloseable {
    @Volatile
    var state: ProcessState = ProcessState.NEW
        private set

    private var process: Process? = null
    private var stdin: BufferedWriter? = null
    private var log: LogTail? = null
    private val pumps = mutableListOf<Thread>()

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
        val exited = process.waitFor(timeout.inWholeMilliseconds, MILLISECONDS)
        if (exited) updateAfterExit()
        return exited
    }

    fun awaitOutput(timeout: Duration = 500.milliseconds) {
        val deadline = System.nanoTime() + timeout.inWholeNanoseconds
        for (pump in pumps.toList()) {
            val remaining = (deadline - System.nanoTime()) / 1_000_000
            if (remaining <= 0) return
            pump.join(remaining)
        }
    }

    @Synchronized
    fun stop(
        input: String? = null,
        graceful: Duration = 10.seconds,
        terminate: Duration = 5.seconds,
        force: Duration = 5.seconds,
    ) {
        val process = process ?: return
        val descendants = process.descendants().toList()
        if (!process.isAlive) {
            killDescendants(descendants, force)
            closeLog()
            return
        }

        state = ProcessState.STOPPING
        if (input != null) ignoreAll { writeLine(input) }
        if (process.waitFor(graceful.inWholeMilliseconds, MILLISECONDS)) {
            finish(descendants, force)
            return
        }

        process.destroy()
        if (process.waitFor(terminate.inWholeMilliseconds, MILLISECONDS)) {
            finish(descendants, force)
            return
        }

        process.destroyForcibly()
        process.waitFor(force.inWholeMilliseconds, MILLISECONDS)
        finish(descendants, force)
    }

    @Synchronized
    fun kill(force: Duration = 5.seconds) {
        val process = process ?: return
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
        closeLog()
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
