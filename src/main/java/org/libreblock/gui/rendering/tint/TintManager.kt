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

package org.libreblock.gui.rendering.tint

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.assets.AssetsManager
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.pixlyzer.PixLyzerItem
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.tint.sampler.TintSampler
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.FoliageTintCalculator

class TintManager(val context: RenderContext) {
    private val environment get() = context.environment
    private val profile get() = environment.profiles.rendering.biome
    val grass = GrassTintCalculator()
    val foliage = FoliageTintCalculator()


    fun init(assetsManager: AssetsManager) {
        grass.init(assetsManager)
        foliage.init(assetsManager)

        val session = context.requireSession()
        if (session != null) {
            for (block in session.registries.block) {
                if (block !is TintedBlock) continue
                block.initTint(this)
            }
            for (item in session.registries.item) {
                if (item !is TintedBlock) continue
                item.initTint(this)
            }
        }

        DefaultTints.init(this)
    }

    fun createSampler(): TintSampler {
        val blending = profile.blending.enabled
        val algorithm = profile.blending.algorithm
        val radius = profile.blending.radius

        return TintSampler.of(blending, algorithm, radius)
    }

    fun getBlockTint(state: BlockState, position: BlockPosition, biome: Biome?, result: RGBArray, provider: TintProvider) {
        for (tintIndex in 0 until provider.count) {
            result[tintIndex] = provider.getBlockTint(state, biome, position, tintIndex)
        }
    }

    fun getBlockTint(state: BlockState, position: BlockPosition, biome: Biome?, cache: RGBArray?): RGBArray? {
        if (BlockStateFlags.TINTED !in state.flags) return null
        val provider = state.block.unsafeCast<TintedBlock>().tintProvider ?: return null

        val size = provider.count
        val tints = if (cache != null && cache.size >= size) cache else RGBArray(size)

        getBlockTint(state, position, biome, tints, provider)

        return tints
    }


    fun getParticleTint(state: BlockState, position: BlockPosition): RGBColor {
        if (BlockStateFlags.TINTED !in state.flags || state.block !is TintedBlock) return Colors.WHITE_RGB
        val provider = state.block.tintProvider ?: return Colors.WHITE_RGB

        // TODO: cache chunk of particle
        val biome = if (TintProviderFlags.BIOME in provider.flags) context.requireSession().world.biomes[position] else null
        return provider.getParticleTint(state, biome, position)
    }

    fun getFluidTint(chunk: Chunk, fluid: Fluid, position: BlockPosition): RGBColor {
        val provider = fluid.model?.tint ?: return Colors.WHITE_RGB
        val biome = chunk.world.biomes.accessor[chunk, position.inChunkPosition]
        return provider.getFluidTint(biome, position)
    }

    private fun Item.getTintProvider(): TintProvider? {
        if (this is TintedBlock && tintProvider != null) return tintProvider
        if (this::class.java == Item::class.java && this !is PixLyzerItem) return null
        // TODO: dirty hack: get block
        val block = context.requireSession().registries.block[identifier] ?: return null
        if (block !is TintedBlock) return null
        return block.tintProvider
    }

    fun getItemTint(stack: ItemStack): RGBArray? {
        val tintProvider = stack.item.getTintProvider() ?: return null
        val tints = RGBArray(tintProvider.count)

        for (tintIndex in tints.array.indices) {
            tints[tintIndex] = tintProvider.getItemTint(stack, tintIndex)
        }

        return tints
    }

    companion object {
        const val NO_TINT = -1

        fun getJsonColor(color: Int): RGBColor? {
            if (color == 0) {
                return null
            }
            return color.rgb()
        }

        fun Any?.jsonTint(): RGBColor? {
            val value = this ?: return null
            val rgb = when (value) {
                is Number -> value.toInt()
                is String -> value.removePrefix("#").toIntOrNull(16) ?: return null
                else -> value.toString().toIntOrNull() ?: return null
            }
            return getJsonColor(rgb)
        }
    }
}
