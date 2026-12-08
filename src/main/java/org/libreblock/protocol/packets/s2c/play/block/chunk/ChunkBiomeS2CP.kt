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
package org.libreblock.protocol.packets.s2c.play.block.chunk

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.world.biome.source.SpatialBiomeArray
import org.libreblock.data.world.container.palette.PalettedContainerReader
import org.libreblock.data.world.container.palette.palettes.BiomePaletteFactory
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ChunkBiomeS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val data = buffer.readArray { ChunkBiomeData(buffer.readLongChunkPosition(), buffer.readByteArray()) }


    data class ChunkBiomeData(
        val position: ChunkPosition,
        val data: ByteArray,
    )

    override fun handle(session: PlaySession) {
        if (data.isEmpty()) return

        // TODO: Test implementation
        for ((position, data) in data) {
            val chunk = session.world.chunks[position] ?: continue
            val source = chunk.biomeSource.nullCast<SpatialBiomeArray>() ?: continue
            val buffer = PlayInByteBuffer(data, session)

            source.data = PalettedContainerReader.unpack<Biome?>(buffer, buffer.session.registries.biome.unsafeCast(), factory = BiomePaletteFactory) ?: continue
        }

        session.world.biomes.resetCache() // TODO (performance): Only for potentially affected chunks
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Chunk biome (data=$data)" }
    }
}
