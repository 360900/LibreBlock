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

package org.libreblock.data.registries.blocks.types.pixlyzer.snow

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.primitive.d
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.light.OpaqueProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.armor.materials.LeatherArmor
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.entity.MinecraftEntityTags.isIn

open class PowderSnowBlock(identifier: ResourceLocation = PowderSnowBlock.identifier, settings: BlockSettings) : Block(identifier, settings), EntityCollisionHandler, CollidableBlock, OutlinedBlock {
    override val lightProperties get() = OpaqueProperty
    override val outlineShape get() = AABB.BLOCK


    override fun onEntityCollision(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
        if (entity is LivingEntity && physics.positionInfo.state?.block !is PowderSnowBlock) {
            return
        }
        physics.inPowderSnow = true
        physics.slowMovement(state, SLOW)
    }

    override fun getCollisionShape(session: PlaySession, context: CollisionContext?, position: BlockPosition, state: BlockState): AABB? {
        if (context !is EntityCollisionContext) return null

        if (context.physics.fallDistance > 2.5f) return FALLING_SHAPE
        if (context.entity is FallingBlockEntity || (context.entity.canWalkOnPowderSnow() && context.isAbove(1.0, position) && !context.descending)) {
            return Shape.FULL
        }

        return null
    }

    fun isInside(entity: Entity, position: BlockPosition, state: BlockState, box: AABB): Boolean {
        val shape = getCollisionShape(entity.session, EntityCollisionContext.of(entity), position, state) ?: Shape.FULL
        return (shape + position).intersects(box)
    }

    companion object : BlockFactory<PowderSnowBlock> {
        override val identifier = minecraft("powder_snow")
        private val SLOW = Vec3d(0.9f.d, 1.5, 0.9f.d)
        private val FALLING_SHAPE = AABB(Vec3d(0.0, 0.0, 0.0), Vec3d(1.0, 0.9f.d, 1.0))
        private val TAG = minecraft("powder_snow_walkable_mobs")


        fun Entity.canWalkOnPowderSnow(): Boolean {
            if (this.isIn(TAG)) {
                return true
            }
            if (this !is LivingEntity) return false

            return this.equipment[EquipmentSlots.FEET]?.item is LeatherArmor.LeatherBoots
        }

        override fun build(registries: Registries, settings: BlockSettings) = PowderSnowBlock(settings = settings)
    }
}
