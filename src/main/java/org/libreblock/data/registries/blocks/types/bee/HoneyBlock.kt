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

package org.libreblock.data.registries.blocks.types.bee

import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.light.CustomLightProperties
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.audio.LandingSounds
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.PhysicsConstants
import org.libreblock.physics.entities.EntityPhysics
import kotlin.math.abs

open class HoneyBlock(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : Block(identifier, settings), EntityCollisionHandler, CollidableBlock, BeeBlock, OutlinedBlock, BlockWithItem<Item> {
    override val item: Item = this::item.inject(identifier)

    override val lightProperties get() = LIGHT_PROPERTIES
    override val collisionShape get() = SHAPE
    override val outlineShape get() = AABB.BLOCK

    private fun EntityPhysics<*>.previousVertical() = if (deferInsideBlocks) velocity.y / 0.98 + PhysicsConstants.GRAVITY else velocity.y

    private fun isSliding(position: BlockPosition, physics: EntityPhysics<*>): Boolean {
        if (physics.onGround) {
            return false
        }
        if (physics.position.y > position.y + MAX_Y - 1.0E-7) {
            return false
        }
        if (physics.previousVertical() >= -PhysicsConstants.GRAVITY) {
            return false
        }
        val x = abs(position.x + 0.5 - physics.position.x) + 1.0E-7
        val z = abs(position.z + 0.5 - physics.position.z) + 1.0E-7

        val width = MAX_Y - 0.5 + physics.entity.dimensions.x / 2.0
        return x > width || z > width
    }

    private fun slide(physics: EntityPhysics<*>) {
        val previous = physics.previousVertical()
        val speed = if (previous < -0.13) (-SLIDE_GRAVITY) / previous else 1.0
        physics.velocity.x *= speed
        physics.velocity.y = if (physics.deferInsideBlocks) (-SLIDE_GRAVITY - PhysicsConstants.GRAVITY) * 0.98 else -SLIDE_GRAVITY
        physics.velocity.z *= speed
        physics.fallDistance = 0.0f
    }

    override fun onEntityCollision(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
        if (!isSliding(position, physics)) {
            return
        }

        slide(physics)
        if (entity !is LivingEntity && entity !is AbstractMinecart && entity !is PrimedTNT && entity !is Boat) return
        if (entity.session.world.random.nextInt(SLIDE_CHANCE) != 0) return
        if (entity is LocalPlayerEntity) {
            if (!entity.isSilent) entity.localSound(LandingSounds.SLIDE, physics.position, 1.0f, 1.0f, SoundCategories.PLAYER)
        } else {
            entity.session.world.soundSeeds.nextLong()
        }
    }

    companion object : BlockFactory<HoneyBlock> {
        override val identifier = minecraft("honey_block")
        private val SHAPE = AABB(0.0625, 0.0, 0.0625, 0.9375, 0.9375, 0.9375)
        private val LIGHT_PROPERTIES = CustomLightProperties(true, false, true)
        const val MAX_Y = 0.9375
        const val SLIDE_GRAVITY = 0.05
        const val SLIDE_CHANCE = 5

        override fun build(registries: Registries, settings: BlockSettings) = HoneyBlock(settings = settings)
    }
}

