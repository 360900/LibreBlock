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

package org.libreblock.data.registries.blocks.types.properties.shape.collision

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.FixedCollision
import org.libreblock.data.registries.blocks.shapes.Rule
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.via.ViaTranslation

interface CollidableBlock {

    val collisionShape: Shape? get() = null

    @Suppress("DEPRECATION")
    fun getCollisionShape(state: BlockState): Shape? = collisionShape ?: state.collisionShape
    fun getCollisionShape(session: PlaySession, context: CollisionContext?, position: BlockPosition, state: BlockState): Shape? {
        val block = this as? Block ?: return getCollisionShape(state)
        if (block.identifier in OLD_ANVILS && ViaTranslation.older(session.connection, ProtocolVersion.v1_9)) return Shape.FULL
        val fixed = state.fixedCollision
        if (fixed !== FixedCollision.NONE) return if ((context as? EntityCollisionContext)?.isMinecartBlocked(position) == true) null else fixed.shape
        val shape = BlockShapes[block.identifier] ?: return getCollisionShape(state)
        val base = context?.let { ShapeContext.of(it) } ?: ShapeContext.EMPTY
        val live = when (shape.rule) {
            Rule.SHULKER, Rule.MOVING_PISTON -> base.with(session.world.getBlockEntityOrNull(position), (context as? EntityCollisionContext)?.physics?.pistonDirection?.name?.lowercase())
            else -> base
        }
        return shape.collision(state.shapeProperties(), position, live)
    }
    /** A moving piston's collision comes from its block entity and the direction of the piston move in progress (block/shapes R5). */
    fun getCollisionShape(session: PlaySession, context: CollisionContext?, position: BlockPosition, state: BlockState, entity: BlockEntity?): Shape? {
        if (entity is PistonBlockEntity && this is Block) return BlockShapes[identifier]?.collision(state.shapeProperties(), position, BlockSurvival.context(entity, (context as? EntityCollisionContext)?.physics?.pistonDirection))
        return getCollisionShape(session, context, position, state)
    }

    companion object {
        private val OLD_ANVILS = setOf(MinecraftBlocks.ANVIL, MinecraftBlocks.CHIPPED_ANVIL, MinecraftBlocks.DAMAGED_ANVIL)
    }
}
