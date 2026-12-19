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

package org.libreblock.data.registries.blocks.shapes.collision.context

import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.entities.vehicle.minecart.MinecartPhysics

class EntityCollisionContext(
    val entity: Entity,
    val physics: EntityPhysics<*> = entity.physics,
    override val aabb: AABB,
    val descending: Boolean = entity.isSneaking,
) : CollisionContext {
    override val entityBottom: Double get() = physics.position.y
    private val minecartBlocked: Pair<BlockPosition?, BlockPosition?> by lazy {
        val cart = entity as? AbstractMinecart
        val minecart = physics as? MinecartPhysics
        if (cart?.experimental != true || minecart == null) return@lazy null to null
        val rail = minecart.railPosition() ?: return@lazy null to null
        (rail + Directions.DOWN) to minecart.ascendingNeighbour(rail)
    }
    val minecartBelow: BlockPosition? get() = minecartBlocked.first
    val minecartNeighbour: BlockPosition? get() = minecartBlocked.second
    fun isMinecartBlocked(position: BlockPosition) = position == minecartBelow || position == minecartNeighbour


    companion object {

        fun of(entity: Entity): EntityCollisionContext? {
            val physics = entity.physics
            val aabb = physics.aabb ?: return null

            return EntityCollisionContext(entity, physics, aabb)
        }
    }
}
