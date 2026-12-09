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

import org.libreblock.util.json.Jackson
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets.UTF_8
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

data class StatusResponse(
    val protocol: Int?,
    val name: String?,
    val motd: String?,
    val json: String,
)

object StatusProbe {
    private const val HOST = "127.0.0.1"
    private const val MAX_PACKET = 2 * 1024 * 1024

    fun ping(
        port: Int,
        protocol: Int,
        timeout: Duration = 2.seconds,
        host: String = HOST,
    ): StatusResponse {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeout.inWholeMilliseconds.toInt())
            socket.soTimeout = timeout.inWholeMilliseconds.toInt()

            val output = socket.getOutputStream()
            output.write(handshake(host, port, protocol))
            output.write(frame(byteArrayOf(0)))
            output.flush()

            val input = socket.getInputStream()
            val length = readVarInt(input)
            if (length !in 1..MAX_PACKET) throw IOException("Invalid status packet length $length")
            val payload = input.readNBytes(length)
            if (payload.size != length) throw EOFException("Truncated status packet")

            val body = ByteArrayInputStream(payload)
            val id = readVarInt(body)
            if (id != 0) throw IOException("Unexpected status packet id $id")
            return parse(readString(body))
        }
    }

    private fun handshake(host: String, port: Int, protocol: Int): ByteArray {
        val payload = ByteArrayOutputStream()
        writeVarInt(payload, 0)
        writeVarInt(payload, protocol)
        writeString(payload, host)
        payload.write(port ushr 8)
        payload.write(port and 0xFF)
        writeVarInt(payload, 1)
        return frame(payload.toByteArray())
    }

    private fun frame(payload: ByteArray): ByteArray {
        val output = ByteArrayOutputStream(payload.size + 5)
        writeVarInt(output, payload.size)
        output.write(payload)
        return output.toByteArray()
    }

    private fun parse(json: String): StatusResponse {
        val node = Jackson.MAPPER.readTree(json)
        val version = node["version"]
        val description = node["description"]
        val motd = when {
            description == null || description.isNull -> null
            description.isTextual -> description.asText()
            else -> description["text"]?.asText() ?: description.toString()
        }
        return StatusResponse(
            protocol = version?.get("protocol")?.asInt(),
            name = version?.get("name")?.asText(),
            motd = motd,
            json = json,
        )
    }

    private fun readString(input: InputStream): String {
        val length = readVarInt(input)
        if (length !in 0..MAX_PACKET) throw IOException("Invalid string length $length")
        val bytes = input.readNBytes(length)
        if (bytes.size != length) throw EOFException("Truncated string")
        return String(bytes, UTF_8)
    }

    private fun readVarInt(input: InputStream): Int {
        var value = 0
        var shift = 0
        while (true) {
            val byte = input.read()
            if (byte < 0) throw EOFException("Unexpected end of stream")
            value = value or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) return value
            shift += 7
            if (shift >= 35) throw IOException("VarInt is too big")
        }
    }

    private fun writeVarInt(output: ByteArrayOutputStream, value: Int) {
        var current = value
        do {
            var byte = current and 0x7F
            current = current ushr 7
            if (current != 0) byte = byte or 0x80
            output.write(byte)
        } while (current != 0)
    }

    private fun writeString(output: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(UTF_8)
        writeVarInt(output, bytes.size)
        output.write(bytes)
    }
}
