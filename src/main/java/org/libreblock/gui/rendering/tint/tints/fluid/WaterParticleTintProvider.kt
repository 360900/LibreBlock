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

package org.libreblock.gui.rendering.tint.tints.fluid

import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet.Companion.plus
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintProviderFlags

/** Block tint provider for `water` and `bubble_column`: untinted for block models, biome water color for terrain particles and fluid faces. */
object WaterParticleTintProvider : TintProvider {
    override val flags get() = IntInlineEnumSet<TintProviderFlags>() + TintProviderFlags.BIOME

    override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int): RGBColor = Colors.WHITE_RGB

    override fun getStandaloneBlockTint(state: BlockState, tintIndex: Int): RGBColor = Colors.WHITE_RGB

    override fun getParticleTint(state: BlockState, biome: Biome?, position: BlockPosition): RGBColor {
        return biome?.waterColor ?: Colors.WHITE_RGB
    }

    override fun getFluidTint(biome: Biome?, position: BlockPosition): RGBColor {
        return biome?.waterColor ?: Colors.WHITE_RGB
    }
}
