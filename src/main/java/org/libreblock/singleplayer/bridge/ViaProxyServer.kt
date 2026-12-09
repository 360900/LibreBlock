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

package org.libreblock.singleplayer.bridge

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.singleplayer.process.ProcessState
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.process.ServerProcess
import org.libreblock.singleplayer.process.StatusResponse
import org.libreblock.singleplayer.runtime.RuntimeCompatibility
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class ViaProxyServer(
    val directory: Path,
    val config: ViaProxyConfig,
    command: List<String>,
    protocol: Int = RuntimeCompatibility.PUMPKIN_PROTOCOL,
    readyTimeout: Duration = 60.seconds,
) : ServerHandle {
    private val process = ServerProcess(NAME, directory, command, config.bindPort, protocol, readyTimeout)

    override val port: Int get() = config.bindPort
    override val pid: Long get() = process.pid
    override val isAlive: Boolean get() = process.isAlive
    override val state: ProcessState get() = process.state
    override val exitCode: Int? get() = process.exitCode
    val isCrashed: Boolean get() = process.isCrashed
    override val logPath: Path get() = process.logPath
    override val logTail: List<String> get() = process.logTail

    override fun start(): StatusResponse = process.start()

    override fun awaitExit(timeout: Duration): Boolean = process.awaitExit(timeout)

    override fun stop(
        graceful: Duration,
        terminate: Duration,
        force: Duration,
    ) {
        process.stop(ServerProcess.STOP, graceful, terminate, force)
    }

    override fun close() {
        process.close()
    }

    companion object {
        const val NAME = "viaproxy"

        fun command(jar: Path, config: ViaProxyConfig, java: Path = currentJava()): List<String> = config.command(java, jar)

        fun currentJava(): Path = Path.of(
            System.getProperty("java.home"),
            "bin",
            if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java",
        )
    }
}
