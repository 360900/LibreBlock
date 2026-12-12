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


import de.bixilon.kutil.array.ArrayUtil.cast
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.update.block.ProposedBlockChange
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class BlocksS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val chunkPosition: ChunkPosition
    val updates: Array<ProposedBlockChange>

    init {
        val raw = buffer.readLong()
        chunkPosition = ChunkPosition((raw shr 42).toInt(), (raw shl 22 shr 42).toInt())
        val yOffset = ((raw shl 44 shr 44) * ChunkSize.SECTION_HEIGHT_Y).toInt()
        val data = buffer.readWideVarLongArray()
        updates = arrayOfNulls<ProposedBlockChange>(data.size).cast()
        for ((index, entry) in data.withIndex()) {
            val position = InChunkPosition(
                (entry shr 8 and 0x0F).toInt(),
                (entry and 0x0F).toInt() + yOffset,
                (entry shr 4 and 0xF).toInt()
            )
            val id = (entry ushr 12).toInt()
            val registry = buffer.session.registries.blockState
            val unknown = !registry.contains(id)

            updates[index] = ProposedBlockChange(position, if (unknown) null else registry.getOrNull(id), unknown)
        }
    }

    /** Entries in order; an unknown state fails at its entry unless pending or out of bounds (block/client-prediction 26). */
    override fun handle(session: PlaySession) {
        val chunk = session.world.chunks[chunkPosition]
        val apply = ArrayList<ProposedBlockChange>(updates.size)
        for (update in updates) {
            val position = BlockPosition.of(chunkPosition, update.position)
            if (session.predictions.intercept(position, update.state, update.unknown)) continue
            if (!update.unknown) {
                apply += update
                continue
            }
            if (!session.world.isValidPosition(position.x, position.y, position.z)) continue
            chunk?.apply(*apply.toTypedArray())
            throw NullPointerException("Unknown block state at $position")
        }
        chunk?.apply(*apply.toTypedArray())
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Blocks (chunkPosition=${chunkPosition}, size=${updates.size})" }
    }
}
