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
package org.libreblock.protocol.packets.s2c.common

import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class TransferS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val host = buffer.readString()
    val port = buffer.readVarInt()
    val properties: Map<String, String> = buffer.readMap(key = { buffer.readString() }, value = { buffer.readString() })

    fun write(buffer: PlayOutByteBuffer) {
        buffer.writeString(host)
        buffer.writeVarInt(port)
        buffer.writeVarInt(properties.size)
        for ((key, value) in properties) {
            buffer.writeString(key)
            buffer.writeString(value)
        }
    }

    override fun handle(session: PlaySession) {
        check(session.server != null) { "The current connection has no multiplayer server entry" }
        val handler = checkNotNull(session.transferHandler) { "No transfer handler" }
        // Something else already ended the session: it is not transferred.
        if (!session.handOff()) return
        handler(host, port, properties)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Transfer (host=$host, port=$port, properties=$properties)" }
    }
}
