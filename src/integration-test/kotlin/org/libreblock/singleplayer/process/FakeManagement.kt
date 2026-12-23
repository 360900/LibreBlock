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

import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A management API endpoint for [FakeServer]: bearer authentication, one text frame per message, [handler] answers each request with its parameters. */
class FakeManagement(port: Int, private val secret: String, private val handler: (String, Long, String?, OutputStream) -> Unit) {
    private val socket = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
    private val outputs = CopyOnWriteArrayList<OutputStream>()

    init {
        thread(isDaemon = true) {
            while (true) {
                val client = socket.accept()
                thread(isDaemon = true) { serve(client) }
            }
        }
    }

    fun push(text: String) = outputs.forEach { send(it, text) }

    fun awaitClient(timeout: Long = 10_000L) {
        val deadline = System.currentTimeMillis() + timeout
        while (outputs.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(10)
    }

    private fun serve(client: Socket) = client.use {
        val input = DataInputStream(client.getInputStream())
        val output = client.getOutputStream()
        val lines = generateSequence { line(input) }.takeWhile { it.isNotEmpty() }.toList()
        val headers = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        if (headers["authorization"] != "Bearer $secret") {
            val body = """{"error":"Unauthorized","message":"Invalid API key"}"""
            output.write("HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".encodeToByteArray())
            output.flush()
            return@use
        }
        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((headers["sec-websocket-key"] + GUID).encodeToByteArray()))
        output.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".encodeToByteArray())
        output.flush()
        outputs += output
        try {
            while (true) {
                val first = input.readUnsignedByte()
                var length = (input.readUnsignedByte() and 0x7F).toLong()
                if (length == 126L) length = input.readUnsignedShort().toLong() else if (length == 127L) length = input.readLong()
                val mask = ByteArray(4).also { input.readFully(it) }
                val payload = ByteArray(length.toInt()).also { input.readFully(it) }
                for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                when (first and 0x0F) {
                    0x8 -> return@use
                    0x1 -> {
                        val text = payload.decodeToString()
                        val method = Regex("\"method\":\"([^\"]+)\"").find(text)!!.groupValues[1]
                        val id = Regex("\"id\":(\\d+)").find(text)!!.groupValues[1].toLong()
                        val params = Regex("\"params\":(.*)}$").find(text)?.groupValues?.get(1)
                        println("Management $method ${params ?: ""}")
                        handler(method, id, params, output)
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            outputs -= output
        }
    }

    private fun line(input: DataInputStream): String? {
        val line = StringBuilder()
        while (true) {
            val char = input.read()
            if (char < 0) return if (line.isEmpty()) null else line.toString()
            if (char == '\n'.code) return line.toString().trimEnd('\r')
            line.append(char.toChar())
        }
    }

    companion object {
        private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

        fun disconnect(output: OutputStream) = synchronized(output) {
            output.write(byteArrayOf(0x88.toByte(), 0x00))
            output.flush()
        }

        fun send(output: OutputStream, text: String) = synchronized(output) {
            val payload = text.encodeToByteArray()
            output.write(0x81)
            if (payload.size < 126) output.write(payload.size) else {
                output.write(126); output.write(payload.size shr 8); output.write(payload.size and 0xFF)
            }
            output.write(payload)
            output.flush()
        }
    }
}
