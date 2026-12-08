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

package org.libreblock.data.container.types

import de.bixilon.kutil.observer.array.ArrayObserver.Companion.observedArray
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.InventorySynchronizedContainer
import org.libreblock.data.container.actions.types.SlotSwapContainerAction
import org.libreblock.data.container.sections.ContainerSection
import org.libreblock.data.container.sections.HotbarSection
import org.libreblock.data.container.sections.PassiveInventorySection
import org.libreblock.data.container.sections.RangeSection
import org.libreblock.data.container.slots.DefaultSlotType
import org.libreblock.data.container.slots.EnchantableSlotType
import org.libreblock.data.container.slots.SlotType
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.containers.ContainerFactory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.enchantment.Enchantment
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.MinecraftItems
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP

class EnchantingContainer(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : InventorySynchronizedContainer(session, type, title, RangeSection(ENCHANTING_SLOTS, PlayerInventory.MAIN_SLOTS), id = id) {
    override val sections: Array<ContainerSection> get() = SECTIONS
    val costs by observedArray(Array(ENCHANTING_OPTIONS) { -1 })
    val enchantments by observedArray(Array<Enchantment?>(ENCHANTING_OPTIONS) { null })
    val enchantmentLevels by observedArray(Array(ENCHANTING_OPTIONS) { -1 })
    var seed = -1
        private set

    val lapislazuli: Int get() = items[LAPISLAZULI_SLOT]?.count ?: 0

    override fun getSlotType(slotId: Int) = when (slotId) {
        0 -> EnchantableSlotType
        1 -> LapislazuliSlot
        in ENCHANTING_SLOTS until ENCHANTING_SLOTS + PlayerInventory.MAIN_SLOTS -> DefaultSlotType
        else -> null
    }

    override fun getSlotSwap(slot: SlotSwapContainerAction.SwapTargets): Int? {
        if (slot == SlotSwapContainerAction.SwapTargets.OFFHAND) {
            return null // ToDo: It is possible to press F in vanilla, but there is no slot for it
        }
        return 1 + ENCHANTING_SLOTS + PlayerInventory.MAIN_SLOTS_PER_ROW * 3 + slot.ordinal
    }

    override fun readProperty(property: Int, value: Int) {
        when (property) {
            PROPERTY_OFFSET_COST + 0, PROPERTY_OFFSET_COST + 1, PROPERTY_OFFSET_COST + 2 -> costs[property - PROPERTY_OFFSET_COST] = value
            PROPERTY_SEED -> seed = value
            PROPERTY_OFFSET_ENCHANTMENT + 0, PROPERTY_OFFSET_ENCHANTMENT + 1, PROPERTY_OFFSET_ENCHANTMENT + 2 -> enchantments[property - PROPERTY_OFFSET_ENCHANTMENT] = session.registries.enchantment.getOrNull(value)
            PROPERTY_OFFSET_LEVEL + 0, PROPERTY_OFFSET_LEVEL + 1, PROPERTY_OFFSET_LEVEL + 2 -> enchantmentLevels[property - PROPERTY_OFFSET_LEVEL] = value
        }
    }

    fun canEnchant(index: Int): Boolean {
        val cost = costs[index]
        if (cost < 0) {
            return false
        }
        if (session.player.gamemode == Gamemodes.CREATIVE) {
            return true
        }
        if (session.player.experienceCondition.level < cost) {
            return false
        }
        val lapislazuli = this.lapislazuli
        if (lapislazuli < index + 1) {
            return false
        }

        return true
    }


    fun selectEnchantment(index: Int) {
        assert(index > 0 && index < ENCHANTING_OPTIONS)
        if (!canEnchant(index)) {
            throw IllegalStateException("Can not enchant $index!")
        }
        val id = this.id
        session.connection.send(ContainerButtonC2SP(id, index))
    }

    private object LapislazuliSlot : SlotType {
        override fun canPut(container: Container, slot: Int, stack: ItemStack): Boolean {
            return stack.item.identifier == MinecraftItems.LAPISLAZULI
        }
    }


    companion object : ContainerFactory<EnchantingContainer> {
        override val identifier = minecraft("enchantment")
        const val LAPISLAZULI_SLOT = 1
        const val ENCHANTING_SLOTS = 2
        const val ENCHANTING_OPTIONS = 3

        private const val PROPERTY_OFFSET_COST = 0
        private const val PROPERTY_SEED = 3
        private const val PROPERTY_OFFSET_ENCHANTMENT = 4
        private const val PROPERTY_OFFSET_LEVEL = 7


        private val SECTIONS: Array<ContainerSection> = arrayOf(
            RangeSection(0, ENCHANTING_SLOTS),
            HotbarSection(ENCHANTING_SLOTS + PlayerInventory.PASSIVE_SLOTS),
            PassiveInventorySection(ENCHANTING_SLOTS),
        )

        override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): EnchantingContainer {
            return EnchantingContainer(session, type, title, id)
        }
    }
}
