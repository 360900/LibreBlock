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

package org.libreblock.data.registries.blocks.types.entity.storage

import org.libreblock.data.direction.DirectionUtil.rotateY
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.container.storage.StorageBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape

interface DoubleChestBlock<T : StorageBlockEntity> : ChestBlock<T> {


    override val collisionShape: Shape? get() = null
    override val outlineShape: Shape? get() = null

    private fun getShape(state: BlockState): Shape {
        val type = state.properties[BlockProperties.CHEST_TYPE] ?: return ChestBlock.SINGLE
        if (type == ChestTypes.SINGLE) return ChestBlock.SINGLE
        var facing = state.getFacing()

        facing = facing.rotateY(if (type == ChestTypes.LEFT) 1 else -1)
        // TODO: legacy: check if neighbour block is chest

        return SHAPES[facing.ordinal - Directions.SIDE_OFFSET]
    }

    override fun getCollisionShape(state: BlockState) = getShape(state)
    override fun getOutlineShape(state: BlockState) = getShape(state)

    companion object {
        val SHAPES = arrayOf(
            AABB(0.0625, 0.0, 0.0, 0.9375, 0.875, 0.9375),
            AABB(0.0625, 0.0, 0.0625, 0.9375, 0.875, 1.0),
            AABB(0.0, 0.0, 0.0625, 0.9375, 0.875, 0.9375),
            AABB(0.0625, 0.0, 0.0625, 1.0, 0.875, 0.9375),
        )
    }
}
