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
package org.libreblock.gui.rendering.tint

import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition

interface TintProvider {
    val flags: IntInlineEnumSet<TintProviderFlags>
    val count get() = 1

    fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int): RGBColor = Colors.WHITE_RGB

    fun getStandaloneBlockTint(state: BlockState, tintIndex: Int): RGBColor = getBlockTint(state, null, BlockPosition.EMPTY, tintIndex)

    fun samplePosition(state: BlockState, position: BlockPosition): BlockPosition = position

    fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition): RGBColor {
        return getBlockTint(state, biome, position, 0)
    }

    fun getItemTint(stack: ItemStack, tintIndex: Int): RGBColor = Colors.WHITE_RGB

    fun getFluidTint(biome: Biome?, position: BlockPosition): RGBColor = Colors.WHITE_RGB
}
