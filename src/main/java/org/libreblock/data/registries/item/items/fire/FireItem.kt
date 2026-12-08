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

package org.libreblock.data.registries.item.items.fire

import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.types.properties.LitBlock
import org.libreblock.data.registries.item.handler.ItemInteractBlockHandler
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.protocol.network.session.play.PlaySession

interface FireItem : ItemInteractBlockHandler {

    override fun interactBlock(player: LocalPlayerEntity, target: BlockTarget, hand: Hands, stack: ItemStack): InteractionResults {
        if (target.state.block is LitBlock) {
            if (this is DurableItem && player.gamemode != Gamemodes.CREATIVE) {
                player.items.inventory[hand] = stack.with(count = stack.count - 1)
            }
            return if (target.state.block.light(player.session, target.blockPosition, target.state)) InteractionResults.SUCCESS else InteractionResults.FAILED
        }
        val placed = placeFireAt(player.session, target.blockPosition)

        return if (placed) InteractionResults.SUCCESS else InteractionResults.FAILED
    }

    fun placeFireAt(session: PlaySession, position: BlockPosition): Boolean {
        return true // TODO
    }
}
