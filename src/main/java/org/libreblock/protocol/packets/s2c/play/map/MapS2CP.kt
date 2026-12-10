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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class MapS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val id = buffer.readVarInt()
    val scale = buffer.readByte().toInt()
    val locked = buffer.readBoolean()
    val pins: Map<Vec2i, MapPin>

    val columns: Int
    val rows: Int
    val xOffset: Int
    val yOffset: Int
    val colors: ByteArray

    init {
        val pins: MutableMap<Vec2i, MapPin> = mutableMapOf()
        buffer.readOptional {
            buffer.readArray {
                val id = buffer.readVarInt()
                val type = MapPinTypes.VALUES.getOrNull(id) ?: throw IllegalArgumentException("Unknown map decoration type $id")
                val position = Vec2i(buffer.readByte().toInt(), buffer.readByte().toInt())
                val direction = buffer.readUnsignedByte() and 0x0F
                val displayName = buffer.readOptional { buffer.readNbtChatComponentWithQuota() }
                pins[position] = MapPin(direction, type, displayName)
            }
        }

        this.pins = pins

        columns = buffer.readUnsignedByte()
        if (columns > 0) {
            rows = buffer.readUnsignedByte()
            xOffset = buffer.readUnsignedByte()
            yOffset = buffer.readUnsignedByte()
            colors = buffer.readByteArray()
        } else {
            rows = 0
            xOffset = 0
            yOffset = 0
            colors = ByteArray(0)
        }
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Map (id=$id, scale=$scale, pins=$pins)" }
    }
}
