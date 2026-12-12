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


package org.libreblock.singleplayer.management

import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** A websocket peer with the management server's authentication (statements 11 to 15) that answers each text message with [handler]. */
class FakeManagementServer(
    private val secret: String = SECRET,
    private val origins: List<String> = emptyList(),
    var handler: (String) -> List<String> = { emptyList() },
) : AutoCloseable {
    private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val port get() = socket.localPort
    val received = LinkedBlockingQueue<String>()
    val requests = CopyOnWriteArrayList<Map<String, String>>()
    private val clients = CopyOnWriteArrayList<Socket>()
    private val outputs = CopyOnWriteArrayList<OutputStream>()

    init {
        Thread({
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                clients += client
                Thread({ serve(client) }, "fake-management").apply { isDaemon = true; start() }
            }
        }, "fake-management-accept").apply { isDaemon = true; start() }
    }

    fun next(): String = received.poll(10, TimeUnit.SECONDS) ?: throw AssertionError("No message received")

    fun push(text: String) = outputs.forEach { synchronized(it) { frame(it, 0x1, text.encodeToByteArray()) } }

    fun disconnect() = clients.forEach { it.close() }

    private fun serve(client: Socket) = try {
        val input = DataInputStream(client.getInputStream())
        val output = client.getOutputStream()
        val lines = generateSequence { readLine(input) }.takeWhile { it.isNotEmpty() }.toList()
        val headers = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        requests += headers + ("path" to lines.first().split(' ')[1])
        val reason = reason(headers)
        if (reason != null) {
            val body = """{"error":"Unauthorized","message":"$reason"}""".encodeToByteArray()
            output.write("HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".encodeToByteArray() + body)
            output.flush()
            client.close()
        } else {
            val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((headers["sec-websocket-key"] + GUID).encodeToByteArray()))
            val protocol = if (headers["authorization"]?.startsWith(ManagementClient.BEARER) == true) "" else "Sec-WebSocket-Protocol: $SUBPROTOCOL\r\n"
            output.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n$protocol\r\n".encodeToByteArray())
            output.flush()
            outputs += output
            read(input, output)
        }
    } catch (_: Exception) {
    } finally {
        client.close()
    }

    /** Statement 13: bearer first, then the subprotocol token with an allowed origin. */
    private fun reason(headers: Map<String, String>): String? {
        val authorization = headers["authorization"]
        val protocol = headers["sec-websocket-protocol"]
        val token = when {
            authorization != null && authorization.startsWith(ManagementClient.BEARER) -> authorization.removePrefix(ManagementClient.BEARER).trim()
            protocol != null && protocol.startsWith("$SUBPROTOCOL,") -> {
                if (headers["origin"].isNullOrEmpty() || headers["origin"] !in origins) return "Origin Not Allowed"
                protocol.removePrefix("$SUBPROTOCOL,").trim()
            }

            else -> return "Missing API key"
        }
        return if (token.isEmpty() || token != secret) "Invalid API key" else null
    }

    private fun read(input: DataInputStream, output: OutputStream) {
        val message = StringBuilder()
        while (true) {
            val first = input.readUnsignedByte()
            val second = input.readUnsignedByte()
            var length = (second and 0x7F).toLong()
            if (length == 126L) length = input.readUnsignedShort().toLong() else if (length == 127L) length = input.readLong()
            val mask = ByteArray(4).also { input.readFully(it) }
            val payload = ByteArray(length.toInt()).also { input.readFully(it) }
            for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            when (first and 0x0F) {
                0x8 -> {
                    synchronized(output) { frame(output, 0x8, payload) }
                    return
                }

                0x9 -> synchronized(output) { frame(output, 0xA, payload) }
                0x0, 0x1 -> {
                    message.append(payload.decodeToString())
                    if (first and 0x80 != 0) {
                        val text = message.toString()
                        message.setLength(0)
                        received += text
                        for (reply in handler(text)) synchronized(output) { frame(output, 0x1, reply.encodeToByteArray()) }
                    }
                }
            }
        }
    }

    private fun frame(output: OutputStream, opcode: Int, payload: ByteArray) {
        output.write(0x80 or opcode)
        when {
            payload.size < 126 -> output.write(payload.size)
            payload.size < 65536 -> {
                output.write(126); output.write(payload.size shr 8); output.write(payload.size and 0xFF)
            }

            else -> {
                output.write(127)
                for (shift in 56 downTo 0 step 8) output.write((payload.size.toLong() shr shift).toInt() and 0xFF)
            }
        }
        output.write(payload)
        output.flush()
    }

    private fun readLine(input: DataInputStream): String? {
        val line = StringBuilder()
        while (true) {
            val char = input.read()
            if (char < 0) return if (line.isEmpty()) null else line.toString()
            if (char == '\n'.code) return line.toString().trimEnd('\r')
            line.append(char.toChar())
        }
    }

    override fun close() {
        socket.close()
        disconnect()
    }

    companion object {
        const val SECRET = "abcdefghij0123456789abcdefghij0123456789"
        const val SUBPROTOCOL = "minecraft-v1"
        private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    }
}
