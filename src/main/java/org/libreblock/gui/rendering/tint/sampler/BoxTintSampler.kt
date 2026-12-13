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

package org.libreblock.gui.rendering.tint.sampler

import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.TintProvider

/** Averages biome colors over the horizontal (2r + 1)² square (rendering/item-glint-dye, rule 16). */
class BoxTintSampler(val radius: Int, private val cache: BiomeTintCache? = null) : TintSampler {

    private fun biome(chunk: Chunk, position: BlockPosition, offset: BlockPosition): Biome? {
        if (offset == BlockPosition.EMPTY) return chunk.world.biomes.accessor[chunk, position.inChunkPosition]
        return chunk.neighbours.traceBiome(position.inChunkPosition, offset) ?: chunk.world.biomes[position + offset]
    }

    private inline fun blend(chunk: Chunk, position: BlockPosition, sample: BlockPosition, resolver: Any, crossinline color: (Biome?, BlockPosition) -> RGBColor): RGBColor {
        val cache = cache
        if (cache != null) cache.get(resolver, sample.x, sample.y, sample.z).let { if (it != BiomeTintCache.UNSET) return it.rgb() }
        val blended = BiomeTintCache.blend(radius, sample.x, sample.y, sample.z) { x, y, z ->
            val target = BlockPosition(x, y, z)
            color(biome(chunk, position, target - position), target).rgb
        }
        cache?.set(resolver, sample.x, sample.y, sample.z, blended)
        return blended.rgb()
    }

    override fun getFluidTint(chunk: Chunk, position: BlockPosition, provider: TintProvider): RGBColor {
        return blend(chunk, position, position, provider to FLUID) { biome, target -> provider.getFluidTint(biome, target) }
    }

    override fun getBlockTint(chunk: Chunk, state: BlockState, position: BlockPosition, result: RGBArray, provider: TintProvider) {
        val sample = provider.samplePosition(state, position)
        for (index in 0 until provider.count) {
            result[index] = blend(chunk, position, sample, if (index == 0) provider else provider to index) { biome, target -> provider.getBlockTint(state, biome, target, index) }
        }
    }

    override fun getCustomColor(chunk: Chunk, position: BlockPosition, sampler: (Biome) -> RGBColor?): RGBColor? {
        val biome = chunk.world.biomes.accessor[chunk, position.inChunkPosition] ?: return null
        return sampler(biome)
    }

    private companion object {
        val FLUID = Any()
    }
}
