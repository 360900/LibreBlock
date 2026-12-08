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

import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.light.TransparentProperty
import org.libreblock.data.registries.blocks.properties.list.MapPropertyList
import org.libreblock.data.registries.blocks.properties.primitives.BooleanProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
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
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.NeighbourBlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.models.loader.legacy.ModelChooser
import org.libreblock.protocol.versions.Version

abstract class FenceBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), BlockWithItem<Item>, ModelChooser, OutlinedBlock, CollidableBlock, WaterloggableBlock {
    override val item: Item = this::item.inject(identifier)
    override val hardness get() = 2.0f

    override val lightProperties get() = TransparentProperty


    override fun registerProperties(version: Version, list: MapPropertyList) {
        super<Block>.registerProperties(version, list)
    }

    private class FenceRenderer(
        val none: BlockRender?,
        val sides: Array<BlockRender?>,
    ) : NeighbourBlockRender {
        override val default: BlockRender? get() = none

        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
            val neighbours = props.neighbours

            var rendered = false

            none?.render(props, position, state, entity, tints)?.takeIf { it }?.let { rendered = true }

            for (direction in Directions.SIDES) {
                // TODO: Only fence blocks?
                if (neighbours[direction.ordinal]?.block !is FenceBlock) continue

                sides[direction.ordinal - Directions.SIDE_OFFSET]?.render(props, position, state, entity, tints)?.takeIf { it }?.let { rendered = true }
            }

            return rendered
        }
    }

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
