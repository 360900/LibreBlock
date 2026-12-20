/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.util

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.address.ParsedAddress
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.xbill.DNS.Lookup
import org.xbill.DNS.SRVRecord
import org.xbill.DNS.Type
import java.net.InetAddress

object DNSUtil {
    const val INVALID_HOST = "server.invalid"
    const val INVALID_PORT = 25565
    private val INVALID = ParsedAddress(INVALID_HOST, INVALID_PORT, null, emptyList())

    /** Quick play parses the raw value and falls back to the sentinel without LibreBlock's address cleanup. */
    fun parseQuickPlay(hostname: String): ParsedAddress {
        val parsed = try {
            AddressBuilder.parse(hostname)
        } catch (_: IllegalArgumentException) {
            return INVALID
        }
        return if (parsed.port in 0..65535) parsed else INVALID
    }

    fun resolveQuickPlay(hostname: String): List<ServerAddress> {
        val parsed = parseQuickPlay(hostname)
        return resolveHost(parsed.host, parsed.port)
    }

    fun resolve(hostname: String): List<ServerAddress> {
        val parsed = AddressBuilder.parse(fixAddress(hostname))
        return resolveHost(parsed.host, parsed.port)
    }

    fun resolveTransfer(host: String, port: Int): List<ServerAddress> = resolveHost(host, port)

    private fun resolveHost(hostname: String, port: Int): List<ServerAddress> {
        val raw = if (hostname.startsWith("[") && hostname.endsWith("]")) hostname.substring(1, hostname.length - 1) else hostname
        val literal = normalizeAddress(raw)
        val host = literal ?: AddressBuilder.ascii(raw)
        if (host.isEmpty()) return listOf(ServerAddress("localhost", port))
        val reported = if (literal != null) reportedHost(literal) else host
        val original = ServerAddress(host, port, reportedHostname = reported)
        if (port != ProtocolDefinition.DEFAULT_PORT || literal != null) {
            // port provided or a literal IP, skip srv check
            return listOf(original)
        }

        val query = "_minecraft._tcp.$host"
        val records = catchAll { Lookup(query, Type.SRV).run() } ?: return listOf(original)
        val record = records.firstOrNull { it is SRVRecord } as? SRVRecord ?: return listOf(original)
        return listOf(ServerAddress(record.target.toString(true), record.port))
    }

    /** The normalized IP text of a literal address, or null for a host name. */
    private fun normalizeAddress(host: String): String? = parseLiteral(host)?.let(::formatIp)

    private fun parseLiteral(host: String): InetAddress? {
        if (host.contains(':')) {
            if (host.any { it !in "0123456789abcdefABCDEF:." }) return null
            return catchAll { InetAddress.getByName(host) }?.takeIf { it.address.size == 16 }
        }
        val parts = host.split('.')
        if (parts.size != 4 || parts.any { it.isEmpty() || it.length > 3 || !it.all(Char::isDigit) || it.toInt() > 255 }) return null
        return catchAll { InetAddress.getByName(host) }?.takeIf { it.address.size == 4 }
    }

    private fun formatIp(address: InetAddress): String {
        val bytes = address.address
        if (bytes.size == 4) return bytes.joinToString(".") { (it.toInt() and 0xFF).toString() }
        return (0 until 8).joinToString(":") { index ->
            (((bytes[index * 2].toInt() and 0xFF) shl 8) or (bytes[index * 2 + 1].toInt() and 0xFF)).toString(16)
        }
    }

    private fun reportedHost(host: String): String {
        val address = parseLiteral(host) ?: return host
        val name = catchAll { address.hostName }
        if (name != null && name.isNotEmpty() && parseLiteral(name) == null) return name
        return host
    }

    fun getServerAddress(hostname: String): ServerAddress {
        val parsed = AddressBuilder.parse(fixAddress(hostname))
        val host = AddressBuilder.ascii(parsed.host)
        return ServerAddress(if (host.isEmpty()) "localhost" else host, parsed.port)
    }

    /**
     * Trims spaces and quotes around the whole address and replaces invalid chars in the host
     * to avoid copy and paste issues (like spaces, ...)
     */
    fun fixAddress(hostname: String): String {
        val trimmed = hostname.trim { it.isWhitespace() || it == '"' || it == '\'' }
        val queryStart = trimmed.lastIndexOf('?')
        val address = if (queryStart >= 0) trimmed.substring(0, queryStart) else trimmed
        val query = if (queryStart >= 0) trimmed.substring(queryStart) else ""
        val idEnd = address.indexOf('@')
        val id = if (idEnd >= 0) address.substring(0, idEnd + 1).replace("^(?i)((https|http)://)+".toRegex(), "") else ""
        return id + cleanHost(if (idEnd >= 0) address.substring(idEnd + 1) else address) + query
    }

    private fun cleanHost(hostname: String): String {
        val cleaned = hostname
            .replace("(?i)\\s+|\"|'|((https|http)://)+|/".toRegex(), "")
            .replace(',', '.')
        return if (cleaned.startsWith("::")) cleaned else cleaned.removePrefix(":")
    }
}
