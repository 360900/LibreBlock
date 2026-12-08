/*
 * OpenBlock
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

package org.openblock.gui.rendering.tint.tints.grass

import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet.Companion.plus
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.registries.biomes.Biome
import org.openblock.data.registries.biomes.GrassColorModifiers
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.registries.blocks.types.building.dirt.GrassBlock
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.text.formatting.color.Colors
import org.openblock.data.text.formatting.color.RGBColor
import org.openblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.openblock.data.world.positions.BlockPosition
import org.openblock.gui.rendering.textures.TextureUtil.texture
import org.openblock.gui.rendering.tint.TintProviderFlags
import org.openblock.gui.rendering.tint.tints.ColorMapTint

class GrassTintCalculator : ColorMapTint(FILE) {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>() + TintProviderFlags.BIOME

    fun getColor(downfallIndex: Int, temperatureIndex: Int): RGBColor {
        val map = map ?: return FALLBACK

        val color = map[downfallIndex shl 8 or temperatureIndex]
        if (color == Colors.WHITE_RGB) return 0x48B518.rgb()

        return color
    }

    fun getBlockColor(biome: Biome?): RGBColor {
        if (biome == null) return getColor(127, 255)

        val color = getColor(biome.downfallIndex, biome.temperatureIndex)

        return when (biome.grassModifier) {
            null -> color
            GrassColorModifiers.SWAMP -> 0x6A7039.rgb() // ToDo: Biome noise is applied here
            GrassColorModifiers.DARK_FOREST -> ((color.rgb and 0xFEFEFE) + 0x28340A shr 1).rgb()
        }
    }

    override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int): RGBColor {
        return getBlockColor(biome)
    }

    override fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition): RGBColor {
        if (state.block is GrassBlock) { // dirt particles
            return Colors.WHITE_RGB
        }
        return getBlockColor(biome)
    }

    override fun getItemTint(stack: ItemStack, tintIndex: Int): RGBColor {
        return getColor(173, 50) // TODO: plains, verify
    }

    companion object {
        val FILE = minecraft("colormap/grass").texture()
        private val FALLBACK = 0xFF00FF.rgb() // ToDo: Is this correct? Was used in my old implementation
    }
}
