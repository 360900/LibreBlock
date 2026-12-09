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

package org.libreblock.singleplayer.pumpkin

import org.libreblock.singleplayer.process.ProcessState
import org.libreblock.singleplayer.process.ServerProcess
import org.libreblock.singleplayer.process.StatusResponse
import org.libreblock.singleplayer.runtime.RuntimeCompatibility
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class PumpkinServer(
    val directory: Path,
    val config: PumpkinConfig,
    command: List<String>,
    protocol: Int = RuntimeCompatibility.PUMPKIN_PROTOCOL,
    readyTimeout: Duration = 30.seconds,
) : AutoCloseable {
    private val process = ServerProcess(NAME, directory, command, config.port, protocol, readyTimeout)

    val port: Int get() = config.port
    val pid: Long get() = process.pid
    val isAlive: Boolean get() = process.isAlive
    val state: ProcessState get() = process.state
    val exitCode: Int? get() = process.exitCode
    val isCrashed: Boolean get() = process.isCrashed
    val logPath: Path get() = process.logPath
    val logTail: List<String> get() = process.logTail

    fun prepare(): Path = config.write(directory)

    fun start(): StatusResponse {
        prepare()
        return process.start()
    }

    fun awaitExit(timeout: Duration = 30.seconds): Boolean = process.awaitExit(timeout)

    fun stop(
        graceful: Duration = 10.seconds,
        terminate: Duration = 5.seconds,
        force: Duration = 5.seconds,
    ) {
        process.stop(ServerProcess.STOP, graceful, terminate, force)
    }

    override fun close() {
        process.close()
    }

    companion object {
        const val NAME = "pumpkin"

        fun command(binary: Path, vararg arguments: String): List<String> = listOf(binary.toString(), *arguments)
    }
}
