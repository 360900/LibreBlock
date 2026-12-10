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
package org.libreblock.protocol.packets.s2c.play.world

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.i.Vec3i
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.waypoint.WaypointManager
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class WaypointS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val operation = buffer.readVarInt()
    val identifier: Any = if (buffer.readBoolean()) buffer.readUUID() else buffer.readString()
    val iconStyle: ResourceLocation = buffer.readResourceLocation()
    val color: Vec3i? = buffer.readOptional { Vec3i(buffer.readUnsignedByte(), buffer.readUnsignedByte(), buffer.readUnsignedByte()) }
    val type = buffer.readVarInt()
    val data: Data = when (type) {
        0 -> Data.Empty
        1 -> Data.Position(Vec3i(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()))
        2 -> Data.Chunk(Vec2i(buffer.readVarInt(), buffer.readVarInt()))
        3 -> Data.Azimuth(buffer.readFloat())
        else -> throw IllegalArgumentException("Unknown waypoint type $type")
    }

    sealed interface Data {
        data object Empty : Data
        data class Position(val position: Vec3i) : Data
        data class Chunk(val chunk: Vec2i) : Data
        data class Azimuth(val angle: Float) : Data
    }

    override fun handle(session: PlaySession) {
        val color = color?.let { (0xFF shl 24) or (it.x shl 16) or (it.y shl 8) or it.z }
        when (operation) {
            0, 2 -> session.waypoints.track(WaypointManager.Waypoint(identifier, iconStyle, color, data))
            1 -> session.waypoints.untrack(identifier)
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Waypoint (operation=$operation, identifier=$identifier, iconStyle=$iconStyle, color=$color, data=$data)" }
    }
}
