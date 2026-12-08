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

package org.libreblock.data.registries.blocks.types.building

import org.libreblock.data.registries.blocks.light.TransparentProperty
import org.libreblock.data.registries.blocks.properties.primitives.BooleanProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.fluid.water.WaterloggableBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.tool.axe.AxeRequirement
import org.libreblock.data.registries.item.items.tool.pickaxe.PickaxeRequirement
import org.libreblock.data.registries.item.items.tool.properties.requirement.HandBreakable
import org.libreblock.gui.rendering.models.loader.legacy.ModelChooser

abstract class FenceBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), BlockWithItem<Item>, ModelChooser, OutlinedBlock, CollidableBlock, WaterloggableBlock {
    override val item: Item = this::item.inject(identifier)
    override val hardness get() = 2.0f

    override val lightProperties get() = TransparentProperty


    abstract class Wooden(identifier: ResourceLocation, settings: BlockSettings) : FenceBlock(identifier, settings), HandBreakable, AxeRequirement {
        override val hardness get() = 2.0f
    }

    abstract class Stone(identifier: ResourceLocation, settings: BlockSettings) : FenceBlock(identifier, settings), PickaxeRequirement {
        override val hardness get() = 1.5f
    }


    companion object {
        val NORTH = BooleanProperty("north")
        val SOUTH = BooleanProperty("south")
        val WEST = BooleanProperty("west")
        val EAST = BooleanProperty("east")
    }
}
