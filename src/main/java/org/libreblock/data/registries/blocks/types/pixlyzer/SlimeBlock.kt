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

import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.factory.BlockFactory
import org.libreblock.data.registries.blocks.handler.entity.StepHandler
import org.libreblock.data.registries.blocks.handler.entity.landing.BouncingHandler
import org.libreblock.data.registries.blocks.light.FilteringTransparentProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.hardness.InstantBreakableBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.physics.FrictionBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import kotlin.math.abs

open class SlimeBlock(identifier: ResourceLocation = SlimeBlock.identifier, settings: BlockSettings) : Block(identifier, settings), BouncingHandler, StepHandler, InstantBreakableBlock, FrictionBlock, OutlinedBlock, BlockWithItem<Item> {
    override val item: Item = this::item.inject(identifier) // TODO
    override val friction: Float get() = 0.8f

    override val lightProperties get() = FilteringTransparentProperty
    override val outlineShape get() = AABB.BLOCK
    override val collisionShape get() = AABB.BLOCK

    override fun onEntityStep(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
        val velocity = entity.physics.velocity
        if (abs(velocity.y) >= 0.1) return

        val friction = 0.4 + velocity.y * 0.2
        physics.velocity.x *= friction
        physics.velocity.z *= friction
    }


    companion object : BlockFactory<SlimeBlock> {
        override val identifier = minecraft("slime_block")

        override fun build(registries: Registries, settings: BlockSettings): SlimeBlock = SlimeBlock(settings = settings)
    }
}

