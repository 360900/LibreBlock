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

package org.openblock.gui.rendering.tint.tints

import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.registries.biomes.Biome
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.text.formatting.color.RGBColor
import org.openblock.data.world.positions.BlockPosition
import org.openblock.gui.rendering.tint.TintProvider
import org.openblock.gui.rendering.tint.TintProviderFlags

class StaticTintProvider(
    val block: RGBColor,
    val item: RGBColor = block,
    val particle: RGBColor = block,
) : TintProvider {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>()

    override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int) = this.block

    override fun getItemTint(stack: ItemStack, tintIndex: Int) = this.item

    override fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition) = this.particle
}
