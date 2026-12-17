/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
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

data class ServerAddress(
    val hostname: String,
    val port: Int = ProtocolDefinition.DEFAULT_PORT,
    /** The name reported for the connected address: the reverse-DNS name of a literal IP when one is found, else the IP or resolved name. Used for the handshake host field and the `_o` comparison, never to open the connection. */
    val reportedHostname: String = hostname,
) {

    override fun toString(): String {
        if (port == ProtocolDefinition.DEFAULT_PORT) {
            return hostname
        }
        return "$hostname:$port"
    }
}
