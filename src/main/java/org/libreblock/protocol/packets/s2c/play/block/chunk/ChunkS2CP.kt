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
package org.libreblock.protocol.packets.s2c.play.block.chunk

import org.libreblock.data.world.chunk.chunk.BlockEntityData
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.chunk.ChunkSectionData
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ChunkS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val position: ChunkPosition
    private val session = buffer.session
    private val dimension = session.world.dimension
    private val heightmaps: Map<Int, IntArray?>
    private val data: ByteArray
    private val entities: List<BlockEntityData>
    val light: LightData
    private var sections: Array<ChunkSectionData>? = null

    init {
        position = buffer.readChunkPosition()
        heightmaps = HeightmapReader.read(buffer, dimension.height)

        val length = buffer.readVarInt()
        check(length >= 0) { "Negative chunk data size: $length" }
        check(length <= MAX_DATA) { "Chunk data size $length above $MAX_DATA" }
        data = ByteArray(length).also { buffer.readByteArray(it) }

        entities = BlockEntityReader.read(buffer)
        light = LightData.read(buffer)
    }

    /** Decodes the section bytes; done off the network thread. Running out of bytes is a decode error. */
    fun parse() {
        if (sections != null) return
        sections = ChunkPacketUtil.readSections(PlayInByteBuffer(data, session), dimension)
    }

    override fun handle(session: PlaySession) {
        if (session.world.chunks.isInWindow(position)) {
            try {
                parse()
            } catch (exception: ChunkPacketUtil.SectionsReadException) {
                session.world.chunks.update(position, ChunkData(sections = exception.sections, partial = exception.partial), false)
                throw exception.cause!!
            }
            val chunkData = ChunkData(sections = sections, blockEntities = entities, heightmaps = heightmaps)
            session.world.chunks.update(position, chunkData, false)
            session.world.biomes.resetCache(position)
            session.world.biomes.invalidateTints(position)
        }
        session.world.lightTasks.chunk(position, light)
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Chunk (position=$position)" }
    }

    companion object {
        const val MAX_DATA = 2097152
    }
}
