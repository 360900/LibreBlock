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

package org.libreblock.data.registries.blocks.types.climbing

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.light.TransparentProperty
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.PlacementCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.block.climbing.ClimbingItems
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

open class ScaffoldingBlock(identifier: ResourceLocation = ScaffoldingBlock.identifier, settings: BlockSettings) : Block(identifier, settings), ClimbingBlock, OutlinedBlock, CollidableBlock, BlockWithItem<ClimbingItems.ScaffoldingItem> {
    override val item: ClimbingItems.ScaffoldingItem = this::item.inject(ClimbingItems.ScaffoldingItem)

    override val flags get() = super.flags + BlockStateFlags.MINOR_VISUAL_IMPACT


    override fun canPushOut(entity: Entity) = false
    override val lightProperties get() = TransparentProperty

    override fun getOutlineShape(session: PlaySession, position: BlockPosition, state: BlockState): Shape? {
        if (session.player.items.inventory[EquipmentSlots.MAIN_HAND]?.item is ClimbingItems.ScaffoldingItem) {
            return Shape.FULL
        }
        return if (state.isBottom()) BOTTOM_OUTLINE else OUTLINE
    }

    override fun getCollisionShape(session: PlaySession, context: CollisionContext?, position: BlockPosition, state: BlockState): Shape? {
        if (context is PlacementCollisionContext) return null
        if (context == null || context.isAbove(1.0, position) && (context !is EntityCollisionContext || !context.descending)) {
            return OUTLINE
        }
        val distance = state[BlockProperties.DISTANCE]

        if (distance == 0 || !state.isBottom() || !context.isAbove(0.0, position)) {
            return null
        }
        return COLLISION
    }

    companion object : BlockFactory<ScaffoldingBlock> {
        override val identifier = minecraft("scaffolding")
        private val COLLISION = AABB(0.0, 0.0, 0.0, 1.0, 0.125, 1.0)
        private val OUTLINE = AABBList(
            AABB(0.0, 0.875, 0.0, 1.0, 1.0, 1.0),      // top
            AABB(0.0, 0.0, 0.0, 0.125, 0.875, 0.125),
            AABB(0.875, 0.0, 0.0, 1.0, 0.875, 0.125),
            AABB(0.0, 0.0, 0.875, 0.125, 0.875, 1.0),
            AABB(0.875, 0.0, 0.875, 1.0, 0.875, 1.0),
        )
        private val BOTTOM_OUTLINE = AABBList(
            AABB(0.0, 0.875, 0.0, 1.0, 1.0, 1.0),       // top
            AABB(0.0, 0.0, 0.0, 1.0, 0.125, 1.0),       // bottom
            AABB(0.0, 0.125, 0.0, 0.125, 0.875, 0.125),
            AABB(0.875, 0.125, 0.0, 1.0, 0.875, 0.125),
            AABB(0.0, 0.125, 0.875, 0.125, 0.875, 1.0),
            AABB(0.875, 0.125, 0.875, 1.0, 0.875, 1.0),
        )


        private fun BlockState.isBottom(): Boolean {
            return this[BlockProperties.SCAFFOLDING_BOTTOM]
        }

        override fun build(registries: Registries, settings: BlockSettings) = ScaffoldingBlock(settings = settings)
    }
}
