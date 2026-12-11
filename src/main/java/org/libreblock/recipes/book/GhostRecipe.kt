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

import org.libreblock.data.container.Container
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.container.types.FurnaceMenu
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.RecipeDisplay

/** Ghost slots of one place-ghost-recipe reply (rules 38 to 40): menu slot to resolved stacks. */
class GhostRecipe(val windowId: Int, val result: Int, val slots: Map<Int, List<ItemStack?>>) {

    companion object {

        /** The ghost recipe of [display] in [container]'s recipe book menu; a display resolving to no stack makes no ghost slot. */
        fun of(session: PlaySession, container: Container, display: RecipeDisplay): GhostRecipe? {
            val menu = RecipeBookMenu.of(container) ?: return null
            val resolver = SlotDisplayResolver(session)
            val slots = LinkedHashMap<Int, List<ItemStack?>>()
            for ((slot, cell) in GhostRecipePlacement.cells(display, menu.type, menu.width, menu.height, container[1] == null)) {
                val stacks = resolver.resolve(cell)
                if (stacks.isNotEmpty()) slots[slot] = stacks
            }
            return GhostRecipe(container.id, if (menu.type.furnace) 2 else 0, slots)
        }
    }
}

/** The book type and crafting grid of a recipe-book screen's menu (rule 11). */
data class RecipeBookMenu(val type: RecipeBookTypes, val width: Int, val height: Int) {

    /** Crafting slots: grid and result of a crafting book, slots 0 to 2 of a furnace book. */
    fun isCraftingSlot(slot: Int) = if (type.furnace) slot in 0..2 else slot in 0..width * height

    companion object {

        fun of(container: Container?): RecipeBookMenu? = when (container) {
            is PlayerInventory -> RecipeBookMenu(RecipeBookTypes.CRAFTING, 2, 2)
            is CraftingMenu -> RecipeBookMenu(RecipeBookTypes.CRAFTING, 3, 3)
            is FurnaceMenu -> RecipeBookMenu(RecipeBookTypes.entries[container.kind.book], 1, 1)
            else -> null
        }
    }
}
