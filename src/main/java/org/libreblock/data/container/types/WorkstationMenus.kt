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
import org.libreblock.data.container.Container
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.ResultSlot
import org.libreblock.data.container.ToldResult
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.map.MapItem
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.via.ViaTranslation

/** crafting: result 0, the 3 by 3 grid, the player block. */
class CraftingMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    init {
        repeatedResult(0, 124, 35, 1..9, holderless = true) { useGrid(1, 9) }
        for (row in 0 until 3) for (column in 0 until 3) own(1 + column + row * 3, 30 + column * 18, 17 + row * 18, SlotSection.INPUT)
        playerBlock(8, 84)
    }

    override val told = ToldResult(this, 0, 1..9)

    /** A shift-click goes into the grid only since 1.15, measured on 1.8.9, 1.11.2, 1.12.2, 1.14.4, 1.15.2 and 1.16.5. */
    private val fills get() = !ViaTranslation.older(session.connection, ProtocolVersion.v1_15)

    override fun quickMove(index: Int): ItemStack? = when (index) {
        0 -> moveResult(index, 10, 46)
        in 10 until 46 -> (if (fills) move(index, 1, 10, false) else null) ?: if (index < 37) move(index, 37, 46, false) else move(index, 10, 37, false)
        else -> move(index, 10, 46, false)
    }

    override fun canTakeForPickAll(slot: MenuSlot) = slot.index != 0
}

/** smithing: template, base, addition, result and the recipe-error data slot. */
class SmithingMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 1) {
    init {
        for ((index, set) in SETS.withIndex()) add(Input(index, 8 + index * 18) { ItemRules.inPropertySet(session, set, it) })
        result(3, 98, 48) { for (index in 0 until 3) slots[index].let { slot -> slot.stack = slot.stack?.let { it.with(count = it.count - 1) } } }
        playerBlock(8, 84)
    }

    val error get() = data[0] > 0

    /** Any change empties the result until the server sends its slot. */
    private inner class Input(index: Int, x: Int, place: (ItemStack) -> Boolean) : MenuSlot(items, index, x, 48, SlotSection.INPUT, place = place) {
        override var stack: ItemStack?
            get() = super.stack
            set(value) {
                val changed = value != super.stack
                super.stack = value
                if (changed) items[3] = null
            }
    }

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        return when {
            index == 3 -> moveResult(index, 4, 40, keep = false)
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

/** grindstone: two inputs that take damageable or enchanted items, and the result, which the client evaluates itself. */
class GrindstoneMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    init {
        add(Input(0, 19))
        add(Input(1, 40))
        result(2, 129, 34) { for (index in 0 until 2) slots[index].stack = null }
        playerBlock(8, 84)
    }

    private inner class Input(index: Int, y: Int) : MenuSlot(items, index, 49, y, SlotSection.INPUT, place = { accepts(it) }) {
        override var stack: ItemStack?
            get() = super.stack
            set(value) {
                super.stack = value
                items[2] = compute()
            }
    }

    private fun accepts(stack: ItemStack) = ItemRules.damageable(session, stack) || ItemRules.enchanted(session, stack)

    private fun compute(): ItemStack? {
        val first = items[0]
        val second = items[1]
        val input = first ?: second ?: return null
        if (input.count > 1 || (second?.count ?: 0) > 1) return null
        if (first == null || second == null) return if (ItemRules.enchanted(session, input)) strip(input, input.components, enchantments(input), 1) else null
        if (first.item != second.item) return null
        if (!ItemRules.damageable(session, first)) return if (ItemRules.maxStackSize(first) > 1 && ItemRules.same(first, second)) strip(first, first.components, enchantments(first), 2) else null
        val max = maxOf(int(first, ItemRules.MAX_DAMAGE), int(second, ItemRules.MAX_DAMAGE))
        val damage = max - (durability(first) + durability(second) + max * 5 / 100)
        val components = ItemRules.with(session, first.item, ItemRules.with(session, first.item, first.components, ItemRules.MAX_DAMAGE, max), ItemRules.DAMAGE, maxOf(damage, 0))
        return strip(first, components, enchantments(first)?.let { enchantments(second).orEmpty() + it }, 1)
    }

    /** [stack] with [components], only the curses of [enchantments] and the repair cost of as many anvil uses; a book left without any becomes a plain one. A removed list (null) stays removed. */
    private fun strip(stack: ItemStack, components: ItemComponents, enchantments: Map<Int, Int>?, count: Int): ItemStack? {
        val curses = enchantments?.filterKeys { session.tags.isIn(ENCHANTMENT, CURSE, session.registries.enchantment.getOrNull(it)) }
        val list = listType(stack)
        val plain = list == ItemRules.STORED_ENCHANTMENTS && curses.isNullOrEmpty()
        val item = if (plain) session.registries.item[ItemRules.BOOK]!! else stack.item
        val next = when {
            plain -> (components.added - list).entries.fold(ItemComponents(removed = ItemDefaults.of(item, session.registries).keys.intersect(components.removed))) { next, (type, value) -> ItemRules.with(session, item, next, type, value) }
            curses == null -> components
            else -> ItemRules.with(session, item, components, list, curses)
        }
        return ItemStackUtil.of(item, count, session, ItemRules.with(session, item, next, ItemRules.REPAIR_COST, (1 shl minOf(curses?.size ?: 0, 31)) - 1))
    }

    private fun listType(stack: ItemStack) = if (ItemRules.isItem(stack, ItemRules.ENCHANTED_BOOK)) ItemRules.STORED_ENCHANTMENTS else ItemRules.ENCHANTMENTS

    @Suppress("UNCHECKED_CAST")
    private fun enchantments(stack: ItemStack) = ItemRules.component(session, stack, listType(stack)) as? Map<Int, Int>

    private fun int(stack: ItemStack, type: ResourceLocation) = (ItemRules.component(session, stack, type) as? Number)?.toInt() ?: 0
    private fun durability(stack: ItemStack) = maxOf(int(stack, ItemRules.MAX_DAMAGE), 0).let { it - int(stack, ItemRules.DAMAGE).coerceIn(0, it) }

    override fun quickMove(index: Int): ItemStack? = when {
        index == 2 -> moveResult(index, 3, 39, keep = false)
        index == 0 || index == 1 -> move(index, 3, 39, false)
        slots[0].stack != null && slots[1].stack != null -> if (index in 3 until 30) move(index, 30, 39, false) else move(index, 3, 30, false)
        else -> move(index, 0, 2, false)
    }

    companion object {
        private val ENCHANTMENT = minecraft("enchantment")
        private val CURSE = minecraft("curse")
    }
}

/** stonecutter: input, result and the selected recipe data slot; only the server computes the result. */
class StonecutterMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 1) {
    private var lastInput: Item? = null

    init {
        own(0, 20, 33, SlotSection.INPUT)
        repeatedResult(1, 143, 33, 0..0) {
            val input = slots[0].stack
            slots[0].stack = input?.with(count = input.count - 1)
        }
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

    override fun onClose() {
        slots[1].stack = null
    }

    override fun clickButton(button: Int): Boolean {
        if (selected == button) return false
        if (button !in recipes().indices) return false
        setData(0, button)
        slots[1].stack = null
        return true
    }

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        return when {
            index == 1 -> moveResult(index, 2, 38)
            index == 0 -> move(index, 2, 38, false)
            recipes(stack).isNotEmpty() -> move(index, 0, 1, false)
            index in 2 until 29 -> move(index, 29, 38, false)
            else -> move(index, 2, 29, false)
        }
    }

    override fun canTakeForPickAll(slot: MenuSlot) = slot.index != 1
}

/** cartography_table: map, addition, result; the client never computes the result, it only clears it and takes it (gaps-10 Part 2). */
class CartographyMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    init {
        add(Input(0, 15, SlotSection.INPUT) { ItemRules.has(session, it, ItemRules.MAP_ID) })
        add(Input(1, 52, SlotSection.SECOND_INPUT) { addition(it) })
        add(object : ResultSlot(items, 2, 145, 39) {
            override var stack: ItemStack?
                get() = super.stack
                set(value) {
                    super.stack = value
                    clearResult()
                }

            override fun onTake(stack: ItemStack): ItemStack {
                useInputs()
                return postProcess(stack)
            }
        })
        playerBlock(8, 84)
    }

    private inner class Input(index: Int, y: Int, section: SlotSection, place: (ItemStack) -> Boolean) : MenuSlot(items, index, 15, y, section, place = place) {
        override var stack: ItemStack?
            get() = super.stack
            set(value) {
                super.stack = value
                clearResult()
            }
    }

    private fun addition(stack: ItemStack) = ItemRules.isItem(stack, ItemRules.PAPER) || ItemRules.isItem(stack, ItemRules.MAP) || ItemRules.isItem(stack, ItemRules.GLASS_PANE)

    /** Statement 8: a result with an empty map or addition slot is emptied. */
    private fun clearResult() {
        if (items[2] != null && (items[0] == null || items[1] == null)) items[2] = null
    }

    override fun onClose() {
        items[2] = null
    }

    /** Statement 9.2: one item of the map slot and one of the addition slot, for every operation. */
    private fun useInputs() {
        for (index in 0..1) slots[index].stack?.let { slots[index].stack = it.with(count = it.count - 1) }
    }

    override fun onSlotChanged(slot: Int) {
        if (slot in 0..2) clearResult()
    }

    override fun click(slotIndex: Int, button: Int, mode: Int) {
        val clone = mode == CLONE && slotIndex == 2 && floating == null
        super.click(slotIndex, button, mode)
        if (clone) floating = floating?.let { postProcess(it) }
    }

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        return when {
            index == 2 -> {
                val result = postProcess(stack)
                slots[2].stack = result
                val left = moveTo(result, 3, 39, true)
                if (left?.count == result.count) return null
                slots[2].stack = left
                useInputs()
                result
            }
            index == 0 || index == 1 -> move(index, 3, 39, false)
            ItemRules.has(session, stack, ItemRules.MAP_ID) -> move(index, 0, 1, false)
            addition(stack) -> move(index, 1, 2, false)
            index in 3 until 30 -> move(index, 30, 39, false)
            else -> move(index, 3, 30, false)
        }
    }

    override fun canTakeForPickAll(slot: MenuSlot) = slot.index != 2

    companion object {
        val MAP_POST_PROCESSING = minecraft("map_post_processing")
        private val MAP_ID_ITEMS = MapItem.FACTORIES.map { it.identifier }.toSet()

        /** Statement 9.3: a map id item loses `minecraft:map_post_processing`; its map id stays and any other item keeps the component. */
        fun postProcess(stack: ItemStack): ItemStack {
            if (stack.item.identifier !in MAP_ID_ITEMS || MAP_POST_PROCESSING !in stack.components.added) return stack
            return stack.copy(components = stack.components.copy(added = stack.components.added - MAP_POST_PROCESSING))
        }
    }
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
