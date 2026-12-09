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

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.memory.allocator.ByteAllocator
import org.libreblock.config.StaticConfiguration
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.play.block.chunk.light.ChunkLightS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

class ChunkS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val position: ChunkPosition
    val prototype: ChunkData = ChunkData()
    var action: ChunkAction = ChunkAction.CREATE
        private set
    private var readingData: ChunkReadingData? = null

    init {
        val dimension = buffer.session.world.dimension
        position = buffer.readChunkPosition()
        buffer.readArray { buffer.readVarInt(); buffer.readLongArray() } // heightmaps
        val length = buffer.readVarInt()
        val data = ALLOCATOR.allocate(length)
        buffer.readByteArray(data, 0, length)
        readingData = ChunkReadingData(data, PlayInByteBuffer(data, buffer.session), dimension)

        // set position to expected read positions; the server sometimes sends a bunch of useless zeros (~ 190k), thanks @pokechu22

        this.prototype.entities = buffer.readBlockEntities()

        if (StaticConfiguration.IGNORE_SERVER_LIGHT) {
            buffer.offset = buffer.data.offset + buffer.size
        } else {
            this.prototype.update(ChunkLightS2CP(buffer, position).prototype)
        }
    }

    private fun PlayInByteBuffer.readBlockEntities(): Int2ObjectOpenHashMap<JsonObject>? {
        val count = readVarInt()
        if (count <= 0) return null
        val entities = Int2ObjectOpenHashMap<JsonObject>(count)

        for (i in 0 until count) {
            val xz = readUnsignedByte()
            val y = readShort()
            val type = session.registries.blockEntityType.getOrNull(readVarInt())
            val nbt = readNBT()?.asJsonObject() ?: continue
            if (nbt.isEmpty()) continue
            if (type == null) continue

            entities[InChunkPosition(xz shr 4, y.toInt(), xz and 0x0F).raw] = nbt
        }
        if (entities.isEmpty()) return null

        return entities
    }


    private fun ChunkReadingData.readChunkData() {
        val chunkData = ChunkPacketUtil.readPaletteChunk(buffer, dimension, null, complete = true, skylight = false)
        ALLOCATOR.free(data)
        this@ChunkS2CP.prototype.update(chunkData)
    }

    fun parse() {
        this.readingData?.readChunkData()
    }

    override fun handle(session: PlaySession) {
        handleChunk(session)
        session.util.chunkReceiver.onChunk()
    }

    private fun handleChunk(session: PlaySession) {
        if (action == ChunkAction.UNLOAD) {
            session.world.chunks -= position
            return
        }
        parse()
        session.world.chunks.update(position, prototype, action == ChunkAction.CREATE)
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Chunk (position=$position)" }
    }

    private class ChunkReadingData(
        val data: ByteArray,
        val buffer: PlayInByteBuffer,
        val dimension: DimensionProperties,
    )

    companion object {
        val ALLOCATOR = ByteAllocator()
    }
}
