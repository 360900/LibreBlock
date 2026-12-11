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

import de.bixilon.kutil.collections.CollectionUtil.lockMapOf
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import org.libreblock.data.container.ClientContainer
import org.libreblock.data.container.Container
import org.libreblock.data.container.PlayerSlots
import org.libreblock.data.container.actions.types.SlotSwapContainerAction
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.sections.ContainerSection
import org.libreblock.data.container.sections.HotbarSection
import org.libreblock.data.container.sections.PassiveInventorySection
import org.libreblock.data.container.sections.RangeSection
import org.libreblock.data.container.slots.DefaultSlotType
import org.libreblock.data.container.slots.RemoveOnlySlotType
import org.libreblock.data.container.slots.SlotType
import org.libreblock.data.container.slots.equipment.ChestSlotType
import org.libreblock.data.container.slots.equipment.FeetSlotType
import org.libreblock.data.container.slots.equipment.HeadSlotType
import org.libreblock.data.container.slots.equipment.LegsSlotType
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.PlayerItemManager
import org.libreblock.data.registries.containers.ContainerFactory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

// https://c4k3.github.io/wiki.vg/images/1/13/Inventory-slots.png
class PlayerInventory(
    val manager: PlayerItemManager,
    session: PlaySession,
) : Container(session = session, type = TYPE, id = CONTAINER_ID), ClientContainer {
    override val sections: Array<ContainerSection> get() = SECTIONS
    override val size get() = PlayerSlots.MENU_SIZE
    val equipment: LockMap<EquipmentSlots, ItemStack> = lockMapOf()

    /** Grows on menu slot updates of slots 5 to 45, not on direct backing writes (inventory/player-slots rules 8 and 22). */
    var changes = 0
        private set
    private var direct = false

    init {
        this.items::slots.observeMap(this) {
            if (!direct && (it.removes.any { (slot, _) -> slot >= ARMOR_OFFSET } || it.adds.any { (slot, _) -> slot >= ARMOR_OFFSET })) changes++
            for ((slotId, _) in it.removes) {
                if (slotId - HOTBAR_OFFSET == manager.hotbar) {
                    this.equipment -= EquipmentSlots.MAIN_HAND
                    continue
                }
                this.equipment -= EQUIPMENT[slotId] ?: continue
            }
            for ((slotId, stack) in it.adds) {
                if (slotId - HOTBAR_OFFSET == manager.hotbar) {
                    this.equipment[EquipmentSlots.MAIN_HAND] = stack
                    continue
                }
                this.equipment[EQUIPMENT[slotId] ?: continue] = stack
            }
        }
    }


    /** Backing index 0 to 42 (inventory/player-slots rule 1); body and saddle have no menu slot. */
    fun getBacking(index: Int): ItemStack? = PlayerSlots.menu(index)?.let { items[it] } ?: UNLISTED[index]?.let { equipment[it] }

    /** Direct backing write (rule 6): indices past 42 are ignored. */
    fun setBacking(index: Int, stack: ItemStack?): Unit = lock.locked {
        val menu = PlayerSlots.menu(index)
        if (menu == null) {
            val slot = UNLISTED[index] ?: return
            if (stack == null) equipment -= slot else equipment[slot] = stack
            return
        }
        direct = true
        try {
            items[menu] = stack
        } finally {
            direct = false
        }
    }

    fun clear() {
        items.clear()
        equipment.clear()
    }

    /** Item pop times run down by one per player tick (rule 22). */
    fun tick() = lock.acquired {
        for (stack in items.slots.values) {
            if (stack.popTime > 0) stack.popTime--
        }
    }

    fun getHotbarSlot(slot: Int = manager.hotbar): ItemStack? {
        assert(slot in 0 until HOTBAR_SLOTS) { "Hotbar slot out of bounds!" }
        return items[slot + HOTBAR_OFFSET]
    }

    fun setHotbarSlot(slot: Int = manager.hotbar, value: ItemStack?) {
        assert(slot in 0 until HOTBAR_SLOTS) { "Hotbar slot out of bounds!" }
        setBacking(slot, value)
    }

    operator fun get(slot: EquipmentSlots) = getBacking(slot.backing ?: manager.hotbar)

    operator fun set(slot: EquipmentSlots, stack: ItemStack?) = setBacking(slot.backing ?: manager.hotbar, stack)

    operator fun get(hand: Hands) = this[hand.slot]

    operator fun set(hand: Hands, stack: ItemStack?) {
        this[hand.slot] = stack
    }

    @JvmName("setEquipment")
    fun set(vararg slots: Pair<EquipmentSlots, ItemStack?>) {
        for ((slot, stack) in slots) {
            this[slot] = stack
        }
    }

    override fun getSlotType(slotId: Int): SlotType? {
        return when (slotId) {
            0 -> RemoveOnlySlotType // crafting result
            in 1..4 -> DefaultSlotType // crafting
            ARMOR_OFFSET + 0 -> HeadSlotType
            ARMOR_OFFSET + 1 -> ChestSlotType
            ARMOR_OFFSET + 2 -> LegsSlotType
            ARMOR_OFFSET + 3 -> FeetSlotType
            in MAIN_SLOTS_START..HOTBAR_OFFSET + HOTBAR_SLOTS + 1 -> DefaultSlotType // all slots, including offhand
            else -> null
        }
    }

    override fun getSlotSwap(slot: SlotSwapContainerAction.SwapTargets): Int {
        if (slot == SlotSwapContainerAction.SwapTargets.OFFHAND) {
            return OFFHAND_SLOT
        }
        return HOTBAR_OFFSET + slot.ordinal
    }

    companion object : ContainerFactory<PlayerInventory> {
        const val CONTAINER_ID = 0
        override val identifier = minecraft("player_inventory")
        val TYPE = ContainerType(
            identifier = identifier,
            factory = this,
        )
        const val HOTBAR_OFFSET = 36
        const val ARMOR_OFFSET = 5

        const val MAIN_SLOTS_PER_ROW = 9
        const val MAIN_ROWS = 4
        const val PASSIVE_SLOTS = MAIN_SLOTS_PER_ROW * (MAIN_ROWS - 1)
        const val MAIN_SLOTS = MAIN_SLOTS_PER_ROW * MAIN_ROWS
        const val MAIN_SLOTS_START = ARMOR_OFFSET + 4

        const val HOTBAR_SLOTS = MAIN_SLOTS_PER_ROW
        const val OFFHAND_SLOT = 45

        private val EQUIPMENT = EquipmentSlots.VALUES.filter { it.menu != null }.associateBy { it.menu }
        private val UNLISTED = EquipmentSlots.VALUES.filter { it.backing != null && it.menu == null }.associateBy { it.backing }

        private val SECTIONS = arrayOf<ContainerSection>(
            RangeSection(ARMOR_OFFSET, 4),
            PassiveInventorySection(MAIN_SLOTS_START, false),
            HotbarSection(HOTBAR_OFFSET, false),
        )

        override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): PlayerInventory {
            Broken("Can not create player inventory!")
        }
    }
}
