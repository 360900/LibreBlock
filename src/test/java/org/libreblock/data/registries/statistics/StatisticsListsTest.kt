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

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.test.assertEquals

class StatisticsListsTest {

    @Test
    fun `tab bar at 960`() {
        assertEquals(124, StatisticsLists.tabWidth(960))
        assertEquals(294, StatisticsLists.tabBarX(960))
        assertEquals(340, StatisticsLists.rowLeft(960))
    }

    @Test
    fun `tab bar rounds up to even`() {
        assertEquals(listOf(122, 14), listOf(StatisticsLists.tabWidth(395), StatisticsLists.tabBarX(395)))
        assertEquals(listOf(124, 14), listOf(StatisticsLists.tabWidth(398), StatisticsLists.tabBarX(398)))
        assertEquals(listOf(124, 296), listOf(StatisticsLists.tabWidth(962), StatisticsLists.tabBarX(962)))
    }

    @Test
    fun `item columns`() {
        assertEquals(listOf(75, 115, 155, 195, 235, 275), (0..5).map { StatisticsLists.columnX(it) })
        assertEquals(listOf("mined", "broken", "crafted", "used", "picked_up", "dropped"), StatisticsLists.COLUMNS.map { it.first.path })
    }

    @Test
    fun `row colours`() {
        assertEquals(0xFFFFFFFF.toInt(), StatisticsLists.rowColor(0))
        assertEquals(0xFFBABABA.toInt(), StatisticsLists.rowColor(1))
    }

    private class Item(val name: String, val id: Int, val block: String?)

    @Test
    fun `column sorting cycles`() {
        val a = Item("A", 10, "a")
        val b = Item("B", 20, "b")
        val c = Item("C", 30, null)
        val values = mapOf(Pair(StatisticsLists.MINED, "a") to 0, Pair(StatisticsLists.MINED, "b") to 3, Pair(minecraft("used"), a) to 5, Pair(minecraft("used"), b) to 5, Pair(minecraft("used"), c) to 5)
        val value: (ResourceLocation, Any) -> Int = { type, key -> values[Pair(type, key)] ?: 0 }
        val sort = StatisticsLists.Sort()
        var rows = listOf(a, b, c)
        val orders: MutableList<String> = mutableListOf()
        fun click(column: Int) {
            sort.click(column)
            rows = sort.sort(rows, { item, it -> StatisticsLists.itemKey(it, item, item.block, value) }, Item::id)
            orders += rows.joinToString("") { it.name } + sort.direction
        }
        repeat(3) { click(0) }
        repeat(2) { click(3) }
        assertEquals(listOf("BAC-1", "CAB1", "CAB0", "CBA-1", "ABC1"), orders)
    }

    @Test
    fun `items need a positive value and drop air`() {
        val values = mapOf(Pair(minecraft("used"), "stick") to 1, Pair(minecraft("dropped"), "dirt") to -4, Pair(StatisticsLists.MINED, "wall_torch") to 2, Pair(StatisticsLists.MINED, "void") to 1, Pair(minecraft("crafted"), "air") to 3)
        val value: (ResourceLocation, Any) -> Int = { type, key -> values[Pair(type, key)] ?: 0 }
        val items = StatisticsLists.items(listOf("air", "dirt", "stick", "torch"), listOf("wall_torch", "void"), value, { mapOf("wall_torch" to "torch", "void" to "air")[it] }, "air")
        assertEquals(listOf("stick", "torch"), items)
        assertEquals(emptyList(), StatisticsLists.items(listOf("air", "dirt"), emptyList<String>(), value, { null }, "air"))
    }

    @Test
    fun `mobs need a positive kill or death`() {
        val values = mapOf(Pair(StatisticsLists.KILLED, "zombie") to 2, Pair(StatisticsLists.KILLED_BY, "skeleton") to 1, Pair(StatisticsLists.KILLED, "skeleton") to -3, Pair(StatisticsLists.KILLED, "cow") to -1)
        val value: (ResourceLocation, Any) -> Int = { type, key -> values[Pair(type, key)] ?: 0 }
        assertEquals(listOf("zombie", "skeleton"), StatisticsLists.mobs(listOf("cow", "zombie", "skeleton"), value))
        assertEquals(Pair("stat_type.minecraft.killed.none", 0xFF808080.toInt()), StatisticsLists.mobLine("killed", 0))
        assertEquals(Pair("stat_type.minecraft.killed", 0xFFBABABA.toInt()), StatisticsLists.mobLine("killed", -3))
        assertEquals(Pair("stat_type.minecraft.killed_by", 0xFFBABABA.toInt()), StatisticsLists.mobLine("killed_by", 1))
    }

    @Test
    fun `general list sorts by name`() {
        assertEquals("stat.minecraft.walk_one_cm", StatisticsLists.customKey("minecraft", "walk_one_cm"))
        assertEquals(listOf(2, 0, 1), StatisticsLists.general(listOf(0, 1, 2)) { listOf("b", "c", "B")[it] })
    }

    @Test
    fun `loading dots`() {
        assertEquals(listOf("O o o", "o O o", "o o O", "o O o", "O o o"), listOf(0L, 300L, 899L, 900L, 1200L).map { StatisticsLists.loadingDots(it) })
    }
}
