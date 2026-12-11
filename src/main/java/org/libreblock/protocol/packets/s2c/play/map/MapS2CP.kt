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

package org.libreblock.protocol.packets.s2c.play.map

import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class MapS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val id = buffer.readVarInt()
    val scale = buffer.readByte().toInt()
    val locked = buffer.readBoolean()
    val decorations: List<MapPin>?

    val columns: Int
    val rows: Int
    val xOffset: Int
    val yOffset: Int
    val colors: ByteArray

    init {
        decorations = buffer.readOptional {
            val count = buffer.readVarInt()
            if (count < 0) throw IllegalArgumentException("Negative decoration count $count")
            List(count) {
                val typeId = buffer.readVarInt()
                val type = MapPinTypes.VALUES.getOrNull(typeId) ?: throw IllegalArgumentException("Unknown map decoration type $typeId")
                val x = buffer.readByte()
                val y = buffer.readByte()
                val rotation = buffer.readByte().toInt() and 0x0F
                val displayName = buffer.readOptional { buffer.readNbtChatComponentWithQuota() }
                MapPin(type, x, y, rotation, displayName)
            }
        }

        columns = buffer.readUnsignedByte()
        if (columns > 0) {
            rows = buffer.readUnsignedByte()
            xOffset = buffer.readUnsignedByte()
            yOffset = buffer.readUnsignedByte()
            val length = buffer.readVarInt()
            if (length < 0 || length > buffer.size - buffer.offset) {
                throw IllegalArgumentException("Invalid map patch length $length")
            }
            colors = buffer.readByteArray(length)
        } else {
            rows = 0
            xOffset = 0
            yOffset = 0
            colors = ByteArray(0)
        }
    }

    override fun handle(session: PlaySession) {
        val record = session.world.maps.getOrCreate(id, scale.toByte(), locked)
        if (decorations != null) {
            record.decorations = decorations
        }
        if (columns > 0) {
            record.applyPatch(xOffset, yOffset, columns, rows, colors)
        }
        session.world.maps.flag(id)
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Map (id=$id, scale=$scale, decorations=$decorations)" }
    }
}
