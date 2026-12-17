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

package org.libreblock.protocol.address

import org.libreblock.protocol.protocol.ProtocolDefinition
import java.io.ByteArrayOutputStream
import java.net.IDN
import java.nio.charset.StandardCharsets

data class HandshakeAddress(
    val host: String,
    val port: Int,
    val intent: Int,
)

data class ParsedAddress(
    val host: String,
    val port: Int,
    val id: String?,
    val properties: List<Pair<String, String>>,
)

object AddressBuilder {
    private const val SAFE = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789.-*_"
    private val HEX = "0123456789ABCDEF".toCharArray()

    fun typed(typed: String, resolvedHost: String, resolvedPort: Int): HandshakeAddress {
        val parsed = parse(typed)
        val properties = LinkedHashMap<String, String>()
        for ((key, value) in parsed.properties) properties[key] = value
        if (parsed.id != null) {
            properties.remove("_id")
            properties["_id"] = parsed.id
        }
        properties.remove("_o")
        if (resolvedHost != parsed.host || resolvedPort != parsed.port) {
            properties["_o"] = "${parsed.host}:${parsed.port}"
        }
        return HandshakeAddress(host(resolvedHost, properties), resolvedPort, 2)
    }

    fun transfer(host: String, port: Int, source: Map<String, String>, resolvedHost: String, resolvedPort: Int): HandshakeAddress {
        validateTransfer(host, port)
        val properties = LinkedHashMap<String, String>()
        for ((key, value) in source) properties[key] = value
        properties.remove("_o")
        if (resolvedHost != host || resolvedPort != port) {
            properties["_o"] = "$host:$port"
        }
        return HandshakeAddress(host(resolvedHost, properties), resolvedPort, 3)
    }

    fun validateTransfer(host: String, port: Int) {
        require(port in 0..65535) { "Port out of range: $port" }
        require(!containsPort(host)) { "Host already contains a port: $host" }
        require(!host.startsWith("[") || host.indexOf(']') == host.length - 1) { "Malformed bracketed host: $host" }
    }

    private fun containsPort(host: String): Boolean {
        if (host.startsWith("[")) {
            val end = host.indexOf(']')
            return end >= 0 && end + 1 < host.length && host[end + 1] == ':'
        }
        val colon = host.indexOf(':')
        if (colon < 0 || host.indexOf(':', colon + 1) >= 0) return false
        return host.substring(colon + 1).toIntOrNull() != null
    }

    fun realms(address: String, reportedHost: String, reportedPort: Int): HandshakeAddress {
        return HandshakeAddress(reportedHost, reportedPort, 2)
    }

    fun parse(typed: String): ParsedAddress {
        val queryStart = typed.lastIndexOf('?')
        val address = if (queryStart >= 0) typed.substring(0, queryStart) else typed
        val query = if (queryStart >= 0) typed.substring(queryStart + 1) else ""
        val idEnd = address.indexOf('@')
        val id = if (idEnd >= 0) address.substring(0, idEnd) else null
        val hostPart = if (idEnd >= 0) address.substring(idEnd + 1) else address
        val (host, port) = split(hostPart)

        val properties = ArrayList<Pair<String, String>>()
        if (query.isNotEmpty()) {
            for (pair in query.split('&')) {
                if (pair.isEmpty()) continue
                val equals = pair.indexOf('=')
                val key = formDecode(if (equals >= 0) pair.substring(0, equals) else pair)
                val value = if (equals >= 0) formDecode(pair.substring(equals + 1)) else ""
                properties += key to value
            }
        }
        return ParsedAddress(host, port, id, properties)
    }

    fun ascii(host: String): String {
        return try {
            IDN.toASCII(host)
        } catch (_: IllegalArgumentException) {
            ""
        }
    }

    private fun split(address: String): Pair<String, Int> {
        if (address.startsWith("[")) {
            val end = address.indexOf(']')
            require(end >= 0) { "Invalid IPv6 address" }
            val host = address.substring(1, end)
            val port = if (end + 1 < address.length && address[end + 1] == ':') {
                address.substring(end + 2).toInt()
            } else {
                ProtocolDefinition.DEFAULT_PORT
            }
            return host to port
        }
        val colon = address.lastIndexOf(':')
        if (colon < 0 || address.indexOf(':') != colon) {
            return address to ProtocolDefinition.DEFAULT_PORT
        }
        return address.substring(0, colon) to address.substring(colon + 1).toInt()
    }

    private fun host(host: String, properties: Map<String, String>): String {
        if (properties.isEmpty()) return host
        return host + "?" + properties.entries.joinToString("&") { (key, value) ->
            val encoded = formEncode(key)
            if (value.isEmpty()) encoded else "$encoded=${formEncode(value)}"
        }
    }

    private fun formEncode(value: String): String {
        val out = StringBuilder()
        for (byte in value.toByteArray(StandardCharsets.UTF_8)) {
            val char = byte.toInt() and 0xFF
            when {
                char.toChar() in SAFE -> out.append(char.toChar())
                char == ' '.code -> out.append('+')
                else -> out.append('%').append(HEX[char shr 4]).append(HEX[char and 0x0F])
            }
        }
        return out.toString()
    }

    private fun formDecode(value: String): String {
        val out = ByteArrayOutputStream(value.length)
        var index = 0
        while (index < value.length) {
            val char = value[index]
            when (char) {
                '+' -> {
                    out.write(' '.code)
                    index++
                }

                '%' -> {
                    require(index + 2 < value.length) { "Invalid escape" }
                    val high = Character.digit(value[index + 1], 16)
                    val low = Character.digit(value[index + 2], 16)
                    require(high >= 0 && low >= 0) { "Invalid escape" }
                    out.write(high shl 4 or low)
                    index += 3
                }

                else -> {
                    val pair = Character.isHighSurrogate(char) && index + 1 < value.length && Character.isLowSurrogate(value[index + 1])
                    val text = if (pair) value.substring(index, index + 2) else char.toString()
                    out.write(text.toByteArray(StandardCharsets.UTF_8))
                    index += if (pair) 2 else 1
                }
            }
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }
}
