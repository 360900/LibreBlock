/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.recipes.book

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.stack.StackableItem

/** Item counts available to the recipe book (rule 19) and requirement matching (rule 21). */
class AvailableItems {
    val counts = LinkedHashMap<Item, Int>()

    fun clear() = counts.clear()

    operator fun get(item: Item) = counts[item] ?: 0

    /** Adds min(count, max stack size); [plain] stacks only count when undamaged, unenchanted and unnamed. */
    fun add(stack: ItemStack?, plain: Boolean) {
        if (stack == null || stack.count <= 0) return
        if (plain && !isPlain(stack)) return
        val max = stack.components.maxStackSize ?: (stack.item as? StackableItem)?.maxStackSize ?: 1
        counts[stack.item] = this[stack.item] + minOf(stack.count, max)
    }

    /** Each requirement takes one distinct unit of an item type its set contains; a type serves at most its count. */
    fun satisfies(requirements: List<Set<Item>>): Boolean {
        val assigned = HashMap<Item, MutableList<Int>>()
        for (index in requirements.indices) {
            if (!assign(requirements, index, assigned, HashSet())) return false
        }
        return true
    }

    private fun assign(requirements: List<Set<Item>>, index: Int, assigned: HashMap<Item, MutableList<Int>>, visited: MutableSet<Item>): Boolean {
        for (item in requirements[index]) {
            val count = this[item]
            if (count <= 0 || !visited.add(item)) continue
            val users = assigned.getOrPut(item) { ArrayList() }
            if (users.size < count) {
                users += index
                return true
            }
            for ((position, other) in users.withIndex()) {
                if (!assign(requirements, other, assigned, visited)) continue
                users[position] = index
                return true
            }
        }
        return false
    }

    companion object {

        fun isPlain(stack: ItemStack): Boolean {
            if ((stack.components.damage ?: 0) > 0) return false
            if (!stack.components.enchantments.isNullOrEmpty() || stack.enchanting.enchantments.isNotEmpty()) return false
            if ((stack.components[STORED_ENCHANTMENTS] as? Map<*, *>)?.isNotEmpty() == true) return false
            return stack.components.customName == null && stack.display.displayName == null
        }

        private val STORED_ENCHANTMENTS = minecraft("stored_enchantments")
    }
}
