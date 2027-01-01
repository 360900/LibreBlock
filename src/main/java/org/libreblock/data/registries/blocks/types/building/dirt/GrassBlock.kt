/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.blocks.types.building.dirt

import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.types.properties.FullBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintedBlock

open class GrassBlock(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : SnowyBlock(identifier, settings), FullBlock, BlockWithItem<Item>, TintedBlock {
    override var item: Item = this::item.inject(identifier)
        protected set
    override var tintProvider: TintProvider? = null
        protected set

    override fun initTint(manager: TintManager) {
        tintProvider = manager.grass
    }


    companion object : BlockFactory<GrassBlock> {
        override val identifier = minecraft("grass_block")

        override fun build(registries: Registries, settings: BlockSettings) = GrassBlock(settings = settings)
    }
}
