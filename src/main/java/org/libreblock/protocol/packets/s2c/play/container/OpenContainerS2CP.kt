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
package org.libreblock.protocol.packets.s2c.play.container

import org.libreblock.data.container.DefaultInventoryTypes
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class OpenContainerS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val id = buffer.readVarInt()
    val containerType: ContainerType = buffer.readRegistryItem(buffer.session.registries.containerType)
    val title: ChatComponent = buffer.readNbtChatComponent()
    val slotCount: Int = 0
    val hasTitle: Boolean = true
    var entityId: Int? = if (containerType.identifier == DefaultInventoryTypes.HORSE) {
        buffer.readInt()
    } else {
        null
    }
    // TODO: the buffer should be supplied to the container for reading custom properties (e.g. entityId)

    override fun handle(session: PlaySession) {
        if (id == PlayerInventory.CONTAINER_ID) return
        val title = if (hasTitle) title else null
        val container = containerType.factory.build(session, containerType, title, slotCount, id)

        session.player.items.containers[id] = container
        session.player.items.opened = container
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Open container (id=$id, containerType=$containerType, title=\"$title\", slotCount=$slotCount, hasTitle=$hasTitle, entityId=$entityId)" }
    }
}
