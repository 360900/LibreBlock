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
import org.libreblock.data.world.chunk.chunk.ChunkSectionData
import org.libreblock.data.world.container.palette.PalettedContainerReader
import org.libreblock.data.world.container.palette.palettes.BiomePaletteFactory
import org.libreblock.data.world.container.palette.palettes.BlockStatePaletteFactory
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import java.util.BitSet

object ChunkPacketUtil {

    /** Reads S sections, bottom to top. Running out of bytes is a decode error, except between two sections of a dimension with guessed bounds. */
    fun readSections(buffer: PlayInByteBuffer, dimension: DimensionProperties): Array<ChunkSectionData> {
        val sections = arrayOfNulls<ChunkSectionData>(dimension.sections)

        for (index in sections.indices) {
            if (dimension.guessedBounds && buffer.remaining <= 0) return sections.copyOf(index).unsafeCast()
            var partial: ChunkSectionData? = null
            try {
                val nonAir = buffer.readShort().toInt()
                val fluid = buffer.readShort().toInt()
                val invalid = BitSet()
                val blocks = PalettedContainerReader.compact<BlockState>(buffer, buffer.session.registries.blockState.unsafeCast(), factory = BlockStatePaletteFactory, invalid)
                partial = ChunkSectionData(nonAir, fluid, blocks, null, invalid.takeUnless { it.isEmpty })
                val biomes = PalettedContainerReader.compact<Biome>(buffer, buffer.session.registries.biome.unsafeCast(), factory = BiomePaletteFactory)

                sections[index] = ChunkSectionData(nonAir, fluid, blocks, biomes, partial.invalid)
            } catch (exception: Exception) {
                throw SectionsReadException(sections.copyOf(index).unsafeCast(), partial, exception)
            }
        }

        return sections.unsafeCast()
    }

    /** A read error in a section: [sections] were read before it, [partial] holds its blocks when only its biomes failed. */
    class SectionsReadException(val sections: Array<ChunkSectionData>, val partial: ChunkSectionData?, cause: Exception) : Exception(cause)
}
