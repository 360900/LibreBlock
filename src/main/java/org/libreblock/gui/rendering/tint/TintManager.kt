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
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.assets.AssetsManager
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.pixlyzer.PixLyzerItem
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.chunk.ChunkDataUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkUnloadUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.tint.item.ItemTintContext
import org.libreblock.gui.rendering.tint.item.ItemTintSource
import org.libreblock.gui.rendering.tint.sampler.BiomeTintCache
import org.libreblock.gui.rendering.tint.sampler.TintSampler
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.DryFoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.FoliageTintCalculator
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen

class TintManager(val context: RenderContext) {
    private val environment get() = context.environment
    private val profile get() = environment.profiles.rendering.biome
    val grass = GrassTintCalculator()
    val foliage = FoliageTintCalculator()
    val dryFoliage = DryFoliageTintCalculator()
    val cache = BiomeTintCache()
    private val itemTints: MutableMap<ResourceLocation, List<ItemTintSource>> = HashMap()

    fun registerItemTints(item: ResourceLocation, sources: List<ItemTintSource>) {
        itemTints[item] = sources
    }


    fun init(assetsManager: AssetsManager) {
        grass.init(assetsManager)
        foliage.init(assetsManager)
        dryFoliage.init(assetsManager)
        cache.invalidate()
        profile.blending::radius.observe(this) { cache.invalidate() }
        profile.blending::enabled.observe(this) { cache.invalidate() }
        context.events.listen<WorldUpdateEvent> {
            val chunk = when (val update = it.update) {
                is ChunkDataUpdate -> update.chunk
                is ChunkUnloadUpdate -> update.chunk
                else -> return@listen
            }
            cache.invalidate(chunk.position.x, chunk.position.z)
        }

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

        return TintSampler.of(blending, algorithm, radius, cache)
    }

    fun getStandaloneBlockTint(state: BlockState): RGBArray? {
        if (BlockStateFlags.TINTED !in state.flags) return null
        val provider = state.block.unsafeCast<TintedBlock>().tintProvider ?: return null
        return RGBArray(provider.count) { provider.getStandaloneBlockTint(state, it) }
    }

    /** Moving-block tint path (falling blocks, moving pistons): single-biome color without blending, white when biome is null. */
    fun getMovingBlockTint(state: BlockState, position: BlockPosition, biome: Biome?): RGBArray? {
        if (BlockStateFlags.TINTED !in state.flags) return null
        val provider = state.block.unsafeCast<TintedBlock>().tintProvider ?: return null
        val samplePos = provider.samplePosition(state, position)
        return RGBArray(provider.count) { tintIndex ->
            if (TintProviderFlags.BIOME in provider.flags && biome == null) Colors.WHITE_RGB
            else provider.getBlockTint(state, biome, samplePos, tintIndex)
        }
    }


    fun getParticleTint(state: BlockState, position: BlockPosition): RGBColor {
        if (BlockStateFlags.TINTED !in state.flags || state.block !is TintedBlock) return Colors.WHITE_RGB
        val provider = state.block.tintProvider ?: return Colors.WHITE_RGB

        val samplePos = provider.samplePosition(state, position)
        if (TintProviderFlags.BIOME !in provider.flags) {
            return provider.getParticleTint(state, null, samplePos)
        }
        val session = context.requireSession()
        val radius = if (profile.blending.enabled) profile.blending.radius.coerceIn(0, 7) else 0
        if (radius == 0) {
            val biome = session.world.biomes[samplePos]
            return provider.getParticleTint(state, biome, samplePos)
        }
        val argb = BiomeTintCache.blend(radius, samplePos.x, samplePos.y, samplePos.z) { bx, by, bz ->
            val pos = BlockPosition(bx, by, bz)
            val biome = session.world.biomes[pos]
            provider.getParticleTint(state, biome, pos).rgb
        }
        return (argb and 0xFFFFFF).rgb()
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

    fun getItemTint(stack: ItemStack, owner: LivingEntity? = null): RGBArray? {
        val sources = itemTints[stack.item.identifier]
        if (sources != null) {
            if (sources.isEmpty()) return null
            val tintContext = ItemTintContext(grass::lookup, ItemTintContext.teamColor(owner), ItemTintContext.effectColor(context.session))
            return RGBArray(sources.size) { (sources[it].evaluate(stack, tintContext) and 0xFFFFFF).rgb() }
        }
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
