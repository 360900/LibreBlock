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

package org.libreblock.input.interaction

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.protocol.packets.c2s.play.item.ItemPickC2SP
import org.libreblock.protocol.packets.c2s.play.item.PickItemFromEntityC2SP
import org.libreblock.protocol.via.ViaTranslation

/** Pick requests (combat/interaction statement 72). */
class ItemPickHandler(
    private val interactions: InteractionManager,
) {
    private val session = interactions.session

    fun pick(includeData: Boolean) {
        val target = interactions.camera.target.result
        // before 1.21.4 servers do not pick for the client: the translation drops the request
        if (target is BlockTarget && ViaTranslation.older(session.connection, ProtocolVersion.v1_21_4)) return pickLocally(target)
        when (target) {
            is BlockTarget -> session.connection.send(ItemPickC2SP(target.blockPosition, includeData))
            is EntityTarget -> session.connection.send(PickItemFromEntityC2SP(target.entity.id ?: return, includeData))
            else -> Unit
        }
    }

    /** Selects the targeted block's item: from the hotbar, moved there from the inventory with a swap click, or created in creative mode. */
    private fun pickLocally(target: BlockTarget) {
        val player = session.player
        if (player.gamemode == Gamemodes.SPECTATOR) return
        val block = target.state.block.identifier
        val item = session.registries.item[BlockFlags[block]?.let { it.item ?: return } ?: block] ?: return
        val stack = ItemStack(item)
        val inventory = player.items.inventory

        val slots = (0 until PlayerInventory.MAIN_SLOTS).filter { ItemRules.sameItem(inventory.getInventoryItem(it), stack) }
        val slot = slots.firstOrNull { ItemRules.same(inventory.getInventoryItem(it), stack) } ?: slots.firstOrNull()
        if (slot != null && slot < PlayerInventory.HOTBAR_SLOTS) return interactions.hotbar.selectSlot(slot)
        if (slot == null && !player.abilities.infiniteMaterials) return

        val selected = player.items.hotbar
        val free = (0 until PlayerInventory.HOTBAR_SLOTS).map { (selected + it) % PlayerInventory.HOTBAR_SLOTS }.firstOrNull { inventory.getHotbarSlot(it) == null } ?: selected
        if (slot != null) {
            ContainerClicks.click(inventory, slot, free, Container.SWAP)
        } else {
            inventory.setHotbarSlot(free, stack)
            player.items.creative.sync.send(PlayerInventory.HOTBAR_OFFSET + free, stack)
        }
        interactions.hotbar.selectSlot(free)
    }
}
