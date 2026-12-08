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

package org.libreblock.data.registries.blocks.types.pixlyzer

import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.factory.PixLyzerBlockFactory
import org.libreblock.data.registries.blocks.handler.entity.Climbable
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics

open class TrapdoorBlock(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : PixLyzerBlock(identifier, registries, data), Climbable {

    override fun canClimb(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState): Boolean {
        val below = entity.session.world[position + Directions.DOWN] ?: return false
        if (below.block !is LadderBlock) {
            return false
        }
        if (!state.get<Boolean>(BlockProperties.DOOR_OPEN)) {
            return false
        }
        if (state.getFacing() != below.getFacing()) {
            return false
        }

        return true
    }

    companion object : PixLyzerBlockFactory<TrapdoorBlock> {

        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): TrapdoorBlock {
            return TrapdoorBlock(identifier, registries, data)
        }
    }
}
