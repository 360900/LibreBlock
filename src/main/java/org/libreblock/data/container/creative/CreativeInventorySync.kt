/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container.creative

import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP

/** Set creative mode slot sends: the inventory listener and the drop throttle (ui/creative-inventory rules 47 to 53). */
class CreativeInventorySync(val player: LocalPlayerEntity) {
    private val last = arrayOfNulls<ItemStack>(SLOTS)

    /** True while the creative screen is open. */
    var attached = false
        private set
    var throttle = 0

    /** Also blocks the drop key in every other menu. */
    val throttled get() = throttle >= DROP_LIMIT

    /** Rule 48. */
    fun send(slot: Int, stack: ItemStack?): Boolean {
        if (!player.abilities.infiniteMaterials) return false
        if (stack != null && !ItemRules.enabled(player.session, stack)) return false
        player.session.connection.send(ItemStackCreateC2SP(slot, stack))
        return true
    }

    /** Rule 49: a refused drop does nothing. */
    fun drop(stack: ItemStack?): Boolean {
        if (stack == null || throttled) return false
        val opened = player.items.opened
        if (opened != null && (opened is PlayerInventory || opened.id != PlayerInventory.CONTAINER_ID)) return false
        if (!send(DROP_SLOT, stack)) return false
        throttle += DROP_STEP
        player.startSwing(Hands.MAIN)
        return true
    }

    fun tick() {
        if (!player.session.world.loaded) return
        if (throttle > 0) throttle--
    }

    /** Updates the last-broadcast copy of every slot that differs from it, sending the slot while the screen is open. */
    fun broadcast() {
        val items = player.items.inventory.items
        for (slot in 0 until SLOTS) {
            val stack = items[slot]
            if (same(stack, last[slot])) continue
            last[slot] = stack
            if (attached) send(slot, stack)
        }
    }

    /** Rule 51: clears every slot and sends it empty, leaving the last-broadcast copy. */
    fun destroyAll() {
        val items = player.items.inventory.items
        for (slot in 0 until SLOTS) {
            items[slot] = null
            send(slot, null)
        }
    }

    fun attach() {
        attached = true
        broadcast()
    }

    fun detach() {
        attached = false
    }

    /** The copy starts empty for each new player entity (join, respawn, dimension change). */
    fun reset() {
        last.fill(null)
    }

    companion object {
        const val SLOTS = 46
        const val DROP_SLOT = -1
        const val DROP_STEP = 20
        const val DROP_LIMIT = 1280

        fun same(a: ItemStack?, b: ItemStack?): Boolean {
            if (a == null || b == null) return a == b
            return a.item == b.item && a.count == b.count && a.components == b.components
        }
    }
}
