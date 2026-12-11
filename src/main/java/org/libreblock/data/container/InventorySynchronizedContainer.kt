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

package org.libreblock.data.container

import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import org.libreblock.data.container.sections.RangeSection
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

/** A menu whose player block shares the player inventory (inventory/player-slots rule 10): a write on either side shows on the other at once. */
open class InventorySynchronizedContainer(
    session: PlaySession,
    type: ContainerType,
    title: ChatComponent? = null,
    protected var synchronizedSlots: RangeSection,
    protected var inventorySlots: RangeSection = RangeSection(PlayerInventory.MAIN_SLOTS_START, PlayerInventory.MAIN_SLOTS),
    id: Int,
) : Container(session, type, title, id, session.player.items.inventory.lock) {
    private val inventory = session.player.items.inventory
    private var closed = false

    init {
        check(synchronizedSlots.count == inventorySlots.count) { "Synchronized inventory slots must have the same size!" }
        val offset = inventorySlots.first - synchronizedSlots.first
        for (slot in synchronizedSlots) items[slot] = inventory.items[slot + offset]
        items::slots.observeMap(this) { for ((slot, _) in it.removes + it.adds) if (slot in synchronizedSlots) copy(items, slot, inventory.items, slot + offset) }
        inventory.items::slots.observeMap(this) { for ((slot, _) in it.removes + it.adds) if (!closed && slot in inventorySlots) copy(inventory.items, slot, items, slot - offset) }
    }

    private fun copy(source: ContainerItems, from: Int, target: ContainerItems, to: Int) {
        val stack = source[from]
        if (target[to] !== stack) target[to] = stack
    }

    override fun onClose() {
        closed = true
        super.onClose()
    }
}
