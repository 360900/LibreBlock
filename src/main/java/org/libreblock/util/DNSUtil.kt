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
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.xbill.DNS.Lookup
import org.xbill.DNS.SRVRecord
import org.xbill.DNS.Type

object DNSUtil {
    private val IPV4 = Regex("\\d{1,3}(\\.\\d{1,3}){3}")

    fun resolve(hostname: String): List<ServerAddress> {
        val parsed = AddressBuilder.parse(fixAddress(hostname))
        val host = AddressBuilder.ascii(parsed.host)
        if (host.isEmpty()) return listOf(ServerAddress("localhost", parsed.port))
        val original = ServerAddress(host, parsed.port)
        if (parsed.port != ProtocolDefinition.DEFAULT_PORT || host.contains(':') || IPV4.matches(host)) {
            // port provided or a literal IP, skip srv check
            return listOf(original)
        }

        val query = "_minecraft._tcp.$host"
        val records = catchAll { Lookup(query, Type.SRV).run() } ?: return listOf(original)
        val record = records.firstOrNull { it is SRVRecord } as? SRVRecord ?: return listOf(original)
        return listOf(ServerAddress(record.target.toString(true), record.port))
    }

    fun getServerAddress(hostname: String): ServerAddress {
        val parsed = AddressBuilder.parse(fixAddress(hostname))
        val host = AddressBuilder.ascii(parsed.host)
        return ServerAddress(if (host.isEmpty()) "localhost" else host, parsed.port)
    }

    /**
     * Replaces invalid chars to avoid copy and paste issues (like spaces, ...)
     */
    fun fixAddress(hostname: String): String {
        return hostname
            .lowercase()
            .replace("\\s+|\"|'|((https|http)://)+|/".toRegex(), "")
            .replace(',', '.')
            .removePrefix(":")
    }
}
