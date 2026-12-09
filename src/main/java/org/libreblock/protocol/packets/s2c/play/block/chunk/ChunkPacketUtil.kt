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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.biome.source.PalettedBiomeArray
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.container.palette.PalettedContainerReader
import org.libreblock.data.world.container.palette.palettes.BiomePaletteFactory
import org.libreblock.data.world.container.palette.palettes.BlockStatePaletteFactory
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import java.util.*


object ChunkPacketUtil {

    fun readChunkPacket(buffer: PlayInByteBuffer, dimension: DimensionProperties, sectionBitMask: BitSet, addBitMask: BitSet? = null, complete: Boolean, containsSkyLight: Boolean): ChunkData? {
        return readPaletteChunk(buffer, dimension, sectionBitMask, complete, containsSkyLight)
    }

    fun readPaletteChunk(buffer: PlayInByteBuffer, dimension: DimensionProperties, sectionBitMask: BitSet?, complete: Boolean, skylight: Boolean = false): ChunkData {
        val chunkData = ChunkData()
        val sectionBlocks: Array<Array<BlockState?>?> = arrayOfNulls(dimension.sections)
        val biomes: Array<Array<Biome?>?> = arrayOfNulls(dimension.sections)

        for (sectionIndex in (0 until (sectionBitMask?.length() ?: dimension.sections))) { // max sections per chunks in chunk column
            if (sectionBitMask?.get(sectionIndex) == false) {
                continue
            }
            val sectionHeight = sectionIndex + dimension.minSection
            buffer.readShort() // non-air block count
            buffer.readShort() // fluid count


            sectionBlocks[sectionHeight - dimension.minSection] = PalettedContainerReader.unpack(buffer, buffer.session.registries.blockState, factory = BlockStatePaletteFactory)


            biomes[sectionHeight - dimension.minSection] = PalettedContainerReader.unpack(buffer, buffer.session.registries.biome.unsafeCast(), factory = BiomePaletteFactory)
        }

        chunkData.blocks = sectionBlocks
        chunkData.biomeSource = PalettedBiomeArray(biomes, dimension.minSection, BiomePaletteFactory.edgeBits)

        return chunkData
    }
}
