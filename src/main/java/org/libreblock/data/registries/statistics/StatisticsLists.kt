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

package org.libreblock.data.registries.statistics

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** Layout, contents and sorting of the statistics screen lists (spec ui/advancements-stats statements 33 to 39). */
object StatisticsLists {
    val MINED = minecraft("mined")
    val KILLED = minecraft("killed")
    val KILLED_BY = minecraft("killed_by")
    val CUSTOM = minecraft("custom")

    /** Item list columns: statistic type and its header icon. */
    val COLUMNS = listOf(
        MINED to "statistics/block_mined",
        minecraft("broken") to "statistics/item_broken",
        minecraft("crafted") to "statistics/item_crafted",
        minecraft("used") to "statistics/item_used",
        minecraft("picked_up") to "statistics/item_picked_up",
        minecraft("dropped") to "statistics/item_dropped",
    )
    val ITEM_COLUMNS = COLUMNS.drop(1).map { it.first }

    const val ROW_WIDTH = 280

    private fun ceilEven(value: Int) = value + (value and 1)

    private fun tabsWidth(guiWidth: Int) = minOf(400, guiWidth) - 28

    fun tabWidth(guiWidth: Int) = ceilEven(tabsWidth(guiWidth) / 3)

    fun tabBarX(guiWidth: Int) = ceilEven((guiWidth - tabsWidth(guiWidth)) / 2)

    fun rowLeft(guiWidth: Int) = guiWidth / 2 - ROW_WIDTH / 2

    fun columnX(column: Int) = 75 + 40 * column

    fun rowColor(index: Int) = if (index % 2 == 0) 0xFFFFFFFF.toInt() else SHADED

    const val SHADED = 0xFFBABABA.toInt()
    const val NONE = 0xFF808080.toInt()

    /** Translation key and colour of a mob row's kill or killed-by line for [value] (statement 39). */
    fun mobLine(type: String, value: Int) = if (value == 0) Pair("stat_type.minecraft.$type.none", NONE) else Pair("stat_type.minecraft.$type", SHADED)

    /** Translation key of a custom statistic's name. */
    fun customKey(namespace: String, path: String) = "stat.$namespace.$path"

    /** Sorts custom statistics by their localized name in UTF-16 order. */
    fun <T> general(statistics: Iterable<T>, name: (T) -> String) = statistics.map { it to name(it) }.sortedBy { it.second }.map { it.first }

    /** Loading dots frame at [millis] (ui/widgets statement 88). */
    fun loadingDots(millis: Long) = DOTS[((millis / 300) % 4).toInt()]

    private val DOTS = arrayOf("O o o", "o O o", "o o O", "o O o")

    /** Items with a positive item statistic or whose block was mined, without air, in the order of [items]. */
    fun <I : Any, B : Any> items(items: Iterable<I>, blocks: Iterable<B>, value: (ResourceLocation, Any) -> Int, itemOf: (B) -> I?, air: I?): List<I> {
        val included: MutableSet<I> = HashSet()
        for (item in items) if (ITEM_COLUMNS.any { value(it, item) > 0 }) included += item
        for (block in blocks) if (value(MINED, block) > 0) itemOf(block)?.let { included += it }
        air?.let { included -= it }
        return items.filter { it in included }
    }

    /** Sort key of an item in [column]: its block's mined value (-1 without a block) or the item statistic of the column. */
    fun itemKey(column: Int, item: Any, block: Any?, value: (ResourceLocation, Any) -> Int) = if (column == 0) block?.let { value(MINED, it) } ?: -1 else value(COLUMNS[column].first, item)

    fun <T : Any> mobs(types: Iterable<T>, value: (ResourceLocation, Any) -> Int) = types.filter { value(KILLED, it) > 0 || value(KILLED_BY, it) > 0 }

    /** Column sort state of the item list: no column and direction 0, or a column sorted descending (-1) or ascending (+1). */
    class Sort {
        var column: Int? = null
            private set
        var direction = 0
            private set

        fun click(column: Int) {
            when {
                column != this.column -> {
                    this.column = column
                    direction = -1
                }

                direction == -1 -> direction = 1
                else -> {
                    this.column = null
                    direction = 0
                }
            }
        }

        /** Stable sort of [rows] by the column key, ties broken by [id]; without a column the order stays. */
        fun <T> sort(rows: List<T>, key: (T, Int) -> Int, id: (T) -> Int): List<T> {
            val column = column ?: return rows
            return rows.sortedWith { a, b ->
                val first = key(a, column)
                val second = key(b, column)
                if (first != second) direction * first.compareTo(second) else direction * id(a).compareTo(id(b))
            }
        }
    }
}
