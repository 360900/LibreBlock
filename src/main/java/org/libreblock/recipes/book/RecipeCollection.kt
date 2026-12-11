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

import org.libreblock.data.registries.item.items.Item
import org.libreblock.protocol.protocol.buffers.play.FurnaceRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.RecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapedRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay

/** One known recipe book entry; [requirements] is null for special recipes (rule 21). */
data class RecipeBookEntry(
    val id: Int,
    val display: RecipeDisplay,
    val group: Int? = null,
    val category: RecipeBookCategories?,
    val requirements: List<Set<Item>>? = emptyList(),
)

/** Entries sharing a category and group (rule 7), with the selection of the book that last updated it (rule 20). */
class RecipeCollection(val entries: List<RecipeBookEntry>) {
    private val selected = HashSet<Int>()
    private val craftable = HashSet<Int>()

    fun update(items: AvailableItems, type: RecipeBookTypes, width: Int, height: Int) {
        selected.clear()
        craftable.clear()
        for (entry in entries) {
            if (!selects(entry.display, type, width, height)) continue
            selected += entry.id
            if (entry.requirements != null && items.satisfies(entry.requirements)) craftable += entry.id
        }
    }

    fun isSelected(entry: RecipeBookEntry) = entry.id in selected
    fun isCraftable(entry: RecipeBookEntry) = entry.id in craftable

    val hasSelected get() = selected.isNotEmpty()
    val hasCraftable get() = craftable.isNotEmpty()

    /** The entries a button or the filter shows: selected, and craftable while [filtering]. */
    fun shown(filtering: Boolean) = entries.filter { it.id in selected && (!filtering || it.id in craftable) }

    /** Overlay order (inventory/containers Recipe book rule 8): craftable selected, then uncraftable selected unless filtering. */
    fun overlay(filtering: Boolean): List<RecipeBookEntry> {
        val craftable = entries.filter { it.id in selected && it.id in this.craftable }
        if (filtering) return craftable
        return craftable + entries.filter { it.id in selected && it.id !in this.craftable }
    }

    companion object {

        fun selects(display: RecipeDisplay, type: RecipeBookTypes, width: Int, height: Int): Boolean = when {
            type.furnace -> display is FurnaceRecipeDisplay
            display is ShapedRecipeDisplay -> display.width <= width && display.height <= height
            display is ShapelessRecipeDisplay -> display.ingredients.size <= width * height
            else -> false
        }
    }
}
