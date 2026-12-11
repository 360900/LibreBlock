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
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.properties.size.DoubleSizeBlock
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintProviderFlags

class TallGrassTintCalculator(val grassTintCalculator: GrassTintCalculator) : TintProvider {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>() + TintProviderFlags.BIOME

    override fun samplePosition(state: BlockState, position: BlockPosition): BlockPosition {
        return if (state.properties[DoubleSizeBlock.HALF] == Halves.UPPER) position + BlockPosition(0, -1, 0) else position
    }

    override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int): RGBColor {
        return grassTintCalculator.getBlockColor(biome, position.x, position.z)
    }

    override fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition): RGBColor {
        return grassTintCalculator.getBlockColor(biome, position.x, position.z)
    }

    override fun getItemTint(stack: ItemStack, tintIndex: Int): RGBColor = grassTintCalculator.standaloneColor()

    override fun getStandaloneBlockTint(state: BlockState, tintIndex: Int): RGBColor = grassTintCalculator.standaloneColor()
}
