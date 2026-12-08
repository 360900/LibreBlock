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
package org.libreblock.protocol.packets.s2c.play.block

import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.ProtocolVersions.V_21W37A
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class BlockDataS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val position = if (buffer.versionId < ProtocolVersions.V_14W03B) {
        buffer.readShortBlockPosition()
    } else {
        buffer.readBlockPosition()
    }
    val type = if (buffer.versionId >= V_21W37A) {
        buffer.readRegistryItemOrNull(buffer.session.registries.blockEntityType)?.identifier
    } else {
        buffer.session.registries.blockDataType.getOrNull(buffer.readUnsignedByte())?.identifier
    }
    val nbt = buffer.readNBT().toJsonObject()

    override fun handle(session: PlaySession) {
        if (nbt == null) return

        val chunk = session.world.chunks[position.chunkPosition] ?: return
        val entity = chunk.updateBlockEntity(position.inChunkPosition) ?: return

        entity.updateNBT(nbt)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Block data (position=$position, type=$type, nbt=$nbt)" }
    }
}
