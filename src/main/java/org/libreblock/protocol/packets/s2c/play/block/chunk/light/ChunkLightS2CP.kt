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
package org.libreblock.protocol.packets.s2c.play.block.chunk.light


import org.libreblock.config.StaticConfiguration
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.registry.PacketExtraHandler
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ChunkLightS2CP(
    buffer: PlayInByteBuffer,
    val position: ChunkPosition = ChunkPosition(buffer.readVarInt(), buffer.readVarInt()),
) : PlayS2CPacket {
    val light: LightData = LightData.read(buffer)

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Chunk light (position=$position)" }
    }

    override fun handle(session: PlaySession) {
        session.world.lightTasks.update(position, light)
    }

    companion object : PacketExtraHandler {
        override fun skip(session: Session) = StaticConfiguration.IGNORE_SERVER_LIGHT
    }
}
