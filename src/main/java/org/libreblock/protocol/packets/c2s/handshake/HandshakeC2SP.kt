/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.c2s.handshake

import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class HandshakeC2SP(
    val hostname: String,
    val port: Int,
    val action: Actions = Actions.STATUS,
    val protocolId: Int = ProtocolDefinition.QUERY_PROTOCOL_VERSION_ID,
) : C2SPacket {

    override fun write(buffer: OutByteBuffer) {
        buffer.writeVarInt(protocolId)
        check(hostname.length <= 1024) { "Host too long: ${hostname.length}" }
        buffer.writeString(hostname)
        buffer.writeShort(port)
        buffer.writeVarInt(action.protocolId)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Handshake (protocolId=$protocolId, hostname=${hostname}, port=${port}, action=$action)" }
    }

    enum class Actions(val protocolId: Int) {
        STATUS(1),
        PLAY(2),
        TRANSFER(3),
        ;
    }
}
