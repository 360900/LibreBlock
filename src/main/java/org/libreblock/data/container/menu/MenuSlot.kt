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

package org.libreblock.data.container.menu

import org.libreblock.data.container.ContainerItems
import org.libreblock.data.container.stack.ItemStack

/** A menu slot (spec inventory/containers): the item at [storage] of [items], drawn at ([x], [y]) relative to the image. */
open class MenuSlot(
    val items: ContainerItems,
    val storage: Int,
    val x: Int,
    val y: Int,
    val section: SlotSection,
    open val icon: String? = null,
    val limit: Int = MAX_STACK,
    private val place: (ItemStack) -> Boolean = { true },
) {
    var index = -1
        internal set

    open var stack: ItemStack?
        get() = items[storage]
        set(value) {
            items[storage] = value
        }

    open fun mayPlace(stack: ItemStack) = place(stack)
    open fun mayPickup() = true
    open val active: Boolean get() = true

    /** The container the slot belongs to; the Shift double-click collect stays within it. */
    var owner: SlotOwner = SlotOwner.Storage(items)

    /** The translation key of the slot's own narrated name, or null to use its group's name (ui/narration 28). */
    var narrationName: String? = null

    /** Hover highlighting with the mouse; only the crafter result slot refuses it (common rule 5). */
    open val hoverHighlight: Boolean get() = true

    /** Result slots draw their item without a holder (common rule 5). */
    open val holderless: Boolean get() = false

    /** How many of [stack] fit here; [most] is the limit of the item. */
    open fun maxStackSize(stack: ItemStack, most: Int = ItemRules.maxStackSize(stack)) = minOf(limit, most)

    fun allowModification() = mayPickup() && stack.let { it == null || mayPlace(it) }

    /** Removes up to [count] items, all or nothing for a slot that would not accept its own stack (click rule 10). */
    fun tryRemove(count: Int, decrement: Int): ItemStack? {
        val stack = stack ?: return null
        if (!mayPickup()) return null
        if (!allowModification() && decrement < stack.count) return null
        val taken = minOf(count, decrement)
        if (taken <= 0) return null
        return onTake(remove(taken))
    }

    /** Removes [count] items for a take and returns them; most result slots remove their whole stack. */
    protected open fun remove(count: Int): ItemStack {
        val stack = stack!!
        this.stack = stack.with(count = stack.count - count)
        return stack.with(count = count)!!
    }

    /** Runs after the player took [stack] from this slot; returns the stack the player receives. */
    open fun onTake(stack: ItemStack): ItemStack = stack

    /** Inserts up to [increment] items of [stack] and returns what is left; [most] is the limit of the item. */
    fun safeInsert(stack: ItemStack?, increment: Int = stack?.count ?: 0, most: Int? = null): ItemStack? {
        if (stack == null || !mayPlace(stack)) return stack
        val current = this.stack
        val count = minOf(increment, stack.count, maxStackSize(stack, most ?: ItemRules.maxStackSize(stack)) - (current?.count ?: 0))
        if (count <= 0) return stack
        if (current == null) {
            this.stack = stack.with(count = count)
        } else if (ItemRules.same(current, stack)) {
            this.stack = current.with(count = current.count + count)
        } else {
            return stack
        }
        return stack.with(count = stack.count - count)
    }

    override fun toString() = "Slot(index=$index, stack=$stack)"

    companion object {
        const val MAX_STACK = 99
    }
}
