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

package org.libreblock.data.registries.item.items.fire

import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.handler.ItemInteractBlockHandler
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.tags.TagManager
import org.libreblock.tags.block.MinecraftBlockTags.isIn

private val CANDLES = minecraft("candles")
private val CANDLE_CAKES = minecraft("candle_cakes")

interface FireItem : ItemInteractBlockHandler {
    val consumes: Boolean get() = false

    override fun interactBlock(player: LocalPlayerEntity, target: BlockTarget, hand: Hands, stack: ItemStack): InteractionResults {
        val world = player.session.world
        if (target.state.isUnlitLightable(player.session.tags)) {
            world[target.blockPosition] = target.state.withProperties(BlockProperties.LIT to true)
        } else {
            val position = target.blockPosition + target.direction
            if (!world.isValidPosition(position)) return InteractionResults.FAILED
            world[position] = BlockSurvival.fire(BlockSurvival.WorldLevel(world), position) ?: return InteractionResults.FAILED
        }
        if (consumes && !player.abilities.infiniteMaterials) player.items.inventory[hand] = stack.with(count = stack.count - 1)
        return InteractionResults.SUCCESS
    }

    /** An unlit campfire, an unlit dry block in the `minecraft:candles` block tag or an unlit block in `minecraft:candle_cakes` (other/corrections-1 statement 17). */
    private fun BlockState.isUnlitLightable(tags: TagManager): Boolean {
        if (properties[BlockProperties.LIT] != false) return false
        val path = block.identifier.path
        return path == "campfire" || path == "soul_campfire" || (isIn(tags, CANDLES) && properties[BlockProperties.WATERLOGGED] == false) || isIn(tags, CANDLE_CAKES)
    }
}
