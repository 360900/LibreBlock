/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container.creative

import org.libreblock.data.container.stack.ItemStack

/** The selected tab's item list and its scroll state (inventory/containers creative rule 10). */
class CreativeGrid {
    var items: List<ItemStack?> = emptyList()
        private set
    var scroll = 0.0f

    val rows get() = (items.size + COLUMNS - 1) / COLUMNS - ROWS

    fun canScroll(tab: CreativeTabs) = tab.canScroll && items.size > COLUMNS * ROWS

    val startRow get() = maxOf((scroll * rows + 0.5f).toInt(), 0)

    operator fun get(column: Int, row: Int) = items.getOrNull(column + COLUMNS * (row + startRow))

    fun scroll(amount: Float) {
        scroll = (scroll - amount / rows).coerceIn(0.0f, 1.0f)
    }

    /** Replaces the list and resets the scroll (tab selection and typed search). */
    fun set(items: List<ItemStack?>) {
        this.items = items
        scroll = 0.0f
    }

    /** Replaces the list in place, keeping the start row (rule 10.7). */
    fun refresh(items: List<ItemStack?>) {
        val start = startRow
        this.items = items
        scroll = if (rows <= 0) 0.0f else (start.toFloat() / rows).coerceIn(0.0f, 1.0f)
    }

    companion object {
        const val COLUMNS = 9
        const val ROWS = 5
    }
}
