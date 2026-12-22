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

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP

/** Selected-slot sync, drop and swap (combat/interaction statements 73 and 74). */
class HotbarHandler(
    val interactions: InteractionManager,
) {
    private val session = interactions.session
    var sent = 0
        private set

    fun reset() {
        sent = 0
    }

    fun selectSlot(slot: Int) {
        session.player.items.hotbar = slot
    }

    /** Hotbar key [slot]: the spectator menu, creative save or load, else the slot (ui/controls statement 47, ui/spectator-menu statement 3). */
    fun key(slot: Int) {
        if (interactions.spectatorMenu.hotbarKey(slot) || interactions.saveOrLoad(slot)) return
        selectSlot(slot)
    }

    fun sync() {
        val slot = session.player.items.hotbar
        if (slot == sent) return
        sent = slot
        session.connection.send(HotbarSlotC2SP(slot))
    }

    fun swap() {
        if (session.player.gamemode == Gamemodes.SPECTATOR) return
        session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.SWAP_ITEMS_IN_HAND, sequence = 0))
    }

    fun drop(stack: Boolean) {
        if (session.player.gamemode == Gamemodes.SPECTATOR) return
        val inventory = session.player.items.inventory
        val slot = session.player.items.hotbar
        val item = inventory.getHotbarSlot(slot)
        if (item != null) inventory.setHotbarSlot(slot, item.with(count = if (stack) 0 else item.count - 1))
        sync()
        session.connection.send(PlayerActionC2SP(if (stack) PlayerActionC2SP.Actions.DROP_ITEM_STACK else PlayerActionC2SP.Actions.DROP_ITEM, sequence = 0))
        if (item != null) interactions.swing(Hands.MAIN, InteractionComponents.ATTACK_ANIMATION, null)
    }
}
