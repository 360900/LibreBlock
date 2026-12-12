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
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Stands in for the server process: binds the port from server.properties or the arguments, logs readiness like the server and stops on "stop". */
object FakeServer {
    @JvmStatic
    fun main(args: Array<String>) {
        val options = args.toSet()
        val port = option(options, "--port")?.toInt() ?: properties()["server-port"]!!.toInt()
        val crashAfter = option(options, "--crash-after")
        val exitAfter = option(options, "--exit-after")

        println("[00:00:00] [main/INFO]: Loading the fake server")
        if ("--crash" in options) {
            println("Exception in thread \"main\" java.lang.RuntimeException: fake crash")
            exitProcess(1)
        }

        if ("--level" in options) {
            Files.createDirectories(Path.of("world"))
            Files.writeString(Path.of("world/level.dat"), "fake level")
        }

        val socket = try {
            ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
        } catch (error: IOException) {
            println("[00:00:01] [Server thread/WARN]: The exception was: java.net.BindException: Address already in use")
            exitProcess(1)
        }
        thread(isDaemon = true) {
            while (true) socket.accept().close()
        }

        if ("--silent" !in options) println("[00:00:01] [Server thread/INFO]: Done (0.100s)! For help, type \"help\"")

        crashAfter?.let {
            thread(isDaemon = true) {
                Thread.sleep(it.toLong())
                println("[00:00:02] [Server thread/FATAL]: fake crash")
                exitProcess(1)
            }
        }
        exitAfter?.let {
            thread(isDaemon = true) {
                Thread.sleep(it.toLong())
                println("[00:00:02] [Server thread/INFO]: Fake server exiting")
                exitProcess(0)
            }
        }

        while (true) {
            val line = readlnOrNull() ?: break
            if (line.trim() != "stop") continue
            if ("--ignore-stop" in options) {
                println("Ignoring stop")
                continue
            }
            println("[00:00:03] [Server thread/INFO]: Stopping the server")
            exitProcess(0)
        }
        Thread.sleep(Long.MAX_VALUE)
    }

    private fun properties(): Map<String, String> {
        val properties = java.util.Properties()
        Files.newBufferedReader(Path.of("server.properties")).use { properties.load(it) }
        return properties.stringPropertyNames().associateWith { properties.getProperty(it) }
    }

    private fun option(options: Set<String>, name: String): String? {
        return options.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
    }
}
