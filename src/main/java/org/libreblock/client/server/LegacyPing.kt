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

package org.libreblock.client.server

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

/** The 1.6 server list ping used when the modern ping closes before a status response (spec ui/multiplayer-realms section 4.5). */
object LegacyPing {
    private const val CHANNEL = "MC|PingHost"
    private const val FAKE_PROTOCOL = 127

    data class Status(
        val version: String,
        val motd: String,
        val online: Int,
        val max: Int,
    )

    fun request(host: String, port: Int): ByteArray {
        val bytes = ByteArrayOutputStream()
        val output = DataOutputStream(bytes)
        output.write(byteArrayOf(0xFE.toByte(), 0x01, 0xFA.toByte()))
        output.writeLegacyString(CHANNEL)
        output.writeShort(7 + 2 * host.length)
        output.writeByte(FAKE_PROTOCOL)
        output.writeLegacyString(host)
        output.writeInt(port)
        return bytes.toByteArray()
    }

    /** Reads a reply after its `FF` byte; null when it is not a well-formed `§1` reply. */
    fun parse(input: DataInputStream): Status? {
        val length = input.readShort().toInt()
        val chars = CharArray(length) { input.readChar() }
        val parts = String(chars).split('\u0000', limit = 6)
        if (parts.size < 6 || parts[0] != "§1") return null
        return Status(parts[2], parts[3], parts[4].toIntOrNull() ?: -1, parts[5].toIntOrNull() ?: -1)
    }

    /** Pings over [socket], which another thread may close to end the ping. */
    fun ping(address: InetSocketAddress, host: String, port: Int, socket: Socket = Socket()): Status? {
        socket.use {
            socket.tcpNoDelay = true
            socket.connect(address)
            socket.getOutputStream().write(request(host, port))
            val input = DataInputStream(socket.getInputStream())
            if (input.read() != 0xFF) return null
            return parse(input)
        }
    }

    private fun DataOutputStream.writeLegacyString(string: String) {
        writeShort(string.length)
        writeChars(string)
    }
}
