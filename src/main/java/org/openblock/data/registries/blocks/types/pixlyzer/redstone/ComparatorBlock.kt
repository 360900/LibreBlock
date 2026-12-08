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

package org.openblock.data.registries.blocks.types.pixlyzer.redstone

import org.openblock.camera.target.targets.BlockTarget
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.entities.entities.player.Hands
import org.openblock.data.registries.blocks.factory.PixLyzerBlockFactory
import org.openblock.data.registries.blocks.properties.BlockProperties
import org.openblock.data.registries.blocks.types.properties.InteractBlockHandler
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.registries.Registries
import org.openblock.input.interaction.InteractionResults
import org.openblock.protocol.network.session.play.PlaySession

// ToDo: This is a block with entity
open class ComparatorBlock(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : RedstoneGateBlock(identifier, registries, data), InteractBlockHandler {

    override fun interact(session: PlaySession, target: BlockTarget, hand: Hands, stack: ItemStack?): InteractionResults {
        session.world[target.blockPosition] = target.state.cycle(BlockProperties.STRUCTURE_BLOCK_MODE)

        return InteractionResults.SUCCESS
    }

    companion object : PixLyzerBlockFactory<ComparatorBlock> {
        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): ComparatorBlock {
            return ComparatorBlock(identifier, registries, data)
        }
    }
}
