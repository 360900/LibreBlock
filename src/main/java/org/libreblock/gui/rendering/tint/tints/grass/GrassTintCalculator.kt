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

package org.libreblock.gui.rendering.tint.tints.grass

import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet.Companion.plus
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.building.dirt.GrassBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.tint.TintProviderFlags
import org.libreblock.gui.rendering.tint.tints.ColorMapTint

class GrassTintCalculator : ColorMapTint(FILE, FALLBACK_ARGB) {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>() + TintProviderFlags.BIOME

    fun standaloneColor(): RGBColor = (lookup(0.5, 1.0) and 0xFFFFFF).rgb()

    fun getColor(downfallIndex: Int, temperatureIndex: Int): RGBColor {
        val pixels = pixels ?: return (FALLBACK_ARGB and 0xFFFFFF).rgb()
        val index = (downfallIndex shl 8) or temperatureIndex
        if (index !in pixels.indices) return (FALLBACK_ARGB and 0xFFFFFF).rgb()
        return (pixels[index] and 0xFFFFFF).rgb()
    }

    fun getBlockColorArgb(biome: Biome?, x: Int, z: Int): Int {
        if (biome == null) return lookup(0.5, 1.0)

        val base = biome.grassColor?.rgb ?: lookupClamped(biome.temperature, biome.downfall)
        return biome.grassModifier.modifyColor(base, x, z)
    }

    fun getBlockColor(biome: Biome?, x: Int = 0, z: Int = 0): RGBColor {
        return (getBlockColorArgb(biome, x, z) and 0xFFFFFF).rgb()
    }

    override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int): RGBColor {
        return getBlockColor(biome, position.x, position.z)
    }

    override fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition): RGBColor {
        if (state.block is GrassBlock || state.block.identifier == MinecraftBlocks.GRASS_BLOCK) { // dirt particles
            return Colors.WHITE_RGB
        }
        return getBlockColor(biome, position.x, position.z)
    }

    override fun getItemTint(stack: ItemStack, tintIndex: Int): RGBColor = standaloneColor()

    override fun getStandaloneBlockTint(state: BlockState, tintIndex: Int): RGBColor = standaloneColor()

    companion object {
        val FILE = minecraft("colormap/grass").texture()
        const val FALLBACK_ARGB = 0xFFFF00FF.toInt() // -65281
    }
}
