/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container.types

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.collections.CollectionUtil.lockMapOf
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import org.libreblock.data.container.ClientContainer
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerItems
import org.libreblock.data.container.ResultSlot
import org.libreblock.data.container.PlayerSlots
import org.libreblock.data.container.ToldResult
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotOwner
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.PlayerItemManager
import org.libreblock.data.registries.containers.ContainerFactory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.via.ViaTranslation

/** The player inventory menu, window 0 (spec inventory/containers, Menu layouts); it also stores the player's items by menu index. */
class PlayerInventory(
    val manager: PlayerItemManager,
    session: PlaySession,
) : Container(session = session, type = TYPE, id = CONTAINER_ID), ClientContainer {
    val equipment: LockMap<EquipmentSlots, ItemStack> = lockMapOf()

    /** Grows on menu slot updates of slots 5 to 45, not on direct backing writes (inventory/player-slots rules 8 and 22). */
    var changes = 0
        private set
    private var direct = false

    /** The carried stack as the creative picker left it; no server learns of it. */
    internal var picked: ItemStack? = null

    init {
        repeatedResult(0, 154, 28, 1..4, holderless = true) { useGrid(1, 4) }.owner = SlotOwner.CraftResult
        for (index in 0 until 4) own(1 + index, 98 + (index % 2) * 18, 18 + (index / 2) * 18, SlotSection.INPUT).owner = SlotOwner.CraftGrid
        for ((index, armor) in ARMOR.withIndex()) add(EquipmentSlot(this, items, ARMOR_OFFSET + index, 8, 8 + index * 18, armor, "container/slot/${ARMOR_ICONS[index]}")).narrationName = "narration.slot.name.$armor"
        playerBlock(8, 84)
        own(OFFHAND_SLOT, 77, 62, SlotSection.EQUIPMENT, "container/slot/shield").narrationName = "narration.slot.name.offhand"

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

    override val told = ToldResult(this, 0, 1..4)

    /** Servers before 1.17 do not correct a click with a stack they do not know, so it would stay in the slot. */
    override fun onOpen() {
        if (floating != null && floating === picked && ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) floating = null
        picked = null
    }

    /** Servers before 1.17 would not tell the result again, and the grid is still there when a screen only covers this menu. */
    override fun onClose() {
        if (!told.active) lock.locked { told.forget() }
    }

    override val inventory get() = this
    override val playerStart get() = MAIN_SLOTS_START

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        val equipment = ItemRules.equipmentSlot(session, stack)
        val armor = ARMOR.indexOf(equipment)
        return when {
            index == 0 -> moveResult(index, 9, 45)
            index in 1 until 9 -> move(index, 9, 45, false)
            armor >= 0 && slots[ARMOR_OFFSET + armor].stack == null -> move(index, ARMOR_OFFSET + armor, ARMOR_OFFSET + armor + 1, false)
            equipment == "offhand" && slots[OFFHAND_SLOT].stack == null -> move(index, OFFHAND_SLOT, OFFHAND_SLOT + 1, false)
            index in 9 until 36 -> move(index, 36, 45, false)
            index in 36 until 45 -> move(index, 9, 36, false)
            else -> move(index, 9, 45, false)
        }
    }

    override fun canTakeForPickAll(slot: MenuSlot) = slot.index != 0

    /** The item at a backing index (inventory/player-slots rule 1): 0 to 8 hotbar, 9 to 35 main, 36 to 39 feet to head, 40 offhand, 41 body, 42 saddle. */
    fun getInventoryItem(index: Int): ItemStack? = PlayerSlots.menu(index)?.let { items[it] } ?: UNLISTED[index]?.let { equipment[it] }

    fun setInventoryItem(index: Int, stack: ItemStack?) {
        val menu = PlayerSlots.menu(index)
        if (menu != null) {
            items[menu] = stack
            return
        }
        val slot = UNLISTED[index] ?: return
        if (stack == null) equipment -= slot else equipment[slot] = stack
    }

    /** Direct backing write (rule 6) that leaves the change counter; indices past 42 are ignored. */
    fun setBacking(index: Int, stack: ItemStack?): Unit = lock.locked {
        direct = true
        try {
            setInventoryItem(index, stack)
        } finally {
            direct = false
        }
    }

    /** A server write through [container]'s menu [slot]. A write to this inventory's armor, main, hotbar or offhand storage counts as exactly one change; the write and the count hold this inventory's lock, so other writes still count. */
    fun setMenuItem(container: Container, slot: Int, stack: ItemStack?) {
        val target = container.slots[slot]
        if (target.items !== items || target.storage < ARMOR_OFFSET) return container.setItem(slot, stack)
        items.lock.locked {
            direct = true
            try {
                container.setItem(slot, stack)
            } finally {
                direct = false
            }
            changes++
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

    operator fun get(slot: EquipmentSlots) = getInventoryItem(slot.backing ?: manager.hotbar)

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

    /** Adds [stack] as the player inventory does: the selected slot and the offhand (not before 1.9), then matching and free slots; returns what is left. */
    fun add(stack: ItemStack): ItemStack? {
        var stack: ItemStack = stack
        while (true) {
            val before = stack.count
            val index = (if (ItemData.isDamaged(stack)) -1 else spaceFor(stack)).takeIf { it >= 0 } ?: (0 until 36).firstOrNull { getInventoryItem(it) == null } ?: return stack
            val existing = getInventoryItem(index)
            val count = minOf(stack.count, minOf(MenuSlot.MAX_STACK, ItemRules.maxStackSize(stack)) - (existing?.count ?: 0))
            setInventoryItem(index, (existing ?: stack).counted((existing?.count ?: 0) + count))
            stack = stack.with(count = stack.count - count) ?: return null
            if (stack.count >= before) return stack
        }
    }

    private fun spaceFor(stack: ItemStack): Int {
        if (ItemData.isDamageable(stack) && ItemData.damage(stack)!! > 0) return -1
        fun fits(index: Int): Boolean {
            val existing = getInventoryItem(index) ?: return false
            return joins(stack, existing) && ItemRules.maxStackSize(existing) > 1 && existing.count < minOf(MenuSlot.MAX_STACK, ItemRules.maxStackSize(existing))
        }
        if (!ViaTranslation.older(session.connection, ProtocolVersion.v1_9)) {
            if (fits(manager.hotbar)) return manager.hotbar
            if (fits(40)) return 40
        }
        return (0 until 36).firstOrNull { fits(it) } ?: -1
    }

    /** An armour or mount equipment slot (Slot restrictions): one item equippable there, kept while binding prevents armour change. */
    open class EquipmentSlot(
        private val container: Container,
        items: ContainerItems,
        storage: Int,
        x: Int,
        y: Int,
        val equipment: String,
        icon: String?,
        private val player: Boolean = true,
    ) : MenuSlot(items, storage, x, y, SlotSection.EQUIPMENT, icon, 1) {
        override fun mayPlace(stack: ItemStack): Boolean {
            val session = container.session
            if (ItemRules.equipmentSlot(session, stack) != equipment) return false
            val allowed = (ItemRules.component(session, stack, ItemRules.EQUIPPABLE) as? Map<*, *>)?.get("allowed_entities")
            return PerItemPredictions.isEntityAllowed(allowed, session.player.type.identifier, session.registries, session.tags)
        }
        override fun mayPickup(): Boolean {
            val stack = stack ?: return true
            return container.infiniteMaterials || !ItemRules.preventsArmorChange(container.session, stack)
        }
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

        /** Head, chest, legs, feet: menu slots 5 to 8. */
        val ARMOR = listOf("head", "chest", "legs", "feet")
        private val ARMOR_ICONS = listOf("helmet", "chestplate", "leggings", "boots")

        private val EQUIPMENT = EquipmentSlots.VALUES.filter { it.menu != null }.associateBy { it.menu }
        private val UNLISTED = EquipmentSlots.VALUES.filter { it.backing != null && it.menu == null }.associateBy { it.backing }

        override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): PlayerInventory {
            Broken("Can not create player inventory!")
        }
    }
}
