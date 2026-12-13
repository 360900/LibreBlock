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

package org.libreblock.data.world.container.biome

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.exception.Broken
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.container.SectionDataProvider
import org.libreblock.data.world.container.palette.ArraySectionStorage
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition

class BiomeSectionDataProvider(
    lock: Lock? = null,
    val section: ChunkSection,
) : SectionDataProvider<Biome>(lock, false) {

    override fun create() = ArraySectionStorage(arrayOfNulls<Biome?>(ChunkSize.BLOCKS_PER_SECTION))


    fun getCached(position: InSectionPosition): Biome? {
        return super.get(position)
    }

    @Deprecated("Use world biome accessor", level = DeprecationLevel.ERROR)
    override fun get(position: InSectionPosition) = Broken()

    @Deprecated("Use world biome accessor", level = DeprecationLevel.ERROR)
    override fun get(x: Int, y: Int, z: Int) = Broken()
}
