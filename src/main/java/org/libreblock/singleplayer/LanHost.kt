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

package org.libreblock.singleplayer

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.nio.charset.StandardCharsets

/** Ports, address and announcement of a world published on the LAN (spec ui/lan-host statements 27 and 37 to 39). */
object LanHost {
    const val MIN_PORT = 1024
    const val MAX_PORT = 65535
    const val FALLBACK_PORT = 25564
    const val GROUP = "224.0.2.60"
    const val BROADCAST_PORT = 4445
    const val INTERVAL_MILLIS = 1500L

    /** Statement 27: the port the system gives a listening socket bound to port 0 on any interface, or 25564. */
    fun freePort(bind: () -> Int = { ServerSocket(0).use { it.localPort } }): Int = try {
        bind()
    } catch (_: IOException) {
        FALLBACK_PORT
    }

    /** Statement 27: binding a listening socket on [port] on any interface succeeds and reports that port. */
    fun available(port: Int): Boolean {
        if (port !in 0..MAX_PORT) return false
        return try {
            ServerSocket(port).use { it.localPort == port }
        } catch (_: IOException) {
            false
        }
    }

    /** Statement 38. */
    fun motd(host: String?, level: String) = if (host == null) level else "$host - $level"

    fun payload(motd: String, port: Int) = "[MOTD]$motd[/MOTD][AD]$port[/AD]".toByteArray(StandardCharsets.UTF_8)

    /** The address the published server binds: the first site-local IPv4 address of an active, non-loopback interface, else any non-loopback IPv4 address. */
    fun address(): InetAddress? {
        val addresses = try {
            NetworkInterface.networkInterfaces().filter { it.isUp && !it.isLoopback && !it.isVirtual }.flatMap { it.inetAddresses() }.filter { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }.toList()
        } catch (_: IOException) {
            return null
        }
        return addresses.firstOrNull { it.isSiteLocalAddress } ?: addresses.firstOrNull()
    }

    /** Statements 37 and 39: one datagram at once, then every 1500 ms; a send error ends it for good. */
    class Broadcast(motd: String, val port: Int, private val socket: DatagramSocket = DatagramSocket()) {
        private val payload = payload(motd, port)
        private val group = InetAddress.getByName(GROUP)
        private val lock = Object()

        @Volatile
        private var running = true
        private val thread = Thread({ run() }, "LAN broadcast").apply { isDaemon = true }

        fun start() = apply { thread.start() }

        private fun run() {
            try {
                while (running) {
                    socket.send(DatagramPacket(payload, payload.size, group, BROADCAST_PORT))
                    synchronized(lock) {
                        if (running) lock.wait(INTERVAL_MILLIS)
                    }
                }
            } catch (error: IOException) {
                if (running) Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "LAN broadcast stopped: $error" }
            } catch (_: InterruptedException) {
            } finally {
                socket.close()
            }
        }

        val alive get() = thread.isAlive

        fun stop() {
            running = false
            synchronized(lock) { lock.notifyAll() }
            socket.close()
        }
    }
}
