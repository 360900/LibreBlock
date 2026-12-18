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

import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.types.pixlyzer.PixLyzerBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.pixlyzer.PixLyzerItem
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.gui.rendering.tint.tints.StaticTintProvider
import org.libreblock.gui.rendering.tint.tints.fluid.WaterTintProvider
import org.libreblock.gui.rendering.tint.tints.plants.PinkPetalsTintProvider
import org.libreblock.gui.rendering.tint.tints.plants.StemTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.SugarCaneTintCalculator
import org.libreblock.gui.rendering.tint.tints.redstone.RedstoneWireTintCalculator

@Deprecated("directly in integrated registries")
object DefaultTints {
    private val BUSH = minecraft("bush")
    private val PINK_PETALS = minecraft("pink_petals")
    private val WILDFLOWERS = minecraft("wildflowers")
    private val LEAF_LITTER = minecraft("leaf_litter")

    fun init(manager: TintManager) {
        manager.applyTo(setOf(MinecraftBlocks.POTTED_FERN, BUSH), manager.grass)
        manager.applyTo(setOf(PINK_PETALS, WILDFLOWERS), PinkPetalsTintProvider(manager.grass))
        manager.applyTo(setOf(MinecraftBlocks.VINE), manager.foliage)
        manager.applyTo(setOf(LEAF_LITTER), manager.dryFoliage)
        manager.applyTo(setOf(MinecraftBlocks.REDSTONE_WIRE), RedstoneWireTintCalculator)
        manager.applyTo(setOf(MinecraftBlocks.WATER_CAULDRON), WaterTintProvider)
        manager.applyTo(setOf(MinecraftBlocks.SUGAR_CANE), SugarCaneTintCalculator(manager.grass))
        manager.applyTo(setOf(MinecraftBlocks.ATTACHED_MELON_STEM, MinecraftBlocks.ATTACHED_PUMPKIN_STEM), StaticTintProvider(0xE0C71C.rgb()))
        manager.applyTo(setOf(MinecraftBlocks.MELON_STEM, MinecraftBlocks.PUMPKIN_STEM), StemTintCalculator)
        manager.applyTo(setOf(MinecraftBlocks.LILY_PAD), StaticTintProvider(block = 0x208030.rgb(), item = 0x71C35C.rgb()))
    }

    private fun TintManager.applyTo(names: Set<ResourceLocation>, provider: TintProvider) {
        val registries = context.sessionOrPreparing?.registries ?: return
        for (name in names) {
            when (val block = registries.block[name]) {
                is PixLyzerBlock -> block.tintProvider = provider
                null -> Unit
                else -> throw IllegalArgumentException("$name should set its tint itself!")
            }
            when (val item = registries.item[name]) {
                is PixLyzerItem -> item.tintProvider = provider
                null -> Unit
                else -> throw IllegalArgumentException("$name should set its tint itself!")
            }
        }
    }
}
