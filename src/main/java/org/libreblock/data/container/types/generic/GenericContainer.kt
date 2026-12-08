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

package org.libreblock.data.container.types.generic

import org.libreblock.data.container.InventorySynchronizedContainer
import org.libreblock.data.container.actions.types.SlotSwapContainerAction
import org.libreblock.data.container.sections.ContainerSection
import org.libreblock.data.container.sections.HotbarSection
import org.libreblock.data.container.sections.PassiveInventorySection
import org.libreblock.data.container.sections.RangeSection
import org.libreblock.data.container.slots.DefaultSlotType
import org.libreblock.data.container.slots.SlotType
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

abstract class GenericContainer(
    val rows: Int,
    session: PlaySession,
    type: ContainerType,
    title: ChatComponent?,
    id: Int,
) : InventorySynchronizedContainer(session, type, title, RangeSection(rows * SLOTS_PER_ROW, PlayerInventory.MAIN_SLOTS), id = id) {
    override val sections: Array<ContainerSection> = arrayOf(
        RangeSection(0, rows * SLOTS_PER_ROW),
        HotbarSection(rows * SLOTS_PER_ROW + PlayerInventory.PASSIVE_SLOTS),
        PassiveInventorySection(rows * SLOTS_PER_ROW),
    )

    override fun getSlotType(slotId: Int): SlotType? {
        if (slotId in 0 until rows * SLOTS_PER_ROW + PlayerInventory.MAIN_SLOTS) {
            return DefaultSlotType
        }
        return null
    }

    override fun getSlotSwap(slot: SlotSwapContainerAction.SwapTargets): Int? {
        if (slot == SlotSwapContainerAction.SwapTargets.OFFHAND) {
            return null // ToDo: It is possible to press F in vanilla, but there is no slot for it
        }
        return rows * SLOTS_PER_ROW + 3 * SLOTS_PER_ROW + slot.ordinal // rows, inventory
    }


    companion object {
        const val SLOTS_PER_ROW = 9
    }
}
