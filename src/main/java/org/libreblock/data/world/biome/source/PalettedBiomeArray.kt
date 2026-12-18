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

package org.libreblock.data.world.biome.source

import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.world.container.palette.PalettedArray
import org.libreblock.data.world.positions.InChunkPosition

class PalettedBiomeArray(
    containers: Array<Array<Biome?>?>,
    private val minSection: Int,
    val bits: Int,
) : BiomeSource {
    private var containers: Array<PalettedArray<Biome>?> = compact(containers)
    override val flags = IntInlineEnumSet<BiomeSourceFlags>() + BiomeSourceFlags.VERTICAL + BiomeSourceFlags.HORIZONTAL
    private val mask = (1 shl bits) - 1

    override fun get(position: InChunkPosition): Biome? {
        val container = containers.getOrNull(position.sectionHeight - minSection) ?: return null

        val index = ((((position.inSectionPosition.y and mask) shl bits) or (position.z and mask)) shl bits) or (position.x and mask)
        return container.getOrThrow(index)
    }

    /** Entry 0 of the stored section (index `section - minSection`), the seed of the next replacement. A lookup error if the section has none. */
    fun seed(index: Int): Biome? {
        val container = containers.getOrNull(index) ?: return null
        return container.getOrThrow(0) ?: throw NullPointerException("Biome container $index has no entry 0")
    }

    fun set(index: Int, data: Array<Biome?>?) = set(index, data?.let { PalettedArray.of(it) })

    fun set(index: Int, data: PalettedArray<Biome>?) {
        if (index < 0) return
        if (index >= containers.size) {
            containers = containers.copyOf(index + 1)
        }
        containers[index] = data
    }

    fun setAll(data: Array<Array<Biome?>?>) {
        containers = compact(data)
    }

    private companion object {
        fun compact(containers: Array<Array<Biome?>?>) = Array(containers.size) { containers[it]?.let { container -> PalettedArray.of(container) } }
    }
}
