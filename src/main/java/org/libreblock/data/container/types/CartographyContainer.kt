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

package org.libreblock.data.container.types

import org.libreblock.data.container.InventorySynchronizedContainer
import org.libreblock.data.container.actions.types.SlotSwapContainerAction
import org.libreblock.data.container.sections.ContainerSection
import org.libreblock.data.container.sections.HotbarSection
import org.libreblock.data.container.sections.PassiveInventorySection
import org.libreblock.data.container.sections.RangeSection
import org.libreblock.data.container.slots.DefaultSlotType
import org.libreblock.data.container.slots.RemoveOnlySlotType
import org.libreblock.data.container.slots.SlotType
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.containers.ContainerFactory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

class CartographyContainer(
    session: PlaySession,
    type: ContainerType,
    title: ChatComponent?,
    id: Int,
) : InventorySynchronizedContainer(session, type, title, RangeSection(INPUT_SLOTS + 1, PlayerInventory.MAIN_SLOTS), id = id) {
    override val sections: Array<ContainerSection> get() = SECTIONS

    override fun getSlotType(slotId: Int): SlotType? = when (slotId) {
        MAP_SLOT -> MapSlotType
        ADDITION_SLOT -> AdditionSlotType
        RESULT_SLOT -> RemoveOnlySlotType
        in 3 until 3 + PlayerInventory.MAIN_SLOTS -> DefaultSlotType
        else -> null
    }

    override fun getSlotSwap(slot: SlotSwapContainerAction.SwapTargets): Int? {
        if (slot == SlotSwapContainerAction.SwapTargets.OFFHAND) return null
        return 3 + PlayerInventory.MAIN_SLOTS_PER_ROW * 3 + slot.ordinal
    }

    object MapSlotType : SlotType {
        override fun canPut(container: org.libreblock.data.container.Container, slot: Int, stack: ItemStack): Boolean {
            return stack.components.mapId != null
        }
    }

    object AdditionSlotType : SlotType {
        override fun canPut(container: org.libreblock.data.container.Container, slot: Int, stack: ItemStack): Boolean {
            val id = stack.item.identifier
            return id == PAPER || id == EMPTY_MAP || id == GLASS_PANE
        }
    }

    companion object : ContainerFactory<CartographyContainer> {
        override val identifier = minecraft("cartography_table")
        const val MAP_SLOT = 0
        const val ADDITION_SLOT = 1
        const val RESULT_SLOT = 2
        private const val INPUT_SLOTS = 2

        val PAPER = minecraft("paper")
        val EMPTY_MAP = minecraft("map")
        val GLASS_PANE = minecraft("glass_pane")

        val SECTIONS: Array<ContainerSection> = arrayOf(
            HotbarSection(3 + PlayerInventory.PASSIVE_SLOTS),
            PassiveInventorySection(3),
        )

        override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): CartographyContainer {
            return CartographyContainer(session, type, title, id)
        }
    }
}
