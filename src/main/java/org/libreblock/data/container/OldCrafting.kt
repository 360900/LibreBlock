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

package org.libreblock.data.container

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.protocol.via.OldRecipes
import org.libreblock.protocol.via.ViaTranslation

/** What one craft leaves in the grid on servers before 1.17, which do not tell it. */
internal class OldCrafting(private val container: Container) {
    private val connection = container.session.connection

    /** Leftovers of a stack go to the inventory, also those of the same kind, and a stack without items stays one. */
    private val early = ViaTranslation.older(connection, ProtocolVersion.v1_9)

    private val listed = ViaTranslation.older(connection, ProtocolVersion.v1_13)

    /** A grid without a recipe is used in another way. */
    private val lookedUp = early || listed && !ViaTranslation.older(connection, ProtocolVersion.v1_11)

    fun use(cells: IntRange) {
        val grid = container.stacks(cells)
        val match = if (listed) OldRecipes.match(container.session, grid) else null
        val original = if (listed) match?.kept ?: -1 else original(grid)
        val unknown = lookedUp && match == null
        for ((index, stack) in grid.withIndex()) {
            val slot = container.slots[cells.first + index]
            if (stack == null) continue
            if (unknown || early && index == original && stack.item.identifier == WRITTEN_BOOK) {
                slot.stack = itself(stack)
                continue
            }
            val rest = stack.with(count = stack.count - 1)
            slot.stack = rest
            val leftover = (if (index == original) stack.counted(1) else container.leftover(stack)?.let { OldRecipes.known(container.session, it) }) ?: continue
            when {
                rest == null -> slot.stack = leftover
                !early && ItemRules.same(rest, leftover) -> slot.stack = rest.with(count = rest.count + 1)
                else -> container.give(leftover)
            }
        }
    }

    /** Since 1.13 the server tells the recipes, but not which copies: the cell of the written book or banner that stays, -1 in any other grid. */
    private fun original(grid: List<ItemStack?>): Int {
        val items = grid.filterNotNull()
        if (items.size < 2) return -1
        val book = grid.indexOfFirst { it?.item?.identifier == WRITTEN_BOOK }
        if (book >= 0) return if (items.count { it.item.identifier == WRITABLE_BOOK } == items.size - 1) book else -1
        if (items.size != 2 || !ItemRules.banner(items[0]) || items[0].item != items[1].item || items.count(::patterned) != 1) return -1
        return grid.indexOfFirst { it != null && patterned(it) }
    }

    private fun patterned(banner: ItemStack) = (ItemData[banner, "minecraft:banner_patterns"] as? Collection<*>)?.isNotEmpty() == true

    /** What becomes of a [stack] that is its own leftover: a copied book before 1.9, and everything in a grid that makes nothing as far as the client knows. */
    private fun itself(stack: ItemStack): ItemStack? {
        if (!early) return stack.with(count = 2 * (stack.count - 1))
        if (stack.count <= 1) return stack
        return stack.counted(container.give(stack.counted(stack.count - 1)))
    }

    private companion object {
        val WRITTEN_BOOK = minecraft("written_book")
        val WRITABLE_BOOK = minecraft("writable_book")
    }
}
