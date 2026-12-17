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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.world.biome.source.PalettedBiomeArray
import org.libreblock.data.world.container.palette.PalettedContainerReader
import org.libreblock.data.world.container.palette.palettes.BiomePaletteFactory
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.BitSet

class ChunkBiomeS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val data: List<ChunkBiomeData>

    init {
        val count = buffer.readVarInt()
        check(count >= 0) { "Negative chunk biome count: $count" }
        val data = ArrayList<ChunkBiomeData>(count)
        for (i in 0 until count) {
            val position = buffer.readLongChunkPosition()
            val size = buffer.readVarInt()
            check(size >= 0) { "Negative chunk biome size: $size" }
            check(size <= ChunkS2CP.MAX_DATA) { "Chunk biome size $size above ${ChunkS2CP.MAX_DATA}" }
            data += ChunkBiomeData(position, buffer.readByteArray(size))
        }
        this.data = data
    }

    data class ChunkBiomeData(
        val position: ChunkPosition,
        val data: ByteArray,
    )

    override fun handle(session: PlaySession) {
        for ((position, data) in this.data) {
            val chunk = session.world.chunks[position] ?: continue
            val dimension = session.world.dimension
            val buffer = PlayInByteBuffer(data, session)
            val source = chunk.biomeSource as? PalettedBiomeArray ?: PalettedBiomeArray(arrayOfNulls<Array<Biome?>?>(dimension.sections), dimension.minSection, BiomePaletteFactory.edgeBits).also { chunk.biomeSource = it }

            for (index in 0 until dimension.sections) {
                source.seed(index) // lookup error before the new bytes are read
                val invalid = BitSet()
                val biomes = PalettedContainerReader.compact<Biome>(buffer, session.registries.biome.unsafeCast(), factory = BiomePaletteFactory, invalid)
                if (!invalid.isEmpty) throw IllegalArgumentException("Unknown biome in section $index at ${invalid.nextSetBit(0)}")
                source.set(index, biomes)
            }
        }

        // load step for every listed entry, even one whose data was ignored
        for ((position, _) in data) {
            session.world.chunks.enableTicking(position)
            session.world.biomes.resetCache(position)
            session.world.biomes.invalidateTints(position)
        }
        for ((position, _) in data) {
            session.world.chunks.markForRender(position)
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Chunk biome (data=$data)" }
    }
}
