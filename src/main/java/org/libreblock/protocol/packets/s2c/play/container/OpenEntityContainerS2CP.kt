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
package org.libreblock.protocol.packets.s2c.play.container

import org.libreblock.data.container.types.HorseMenu
import org.libreblock.data.container.types.NautilusMenu
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.water.AbstractNautilus
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class OpenEntityContainerS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val containerId = buffer.readVarInt()
    val columns: Int = buffer.readVarInt()
    val entityId: Int = buffer.readInt()

    override fun handle(session: PlaySession) {
        require(columns in 0..MAX_COLUMNS) { "Mount screen columns out of bounds: $columns" }
        val container = when (val entity = session.world.entities[entityId]) {
            is AbstractHorse -> HorseMenu(session, containerId, columns, entity)
            is AbstractNautilus -> NautilusMenu(session, containerId, columns, entity)
            else -> return
        }
        session.player.items.containers[containerId] = container
        session.player.items.opened = container
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Open entity container (containerId=$containerId, columns=$columns, entityId=$entityId)" }
    }

    companion object {
        /** Largest count whose highest horse menu slot index fits a signed 16-bit slot (physics/vehicles 48). */
        const val MAX_COLUMNS = 10910
    }
}
