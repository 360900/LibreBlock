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
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintProviderFlags
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator

/** Tint provider for `pink_petals` and `wildflowers`: layer 0 is untinted white (including particles), layer 1 is biome grass. */
class PinkPetalsTintProvider(val grass: GrassTintCalculator) : TintProvider {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>() + TintProviderFlags.BIOME
    override val count get() = 2

    override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int): RGBColor {
        return if (tintIndex == 1) grass.getBlockColor(biome, position.x, position.z) else Colors.WHITE_RGB
    }

    override fun getStandaloneBlockTint(state: BlockState, tintIndex: Int): RGBColor {
        return if (tintIndex == 1) grass.standaloneColor() else Colors.WHITE_RGB
    }

    override fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition): RGBColor = Colors.WHITE_RGB

    override fun getItemTint(stack: ItemStack, tintIndex: Int): RGBColor {
        return if (tintIndex == 1) grass.standaloneColor() else Colors.WHITE_RGB
    }
}
