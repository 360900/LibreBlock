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

package org.libreblock.gui.rendering.tint.tints.plants

import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet.Companion.plus
import de.bixilon.kutil.math.simple.FloatMath.clamp
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.tint.TintProviderFlags
import org.libreblock.gui.rendering.tint.tints.ColorMapTint

class FoliageTintCalculator : ColorMapTint(FILE) {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>() + TintProviderFlags.BIOME

    fun getBlockColor(biome: Biome?, y: Int): RGBColor {
        if (biome == null) return FALLBACK_COLOR
        val map = this.map ?: return FALLBACK_COLOR

        // ToDo: Override
        val temperature = modifyTemperature(biome.temperature, y)
        return map[biome.downfallIndex shl 8 or temperature]
    }

    override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int): RGBColor {
        return getBlockColor(biome, position.y)
    }

    override fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition): RGBColor {
        return getBlockColor(biome, position.y)
    }

    override fun getItemTint(stack: ItemStack, tintIndex: Int): RGBColor {
        return FALLBACK_COLOR
    }

    companion object {
        private val FILE = minecraft("colormap/foliage").texture()
        private val FALLBACK_COLOR = 0x48B518.rgb()

        // not sure if that is accurate or relevant
        private const val SEA_LEVEL = 62
        private const val SEA_LEVEL_MODIFIER = 0.00166667f


        fun modifyTemperature(temperature: Float, height: Int): Int {
            val modifier = maxOf(1, height - SEA_LEVEL) * SEA_LEVEL_MODIFIER
            val modified = (temperature + modifier).clamp(0.0f, 1.0f)

            return getIndex(modified)
        }
    }
}
