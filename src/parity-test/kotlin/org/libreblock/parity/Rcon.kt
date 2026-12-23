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

import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Source RCON protocol client. */
class Rcon(host: String, port: Int, password: String) : AutoCloseable {
    private val socket = Socket().apply { connect(InetSocketAddress(host, port), 5000); soTimeout = 30_000 }
    private val input = DataInputStream(socket.getInputStream())
    private var id = 0

    init {
        val id = send(AUTH, password)
        while (true) {
            val packet = read()
            if (packet.type != AUTH_RESPONSE) continue
            if (packet.id != id) throw IOException("RCON authentication failed")
            break
        }
    }

    @Synchronized
    fun command(command: String): String {
        val id = send(COMMAND, command)
        var end = -1
        val response = StringBuilder()
        while (true) {
            val packet = read()
            if (packet.id == end) return response.toString()
            if (packet.id != id) continue
            response.append(packet.body)
            if (end < 0) end = send(RESPONSE, "") // unknown request type, echoed after all fragments of the command response; sent alone, as the connection can break when two requests arrive together
        }
    }

    private fun send(type: Int, body: String): Int {
        val id = ++id
        val bytes = body.toByteArray(Charsets.UTF_8)
        val buffer = ByteBuffer.allocate(14 + bytes.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(10 + bytes.size).putInt(id).putInt(type).put(bytes).put(0).put(0)
        socket.getOutputStream().apply { write(buffer.array()); flush() }
        return id
    }

    private fun read(): Packet {
        val length = Integer.reverseBytes(input.readInt())
        val data = ByteArray(length).also { input.readFully(it) }
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        return Packet(buffer.int, buffer.int, String(data, 8, length - 10, Charsets.UTF_8))
    }

    override fun close() = socket.close()

    private class Packet(val id: Int, val type: Int, val body: String)

    private companion object {
        const val RESPONSE = 0
        const val COMMAND = 2
        const val AUTH_RESPONSE = 2
        const val AUTH = 3
    }
}
