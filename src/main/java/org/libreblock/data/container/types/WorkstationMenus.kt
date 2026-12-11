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

import org.libreblock.data.container.Container
import org.libreblock.data.container.ResultSlot
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.recipes.book.SlotDisplayResolver
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.block.AnvilItemNameC2SP

/** crafting: result 0, the 3 by 3 grid, the player block. */
class CraftingMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    init {
        result(0, 124, 35, holderless = true)
        for (row in 0 until 3) for (column in 0 until 3) own(1 + column + row * 3, 30 + column * 18, 17 + row * 18, SlotSection.INPUT)
        playerBlock(8, 84)
    }

    override fun quickMove(index: Int): ItemStack? = when (index) {
        0 -> move(index, 10, 46, true)
        in 10 until 46 -> move(index, 1, 10, false) ?: if (index < 37) move(index, 37, 46, false) else move(index, 10, 37, false)
        else -> move(index, 10, 46, false)
    }

    override fun canTakeForPickAll(slot: MenuSlot) = slot.index != 0
}

/** anvil: input, addition, result and the cost data slot. */
class AnvilMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 1) {
    /** The stored rename text, sent with the rename-item packet (null before first rename). */
    var name: String? = null

    init {
        own(0, 27, 47, SlotSection.INPUT)
        own(1, 76, 47, SlotSection.SECOND_INPUT)
        add(object : ResultSlot(items, 2, 134, 47) {
            override fun mayPickup() = takeable
        })
        playerBlock(8, 84)
    }

    val cost get() = data[0]
    val takeable get() = (infiniteMaterials || (session.player.experienceCondition.level >= cost && cost < TOO_EXPENSIVE)) && cost > 0

    /** Applies a rename change (spec Anvil); returns true when a rename packet was sent. */
    fun rename(text: String): Boolean {
        val stack = slots[0].stack ?: return false
        val filtered = filter(text) ?: return false
        val hasCustom = ItemRules.has(session, stack, CUSTOM_NAME) || stack.display.displayName != null
        val hover = stack.getDisplayName(session.language).message
        val normalized = if (!hasCustom && filtered == hover) "" else filtered
        if (normalized == name) return false
        name = normalized
        session.connection.send(AnvilItemNameC2SP(normalized))
        changed()
        return true
    }

    override fun quickMove(index: Int): ItemStack? = when (index) {
        2 -> move(index, 3, 39, true)
        0, 1 -> move(index, 3, 39, false)
        else -> move(index, 0, 2, false)
    }

    companion object {
        const val MAX_NAME = 50
        const val TOO_EXPENSIVE = 40
        private val CUSTOM_NAME = minecraft("custom_name")

        fun filter(text: String): String? {
            val cleaned = buildString(text.length) {
                for (c in text) if (c >= ' ' && c != '\u007f' && c != '§') append(c)
            }
            return if (cleaned.length <= MAX_NAME) cleaned else null
        }
    }
}

/** smithing: template, base, addition, result and the recipe-error data slot. */
class SmithingMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 1) {
    init {
        for ((index, set) in SETS.withIndex()) own(index, 8 + index * 18, 48, SlotSection.INPUT) { ItemRules.inPropertySet(session, set, it) }
        result(3, 98, 48)
        playerBlock(8, 84)
    }

    val error get() = data[0] > 0

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        return when {
            index == 3 -> move(index, 4, 40, true)
            index < 3 -> move(index, 4, 40, false)
            (0 until 3).any { slots[it].stack == null && ItemRules.inPropertySet(session, SETS[it], stack) } -> move(index, 0, 3, false)
            index in 4 until 31 -> move(index, 31, 40, false)
            else -> move(index, 4, 31, false)
        }
    }

    override fun canTakeForPickAll(slot: MenuSlot) = slot.index != 3

    companion object {
        val SETS = listOf(minecraft("smithing_template"), minecraft("smithing_base"), minecraft("smithing_addition"))
    }
}

/** grindstone: two inputs that take damageable or enchanted items, and the result. */
class GrindstoneMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    init {
        own(0, 49, 19, SlotSection.INPUT) { accepts(it) }
        own(1, 49, 40, SlotSection.INPUT) { accepts(it) }
        result(2, 129, 34)
        playerBlock(8, 84)
    }

    private fun accepts(stack: ItemStack) = ItemRules.damageable(session, stack) || ItemRules.enchanted(session, stack)

    override fun quickMove(index: Int): ItemStack? = when {
        index == 2 -> move(index, 3, 39, true)
        index == 0 || index == 1 -> move(index, 3, 39, false)
        slots[0].stack != null && slots[1].stack != null -> if (index in 3 until 30) move(index, 30, 39, false) else move(index, 3, 30, false)
        else -> move(index, 0, 2, false)
    }
}

/** stonecutter: input, result and the selected recipe data slot. */
class StonecutterMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 1) {
    private var lastInput: Item? = null

    init {
        own(0, 20, 33, SlotSection.INPUT)
        result(1, 143, 33)
        playerBlock(8, 84)
        data[0] = -1
    }

    val selected get() = data[0]

    /** The stonecutter recipes whose input matches [stack], from the update-recipes packet. */
    fun recipes(stack: ItemStack? = slots[0].stack) = if (stack == null) emptyList() else session.player.items.recipes.stonecutter.filter { ItemRules.inIdSet(session, it.ingredients, stack) }

    override fun onSlotChanged(slot: Int) {
        if (slot != 0) return
        checkInputChanged()
    }

    override fun click(slotIndex: Int, button: Int, mode: Int) {
        super.click(slotIndex, button, mode)
        checkInputChanged()
    }

    private fun checkInputChanged() {
        val current = slots[0].stack?.item
        if (current != lastInput) {
            lastInput = current
            data[0] = -1
            slots[1].stack = null
        }
    }

    override fun clickButton(button: Int): Boolean {
        if (selected == button) return false
        val list = recipes()
        if (button !in list.indices) return false
        slots[1].stack = SlotDisplayResolver(session).first(list[button].result)
        setData(0, button)
        return true
    }

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        return when {
            index == 1 -> move(index, 2, 38, true)
            index == 0 -> move(index, 2, 38, false)
            recipes(stack).isNotEmpty() -> move(index, 0, 1, false)
            index in 2 until 29 -> move(index, 29, 38, false)
            else -> move(index, 2, 29, false)
        }
    }

    override fun canTakeForPickAll(slot: MenuSlot) = slot.index != 1
}

/** cartography_table: map, addition, result. */
class CartographyMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    init {
        own(0, 15, 15, SlotSection.INPUT) { ItemRules.has(session, it, ItemRules.MAP_ID) }
        own(1, 15, 52, SlotSection.SECOND_INPUT) { addition(it) }
        result(2, 145, 39)
        playerBlock(8, 84)
    }

    private fun addition(stack: ItemStack) = ItemRules.isItem(stack, ItemRules.PAPER) || ItemRules.isItem(stack, ItemRules.MAP) || ItemRules.isItem(stack, ItemRules.GLASS_PANE)

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        return when {
            index == 2 -> move(index, 3, 39, true)
            index == 0 || index == 1 -> move(index, 3, 39, false)
            ItemRules.has(session, stack, ItemRules.MAP_ID) -> move(index, 0, 1, false)
            addition(stack) -> move(index, 1, 2, false)
            index in 3 until 30 -> move(index, 30, 39, false)
            else -> move(index, 3, 30, false)
        }
    }

    override fun canTakeForPickAll(slot: MenuSlot) = slot.index != 2
}

/** enchantment: the item (one), the lapis, ten data slots: costs, seed, enchantment clues, level clues. */
class EnchantmentMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 10) {
    init {
        own(0, 15, 47, SlotSection.INPUT, limit = 1)
        own(1, 35, 47, SlotSection.INPUT, "container/slot/lapis_lazuli") { ItemRules.isItem(it, ItemRules.LAPIS) }
        playerBlock(8, 84)
        for (index in 4 until 10) data[index] = -1
    }

    fun cost(option: Int) = data[option]
    val seed get() = data[3]
    fun clue(option: Int) = data[4 + option]
    fun levelClue(option: Int) = data[7 + option]
    val lapis get() = slots[1].stack?.count ?: 0

    /** Whether option [option] is active (Animated widgets, enchantment table). */
    fun active(option: Int): Boolean {
        val cost = cost(option)
        return cost > 0 && ((lapis >= option + 1 && session.player.experienceCondition.level >= cost) || infiniteMaterials)
    }

    override fun clickButton(button: Int): Boolean {
        if (button !in 0 until 3) return false
        val level = button + 1
        if (lapis < level && !infiniteMaterials) return false
        val experience = session.player.experienceCondition.level
        if (cost(button) <= 0 || slots[0].stack == null || ((experience < level || experience < cost(button)) && !infiniteMaterials)) return false
        return true
    }

    override fun quickMove(index: Int): ItemStack? {
        val slot = slots[index]
        val stack = slot.stack ?: return null
        if (index == 0 || index == 1) return move(index, 2, 38, true)
        if (ItemRules.isItem(stack, ItemRules.LAPIS)) return move(index, 1, 2, true)
        val target = slots[0]
        if (target.stack != null || !target.mayPlace(stack)) return null
        target.stack = stack.with(count = 1)
        slot.stack = stack.with(count = stack.count - 1)
        return stack
    }
}

/** beacon: the payment slot and three data slots: levels, primary and secondary effect codes. */
class BeaconMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 3) {
    init {
        own(0, 136, 110, SlotSection.INPUT, limit = 1) { ItemRules.inTag(session, PAYMENT, it) }
        playerBlock(36, 137, 195)
    }

    val levels get() = data[0]

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        val payment = slots[0]
        return when {
            index == 0 -> move(index, 1, 37, true)
            payment.stack == null && payment.mayPlace(stack) && stack.count == 1 -> move(index, 0, 1, false)
            index in 1 until 28 -> move(index, 28, 37, false)
            index in 28 until 37 -> move(index, 1, 28, false)
            else -> move(index, 1, 37, false)
        }
    }

    companion object {
        val PAYMENT = minecraft("beacon_payment_items")
    }
}
