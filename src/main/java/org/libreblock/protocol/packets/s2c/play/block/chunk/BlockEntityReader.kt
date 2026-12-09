/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play.block.chunk

import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.world.chunk.chunk.BlockEntityData
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

object BlockEntityReader {

    fun read(buffer: PlayInByteBuffer): List<BlockEntityData> {
        val count = buffer.readVarInt()
        check(count >= 0) { "Negative block entity count: $count" }
        val entities = ArrayList<BlockEntityData>(count)

        for (i in 0 until count) {
            val xz = buffer.readUnsignedByte()
            val y = buffer.readShort().toInt()
            val id = buffer.readVarInt()
            val nbt = buffer.readNBT(MAX_NBT_BYTES, MAX_NBT_DEPTH)
            if (nbt != null && nbt !is Map<*, *>) throw IllegalArgumentException("Block entity data is not a compound")

            val type = buffer.session.registries.blockEntityType.getOrNull(id)
            if (type == null) {
                if (unknown.add(id)) {
                    Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Unknown block entity type $id, skipping" }
                }
                continue
            }

            entities += BlockEntityData(InChunkPosition(xz shr 4, y, xz and 0x0F), type, nbt?.toJsonObject())
        }
        return entities
    }

    const val MAX_NBT_BYTES = 2097152
    const val MAX_NBT_DEPTH = 512

    private val unknown = Collections.synchronizedSet(HashSet<Int>())
}
