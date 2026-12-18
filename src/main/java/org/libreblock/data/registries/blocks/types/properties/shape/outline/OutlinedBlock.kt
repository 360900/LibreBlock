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

package org.libreblock.data.registries.blocks.types.properties.shape.outline

import org.libreblock.camera.SessionCamera
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.properties.offset.OffsetBlock
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

interface OutlinedBlock {

    val outlineShape: Shape? get() = null

    @Suppress("DEPRECATION")
    fun getOutlineShape(state: BlockState): Shape? = outlineShape ?: state.outlineShape
    fun getOutlineShape(session: PlaySession, position: BlockPosition, state: BlockState): Shape? {
        val block = this as? Block ?: return getOutlineShape(state)
        return BlockShapes[block.identifier]?.outline(state.shapeProperties(), position, context(session), offset = true) ?: getOutlineShape(state)
    }
    fun getOutlineShape(session: PlaySession, position: BlockPosition, state: BlockState, entity: BlockEntity) = getOutlineShape(session, position, state)

    companion object {

        /** The camera entity's context of the cursor outline. */
        private fun context(session: PlaySession): ShapeContext {
            val entity = camera(session) ?: return ShapeContext.EMPTY
            return ShapeContext(item = held(entity)?.item?.identifier, entityBottom = entity.physics.aabb?.min?.y ?: ShapeContext.EMPTY_BOTTOM)
        }

        fun held(session: PlaySession) = camera(session)?.let { held(it) }

        private fun camera(session: PlaySession): Entity? {
            val camera: SessionCamera? = session.camera
            val entity: Entity? = camera?.entity
            val player: Entity? = session.player
            return entity ?: player
        }

        private fun held(entity: Entity): ItemStack? = when (entity) {
            is LocalPlayerEntity -> entity.items.inventory[EquipmentSlots.MAIN_HAND]
            is LivingEntity -> entity.equipment[EquipmentSlots.MAIN_HAND]
            else -> null
        }
    }
}

fun BlockState.resolveOutlineShape(session: PlaySession, position: BlockPosition, entity: BlockEntity?): Shape? {
    val block = block
    if (block is FluidBlock || BlockStateFlags.OUTLINE !in flags || block !is OutlinedBlock) return null
    val shape = when {
        BlockStateFlags.FULL_OUTLINE in flags -> AABB.BLOCK
        else -> entity?.let { block.getOutlineShape(session, position, this, it) }
            ?: block.getOutlineShape(session, position, this)
            ?: block.outlineShape
            ?: block.getOutlineShape(this)
    } ?: return null
    if (BlockShapes[block.identifier] == null && BlockStateFlags.OFFSET in flags && block is OffsetBlock) {
        return shape + block.getShapeOffset(position)
    }
    return shape
}
