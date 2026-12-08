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
import org.libreblock.protocol.protocol.ProtocolVersions.V_14W03B
import org.libreblock.protocol.protocol.ProtocolVersions.V_19W02A
import org.libreblock.protocol.protocol.ProtocolVersions.V_1_14
import org.libreblock.protocol.protocol.ProtocolVersions.V_1_8_9
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class OpenContainerS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val id = if (buffer.versionId <= V_1_14) buffer.readUnsignedByte() else buffer.readVarInt()  // ToDo: This is completely guessed, it has changed between 1.13 and 1.14, same as #L38
    val containerType: ContainerType = when {
        buffer.versionId < V_14W03B -> buffer.session.registries.containerType[buffer.readUnsignedByte()]
        buffer.versionId < V_1_14 -> buffer.readLegacyRegistryItem(buffer.session.registries.containerType)!! // TODO: version completely guessed
        else -> buffer.readRegistryItem(buffer.session.registries.containerType)
    }
    val title: ChatComponent = buffer.readNbtChatComponent()
    val slotCount: Int = if (buffer.versionId <= V_19W02A) buffer.readUnsignedByte() else 0 // ToDo: This is completely guessed, it is not present in 1.16.5 (unchecked)
    val hasTitle: Boolean = if (buffer.versionId > V_14W03B && buffer.versionId <= V_1_8_9) buffer.readBoolean() else true // TODO: upper version (1.8) is probably wrong. it changed between 1.7.10..1.8
    var entityId: Int? = if ((buffer.versionId >= V_19W02A && containerType.identifier == DefaultInventoryTypes.HORSE) || buffer.versionId < V_14W03B) {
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
