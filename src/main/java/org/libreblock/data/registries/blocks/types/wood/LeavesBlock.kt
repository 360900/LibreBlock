/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.blocks.types.wood

import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.light.CustomLightProperties
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.fluid.water.WaterloggableBlock
import org.libreblock.data.registries.blocks.types.properties.LightedBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.physics.CustomDiggingBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.tool.properties.requirement.ToolRequirement
import org.libreblock.data.registries.item.items.tool.shears.ShearsItem
import org.libreblock.data.registries.item.items.tool.sword.SwordItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.models.block.state.baked.cull.CustomBlockCulling
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.protocol.network.session.play.PlaySession

abstract class LeavesBlock(identifier: ResourceLocation, settings: BlockSettings) : Block(identifier, settings), CustomBlockCulling, CollidableBlock, OutlinedBlock, ToolRequirement, CustomDiggingBlock, WaterloggableBlock, BlockWithItem<Item>, LightedBlock, TintedBlock {
    override val item: Item = this::item.inject(identifier)
    override val tintProvider: TintProvider? = null

    override fun initTint(manager: TintManager) {
        if (identifier in FOLIAGE_TINTED) {
            TINT_PROVIDER.set(this, manager.foliage)
        }
    }

    override val lightProperties get() = LIGHT_PROPERTIES
    override val outlineShape get() = AABB.BLOCK
    override val collisionShape get() = AABB.BLOCK

    override fun shouldCull(state: BlockState, properties: FaceProperties, directions: Directions, neighbour: BlockState): Boolean {
        return neighbour.block != this
    }

    override fun isCorrectTool(item: Item): Boolean {
        return item is SwordItem || item is ShearsItem
    }

    override fun getMiningSpeed(session: PlaySession, state: BlockState, stack: ItemStack, speed: Float): Float {
        if (stack.item is ShearsItem) {
            return 15.0f
        }

        return speed
    }

    companion object {
        private val TINT_PROVIDER = LeavesBlock::tintProvider.field
        private val FOLIAGE_TINTED = setOf(
            ResourceLocation.of("minecraft:oak_leaves"),
            ResourceLocation.of("minecraft:jungle_leaves"),
            ResourceLocation.of("minecraft:acacia_leaves"),
            ResourceLocation.of("minecraft:dark_oak_leaves"),
            ResourceLocation.of("minecraft:mangrove_leaves"),
        )
        val LIGHT_PROPERTIES = CustomLightProperties(true, false, true)
    }
}
