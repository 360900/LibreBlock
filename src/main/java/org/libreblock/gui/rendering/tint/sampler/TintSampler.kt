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

package org.libreblock.gui.rendering.tint.sampler

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Unreachable
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintProviderFlags
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.gui.rendering.tint.sampler.gaussian.GaussianTintSampler
import org.libreblock.gui.rendering.tint.sampler.simple.SimpleTintSampler

interface TintSampler {

    fun getFluidTint(chunk: Chunk, position: BlockPosition, provider: TintProvider): RGBColor

    fun getFluidTint(chunk: Chunk, fluid: Fluid, position: BlockPosition): RGBColor {
        val provider = fluid.model?.tint ?: return Colors.WHITE_RGB
        if (TintProviderFlags.BIOME in provider.flags) {
            return getFluidTint(chunk, position, provider)
        }
        return SingleTintSampler.getFluidTint(chunk, position, provider)
    }

    fun getBlockTint(chunk: Chunk, state: BlockState, position: BlockPosition, result: RGBArray, provider: TintProvider)


    fun getBlockTint(chunk: Chunk, state: BlockState, position: BlockPosition, cache: RGBArray?): RGBArray? {
        if (BlockStateFlags.TINTED !in state.flags) return null
        val provider = state.block.unsafeCast<TintedBlock>().tintProvider ?: return null

        val size = provider.count
        val tints = if (cache != null && cache.size >= size) cache else RGBArray(size)

        if (TintProviderFlags.BIOME in provider.flags) {
            getBlockTint(chunk, state, position, tints, provider)
        } else {
            SingleTintSampler.getBlockTint(chunk, state, position, tints, provider)
        }

        return tints
    }

    fun getCustomColor(chunk: Chunk, position: BlockPosition, sampler: (Biome) -> RGBColor?): RGBColor?


    companion object {

        // TODO: Optimize the special case of VoronoiBiomeAccessor (we know what points are next and then can use sample those instead of the naive gaussian sampler)
        fun of(enabled: Boolean, algorithm: SamplingAlgorithms, radius: Int) = when {
            !enabled || radius <= 0 -> SingleTintSampler
            algorithm == SamplingAlgorithms.SIMPLE -> SimpleTintSampler(radius)
            algorithm == SamplingAlgorithms.GAUSSIAN -> GaussianTintSampler(radius)
            else -> Unreachable()
        }
    }
}
