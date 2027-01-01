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

package org.libreblock.data.registries.blocks.types.fluid.water

import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.entities.entities.projectile.Projectile
import org.libreblock.data.entities.entities.projectile.ThrownEnderPearl
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidFilled
import org.libreblock.data.registries.blocks.types.properties.LightedBlock
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.gui.rendering.tint.tints.fluid.WaterParticleTintProvider
import org.libreblock.physics.entities.EntityPhysics
import java.util.*

class BubbleColumnBlock(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : Block(identifier, settings), EntityCollisionHandler, FluidFilled, LightedBlock, TintedBlock {
    override val tintProvider get() = WaterParticleTintProvider
    override var fluid: WaterFluid = this::fluid.inject(WaterFluid)
        private set

    override val lightProperties get() = FluidBlock.LIGHT_PROPERTIES


    override fun onEntityCollision(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
        if (entity is LocalPlayerEntity && entity.abilities.flying) return
        val above = position + Directions.UP
        val up = entity.session.world[above]
        val drag = state.hasDrag()
        if (entity is org.libreblock.data.entities.entities.vehicle.boat.Boat) {
            if (isAboveEmpty(entity, position, up)) return entity.physics().onAboveBubbleColumn(drag)
            if (entity.isSimulated) onCollision(physics, drag, clamp = true)
            return
        }
        if (!entity.isSimulated || entity is AbstractArrow && entity.inGround) return
        val aboveEmpty = isAboveEmpty(entity, above, up)
        val clamp = entity !is Projectile || entity is ThrownEnderPearl
        if (aboveEmpty) {
            surfaceCollision(physics, drag, clamp)
        } else {
            onCollision(physics, drag, clamp)
        }
    }

    private fun isAboveEmpty(entity: Entity, query: BlockPosition, up: BlockState?): Boolean {
        if (up == null) return true
        if (BlockStateFlags.FLUID in up.flags) return false
        val block = up.block
        if (BlockStateFlags.COLLISIONS !in up.flags || block !is org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock) return true
        val ctx = org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext(entity, entity.physics, entity.physics.aabb ?: AABB(0.0, 0.0, 0.0, 0.0, 0.0, 0.0))
        if (ctx.isMinecartBlocked(query)) return true
        val shape = if (BlockStateFlags.FULL_COLLISION in up.flags) org.libreblock.data.registries.shapes.shape.Shape.FULL else block.getCollisionShape(entity.session, ctx, query, up, entity.session.world.getBlockEntityOrNull(query))
        return shape == null
    }

    private fun onCollision(physics: EntityPhysics<*>, drag: Boolean, clamp: Boolean) {
        val velocity = physics.velocity
        val y = if (drag) velocity.y - 0.03 else velocity.y + 0.06
        physics.velocity.y = if (!clamp) y else if (drag) maxOf(-0.3, y) else minOf(0.7, y)
        physics.fallDistance = 0.0f
    }

    private fun surfaceCollision(physics: EntityPhysics<*>, drag: Boolean, clamp: Boolean) {
        val velocity = physics.velocity
        val y = if (drag) velocity.y - 0.03 else velocity.y + 0.1
        physics.velocity.y = if (!clamp) y else if (drag) maxOf(-0.9, y) else minOf(1.8, y)
    }


    companion object : BlockFactory<BubbleColumnBlock> {
        override val identifier = minecraft("bubble_column")

        override fun build(registries: Registries, settings: BlockSettings) = BubbleColumnBlock(settings = settings)


        fun BlockState.hasDrag(): Boolean {
            return this[BlockProperties.BUBBLE_COLUMN_DRAG]
        }
    }
}
