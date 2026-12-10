/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.c2s.common

import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class ResourcepackC2SP(
    val uuid: UUID,
    val status: ResourcePackStates,
) : PlayC2SPacket {

    constructor(buffer: PlayInByteBuffer) : this(buffer.readUUID(), readStatus(buffer))

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeUUID(uuid)
        buffer.writeVarInt(status.ordinal)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Resourcepack (uuid=$uuid, status=$status)" }
    }

    enum class ResourcePackStates {
        SUCCESSFULLY,
        DECLINED,
        FAILED_DOWNLOAD,
        ACCEPTED,

        // all below added in 1.20.3-pre1
        DOWNLOADED, // TODO: added in 1.20.3-pre3
        INVALID_URL,
        FAILED_RELOAD,
        DISCARDED,
        ;

        companion object {
            fun of(id: Int): ResourcePackStates {
                require(id in ResourcePackStates.entries.indices) { "Invalid resource pack result: $id" }
                return ResourcePackStates.entries[id]
            }
        }
    }

    companion object {
        private fun readStatus(buffer: PlayInByteBuffer): ResourcePackStates {
            return ResourcePackStates.of(buffer.readVarInt())
        }
    }
}
