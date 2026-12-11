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

package org.libreblock.input.interaction.use

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.item.handler.item.LongItemUseHandler
import org.libreblock.data.registries.item.handler.item.LongUseResults
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP

class LongUseHandler(
    private val interactionHandler: UseHandler,
) {
    private val session = interactionHandler.session

    private var item: ItemStack? = null
    private var slot: Int = -1

    private val using: ItemUsing? get() = session.player.using
    val isUsing: Boolean get() = using != null


    fun clearUsing() {
        item = null
        slot = -1
        session.player.using = null
    }

    fun abortUsing(using: ItemUsing, stack: ItemStack) {
        if (stack.item is LongItemUseHandler) {
            stack.item.abortUse(session.player, using.hand, stack, using.tick)
        }
        session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.CANCEL_ITEM_USE))
        clearUsing()
    }

    /** Cancels the use without its release effects (pausing) */
    fun cancelUsing() {
        abortUsing(using ?: return, item ?: return)
    }

    fun stopUsingItem(stack: ItemStack? = this.item) {
        val using = session.player.using ?: return
        if (stack != null && stack.item is LongItemUseHandler) {
            stack.item.finishUse(session.player, using.hand, stack, using.tick)
        }
        session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.RELEASE_ITEM))
        clearUsing()
    }

    fun reset() {
        if (using == null) {
            // nothing to reset
            return
        }
        stopUsingItem()
    }


    fun tick(slot: Int) {
        val interactingItem = item
        val item = interactingItem?.item
        val using = using
        if (item !is LongItemUseHandler || using == null) {
            return
        }

        if ((using.hand == Hands.MAIN && this.slot != slot)) {
            // slot changed, indirect abort
            return abortUsing(using, interactingItem)
        }
        if (!interactingItem.matches(session.player.items.inventory[using.hand])) {
            // item changed, abort using
            return abortUsing(using, interactingItem)
        }

        using.tick++
        val result = item.continueUse(session.player, using.hand, interactingItem, using.tick)
        if (result == LongUseResults.STOP) {
            stopUsingItem(interactingItem)
        }
    }

    fun tryUse(hand: Hands, slot: Int, stack: ItemStack): Boolean {
        val item = stack.item

        if (item !is LongItemUseHandler) {
            return false
        }
        val result = item.startUse(session.player, hand, stack)
        if (result != LongUseResults.START) {
            return false
        }

        session.player.using = ItemUsing(hand)
        this.item = stack
        this.slot = slot

        interactionHandler.sendItemUse(hand, stack)

        return true
    }
}
