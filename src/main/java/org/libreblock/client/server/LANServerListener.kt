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
package org.libreblock.client.server

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets

/** Discovers LAN worlds announced over IPv4 multicast (spec ui/multiplayer-realms section 6). */
class LANServerListener {
    private val servers: MutableList<LANServer> = ArrayList()
    private var thread: Thread? = null

    @Volatile
    var dirty = false
        private set

    data class LANServer(
        val motd: String,
        val address: String,
    ) {
        @Volatile var lastPing = System.currentTimeMillis()
    }

    /** Takes the discovered servers and clears the dirty flag. */
    fun take(): List<LANServer> = synchronized(servers) {
        dirty = false
        servers.toList()
    }

    fun add(sender: String, payload: String) {
        val address = parseAddress(payload) ?: return
        val server = LANServer(parseMotd(payload), "$sender:$address")
        synchronized(servers) {
            val existing = servers.firstOrNull { it.address == server.address }
            if (existing != null) {
                existing.lastPing = System.currentTimeMillis()
                return
            }
            servers += server
            dirty = true
        }
    }

    fun start() {
        if (thread != null) return
        val thread = Thread({ listen() }, "LAN Server Detector")
        thread.isDaemon = true
        this.thread = thread
        thread.start()
    }

    fun stop() {
        thread?.interrupt()
        thread = null
    }

    private fun listen() {
        try {
            MulticastSocket(PORT).use { socket ->
                socket.soTimeout = TIMEOUT
                @Suppress("DEPRECATION")
                socket.joinGroup(InetAddress.getByName(GROUP))
                val buffer = ByteArray(BUFFER)
                while (!Thread.currentThread().isInterrupted) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val payload = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                    Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "LAN server broadcast from ${packet.address.hostAddress}: $payload" }
                    add(packet.address.hostAddress, payload)
                }
            }
        } catch (error: IOException) {
            Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "Stopped listening for LAN servers: $error" }
        }
    }

    companion object {
        const val PORT = 4445
        const val GROUP = "224.0.2.60"
        const val TIMEOUT = 5000
        const val BUFFER = 1024
        const val MISSING_MOTD = "missing no"
        private const val MOTD_START = "[MOTD]"
        private const val MOTD_END = "[/MOTD]"
        private const val ADDRESS_START = "[AD]"
        private const val ADDRESS_END = "[/AD]"

        fun parseMotd(payload: String): String {
            val start = payload.indexOf(MOTD_START)
            if (start < 0) return MISSING_MOTD
            val end = payload.indexOf(MOTD_END, start + MOTD_START.length)
            if (end < 0) return MISSING_MOTD
            return payload.substring(start + MOTD_START.length, end)
        }

        fun parseAddress(payload: String): String? {
            val motdEnd = payload.indexOf(MOTD_END)
            if (motdEnd < 0) return null
            if (payload.indexOf(MOTD_END, motdEnd + MOTD_END.length) >= 0) return null
            val start = payload.indexOf(ADDRESS_START, motdEnd + MOTD_END.length)
            if (start < 0) return null
            val end = payload.indexOf(ADDRESS_END, start + ADDRESS_START.length)
            if (end < 0) return null
            return payload.substring(start + ADDRESS_START.length, end)
        }
    }
}
