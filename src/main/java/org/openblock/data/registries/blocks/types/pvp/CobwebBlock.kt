/*
 * OpenBlock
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

package org.openblock.data.registries.blocks.types.pvp

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.primitive.d
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.entities.entities.Entity
import org.openblock.data.registries.blocks.factory.BlockFactory
import org.openblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.openblock.data.registries.blocks.settings.BlockSettings
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.registries.blocks.types.Block
import org.openblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.openblock.data.registries.blocks.types.properties.physics.CustomDiggingBlock
import org.openblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.item.items.Item
import org.openblock.data.registries.item.items.tool.properties.requirement.ToolRequirement
import org.openblock.data.registries.item.items.tool.shears.ShearsItem
import org.openblock.data.registries.item.items.tool.sword.SwordItem
import org.openblock.data.registries.registries.Registries
import org.openblock.data.registries.shapes.aabb.AABB
import org.openblock.data.world.positions.BlockPosition
import org.openblock.physics.entities.EntityPhysics
import org.openblock.protocol.network.session.play.PlaySession

open class CobwebBlock(identifier: ResourceLocation = Companion.identifier, settings: BlockSettings) : Block(identifier, settings), EntityCollisionHandler, OutlinedBlock, ToolRequirement, CustomDiggingBlock, BlockWithItem<Item> {
    override val item: Item = this::item.inject(identifier)
    override val hardness: Float get() = 4.0f

    override val outlineShape get() = AABB.BLOCK


    override fun isCorrectTool(item: Item): Boolean {
        return item is SwordItem || item is ShearsItem
    }

    override fun getMiningSpeed(session: PlaySession, state: BlockState, stack: ItemStack, speed: Float): Float {
        if (stack.item is SwordItem || stack.item is ShearsItem) {
            return 15.0f
        }
        return 1.0f
    }

    override fun onEntityCollision(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
        physics.slowMovement(state, SLOW)
    }

    companion object : BlockFactory<CobwebBlock> {
        override val identifier = minecraft("cobweb")
        val SLOW = Vec3d(0.25, 0.05f.d, 0.25)

        override fun build(registries: Registries, settings: BlockSettings) = CobwebBlock(settings = settings)
    }
}
