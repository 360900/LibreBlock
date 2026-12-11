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

package org.libreblock.gui.rendering.tint.tints.plants

import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet.Companion.plus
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

class DryFoliageTintCalculator : ColorMapTint(FILE, FALLBACK_ARGB) {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>() + TintProviderFlags.BIOME

    fun getBlockColorArgb(biome: Biome?): Int {
        if (biome == null) return FALLBACK_ARGB
        biome.dryFoliageColor?.let { return (0xFF shl 24) or (it.rgb and 0xFFFFFF) }
        return lookupClamped(biome.temperature, biome.downfall)
    }

    fun getBlockColor(biome: Biome?): RGBColor = (getBlockColorArgb(biome) and 0xFFFFFF).rgb()

    override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int): RGBColor {
        return getBlockColor(biome)
    }

    override fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition): RGBColor {
        return getBlockColor(biome)
    }

    override fun getItemTint(stack: ItemStack, tintIndex: Int): RGBColor = FALLBACK_COLOR

    override fun getStandaloneBlockTint(state: BlockState, tintIndex: Int): RGBColor = FALLBACK_COLOR

    companion object {
        val FILE = minecraft("colormap/dry_foliage").texture()
        const val FALLBACK_ARGB = 0xFF5C3C32.toInt() // -10732494
        val FALLBACK_COLOR = 0x5C3C32.rgb()
    }
}
