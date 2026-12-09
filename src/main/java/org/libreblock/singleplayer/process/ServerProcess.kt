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

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ServerProcess(
    private val name: String,
    private val directory: Path,
    command: List<String>,
    private val port: Int,
    private val protocol: Int,
    private val readyTimeout: Duration = 30.seconds,
    private val probeTimeout: Duration = 1.seconds,
) : AutoCloseable {
    private val logFile = directory.resolve("logs").resolve("$name.log")
    private val managed = ManagedProcess(name, command, directory, logFile)

    val pid: Long get() = managed.pid
    val isAlive: Boolean get() = managed.isAlive
    val state: ProcessState get() = managed.state
    val exitCode: Int? get() = managed.exitCode
    val isCrashed: Boolean get() = state == ProcessState.CRASHED
    val logPath: Path get() = logFile
    val logTail: List<String> get() = managed.lines()

    fun start(): StatusResponse {
        Files.createDirectories(directory)
        managed.start()
        return awaitReady()
    }

    fun awaitReady(): StatusResponse {
        val deadline = System.nanoTime() + readyTimeout.inWholeNanoseconds
        var last: IOException? = null
        while (System.nanoTime() < deadline) {
            if (!managed.isAlive) {
                managed.awaitOutput()
                throw ServerStartException(name, managed.exitCode, managed.lines(), "exited before becoming ready")
            }
            try {
                return StatusProbe.ping(port, protocol, probeTimeout)
            } catch (error: IOException) {
                last = error
            }
            Thread.sleep(POLL_MILLIS)
        }
        managed.awaitOutput(100.milliseconds)
        throw ServerStartException(name, managed.exitCode, managed.lines(), "did not answer a status ping within $readyTimeout", last)
    }

    fun awaitExit(timeout: Duration = 30.seconds): Boolean = managed.awaitExit(timeout)

    fun stop(
        input: String = STOP,
        graceful: Duration = 10.seconds,
        terminate: Duration = 5.seconds,
        force: Duration = 5.seconds,
    ) {
        managed.stop(input, graceful, terminate, force)
    }

    override fun close() {
        managed.close()
    }

    companion object {
        const val STOP = "stop"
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
