/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.parity

import java.io.IOException
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.libreblock.parity.ParityUtil.await
import org.libreblock.parity.ParityUtil.deleteRecursively

/** Vanilla server in a fresh temp dir: offline, flat, fixed seed, RCON on a free port; [settings] are more lines of server.properties. */
class VanillaServer(val version: VanillaRelease, settings: Map<String, String> = emptyMap()) : AutoCloseable {
    val dir: Path = Files.createTempDirectory("libreblock-parity-server-")
    val host = "127.0.0.1"
    val port = freePort()
    private val rconPort = freePort()
    private val password = UUID.randomUUID().toString()
    private val log: Deque<String> = ArrayDeque() // tail for failure messages
    @Volatile private var ready = false
    private val process: Process
    private val rcon: Rcon

    init {
        Files.writeString(dir.resolve("eula.txt"), "eula=true\n")
        val properties = mapOf(
            "online-mode" to "false",
            "white-list" to "false",
            "enforce-secure-profile" to "false",
            "level-type" to "minecraft\\:flat",
            "level-seed" to SEED,
            "generate-structures" to "false",
            "spawn-protection" to "0",
            "spawn-monsters" to "false",
            "spawn-animals" to "false",
            "spawn-npcs" to "false",
            "view-distance" to "4",
            "simulation-distance" to "4",
            "server-ip" to host,
            "server-port" to port.toString(),
            "enable-rcon" to "true",
            "rcon.port" to rconPort.toString(),
            "rcon.password" to password,
        ) + settings
        Files.writeString(dir.resolve("server.properties"), properties.entries.joinToString("\n", postfix = "\n") { "${it.key}=${it.value}" })

        process = ProcessBuilder(version.java, "-Xmx1G", "-jar", version.server.toString(), "nogui").directory(dir.toFile()).redirectErrorStream(true).start()
        thread(isDaemon = true, name = "vanilla ${version.name}") {
            process.inputStream.bufferedReader().forEachLine { line ->
                synchronized(log) { log += line; if (log.size > 100) log.removeFirst() }
                if ("]: Done (" in line) ready = true
            }
        }
        try {
            await(STARTUP, { "Vanilla ${version.name} did not start:\n${log()}" }) { check(process.isAlive) { "Vanilla ${version.name} exited (${process.exitValue()}):\n${log()}" }; ready }
            rcon = connect()
        } catch (error: Throwable) {
            stop()
            throw error
        }
    }

    private fun log() = synchronized(log) { log.joinToString("\n") }

    private fun connect(): Rcon {
        var rcon: Rcon? = null
        await(10_000L, { "RCON did not come up:\n${log()}" }) { rcon = try { Rcon(host, rconPort, password) } catch (_: IOException) { null }; rcon != null }
        return rcon!!
    }

    fun command(command: String) = rcon.command(command)

    private fun stop() {
        if (process.isAlive) {
            try {
                process.outputStream.apply { write("stop\n".toByteArray()); flush() }
            } catch (_: IOException) {
            }
            if (!process.waitFor(30, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
        }
        dir.deleteRecursively()
    }

    override fun close() {
        try {
            rcon.command("stop")
        } catch (_: IOException) {
        }
        rcon.close()
        stop()
    }

    private companion object {
        const val SEED = "libreblock"
        const val STARTUP = 180_000L

        fun freePort() = ServerSocket(0).use { it.localPort }
    }
}
