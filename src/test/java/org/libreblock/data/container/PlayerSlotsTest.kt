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

package org.libreblock.data.container

import org.junit.jupiter.api.Test
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** inventory/player-slots: index spaces and test vectors that need no session. */
class PlayerSlotsTest {

    @Test
    fun `player inventory menu slots to backing indices`() {
        assertEquals(listOf(39, 38, 37, 36, 9, 35, 0, 8, 40), listOf(5, 6, 7, 8, 9, 35, 36, 44, 45).map(PlayerSlots::backing))
        for (menu in 0..4) assertNull(PlayerSlots.backing(menu))
        assertNull(PlayerSlots.backing(46))
        for (backing in 0..40) assertEquals(backing, PlayerSlots.backing(PlayerSlots.menu(backing)!!))
        assertNull(PlayerSlots.menu(PlayerSlots.BODY))
        assertNull(PlayerSlots.menu(PlayerSlots.SADDLE))
        assertNull(PlayerSlots.menu(PlayerSlots.SIZE))
    }

    @Test
    fun `backing 20 in a generic 9x3 menu`() {
        assertEquals(1, PlayerSlots.row(20))
        assertEquals(2, PlayerSlots.column(20))
        assertEquals(38, PlayerSlots.slot(20, PlayerSlots.base(minecraft("generic_9x3"))!!))
        assertEquals(20, PlayerSlots.backing(38, 27))
    }

    @Test
    fun `backing hotbar 4 in each menu`() {
        assertEquals(41, PlayerSlots.slot(4, PlayerSlots.base(minecraft("crafting"))!!))
        assertEquals(85, PlayerSlots.slot(4, PlayerSlots.base(minecraft("generic_9x6"))!!))
        assertEquals(48, PlayerSlots.slot(4, PlayerSlots.horseBase(5)))
        assertEquals(40, PlayerSlots.menu(4))
        assertEquals(49, PlayerSlots.pickerSlot(4))
    }

    @Test
    fun `player block bounds`() {
        assertNull(PlayerSlots.backing(26, 27))
        assertEquals(9, PlayerSlots.backing(27, 27))
        assertEquals(35, PlayerSlots.backing(53, 27))
        assertEquals(0, PlayerSlots.backing(54, 27))
        assertEquals(8, PlayerSlots.backing(62, 27))
        assertNull(PlayerSlots.backing(63, 27))
        for (backing in 36 until PlayerSlots.SIZE) assertNull(PlayerSlots.slot(backing, 27))
    }

    @Test
    fun `menu layouts`() {
        val bases = mapOf(
            "generic_9x1" to 9, "generic_9x2" to 18, "generic_9x3" to 27, "generic_9x4" to 36, "generic_9x5" to 45, "generic_9x6" to 54, "generic_3x3" to 9,
            "jukebox" to 27, "anvil" to 3, "beacon" to 1, "blast_furnace" to 3, "brewing_stand" to 5, "crafting" to 10, "enchantment" to 2, "furnace" to 3,
            "grindstone" to 3, "hopper" to 5, "loom" to 4, "merchant" to 3, "shulker_box" to 27, "smithing" to 4, "smoker" to 3, "cartography_table" to 3, "stonecutter" to 2,
        )
        for ((name, base) in bases) {
            assertEquals(base, PlayerSlots.base(minecraft(name)), name)
            assertEquals(base + 36, PlayerSlots.size(minecraft(name)), name)
        }
        assertEquals(9, PlayerSlots.base(minecraft("crafter_3x3")))
        assertEquals(46, PlayerSlots.size(minecraft("crafter_3x3")))
        assertNull(PlayerSlots.base(minecraft("lectern")))
        assertEquals(1, PlayerSlots.size(minecraft("lectern")))
        assertNull(PlayerSlots.size(minecraft("unknown")))
        assertEquals(2, PlayerSlots.horseBase(0))
    }

    @Test
    fun `creative picker slots`() {
        assertEquals(listOf(5, 8, 9, 36, 45, null), listOf(0, 3, 4, 31, 40, 41).map(PlayerSlots::survivalMenu))
        assertEquals(listOf(39, 36, 9, 0, 40), listOf(0, 3, 4, 31, 40).map { PlayerSlots.backing(PlayerSlots.survivalMenu(it)!!) })
        for (slot in 45..53) {
            assertEquals(slot - 45, PlayerSlots.pickerBacking(slot))
            assertEquals(PlayerSlots.menu(slot - 45), PlayerSlots.pickerWire(slot))
        }
    }

    @Test
    fun `equipment slot index spaces`() {
        val table = listOf(
            listOf("mainhand", 0, 0, null, null, 98, 47, null),
            listOf("offhand", 5, 1, 40, 45, 99, 48, null),
            listOf("feet", 1, 2, 36, 8, 100, 52, 1),
            listOf("legs", 2, 3, 37, 7, 101, 51, 1),
            listOf("chest", 3, 4, 38, 6, 102, 50, 1),
            listOf("head", 4, 5, 39, 5, 103, 49, 1),
            listOf("body", 6, 6, 41, null, 105, 65, 1),
            listOf("saddle", 7, 7, 42, null, 106, 68, 1),
        )
        assertEquals(table, table.map { row -> EquipmentSlots.NAME_MAP[row[0]]!!.let { listOf(row[0], it.component, it.ordinal, it.backing, it.menu, it.command, it.breakEvent, it.limit) } })
        assertEquals(EquipmentSlots.VALUES.toList(), table.map { EquipmentSlots.NAME_MAP[it[0]] })
        for (slot in EquipmentSlots.VALUES) assertEquals(slot.menu, slot.backing?.let(PlayerSlots::menu))
    }

    @Test
    fun `equipment slot groups`() {
        val all = EquipmentSlots.VALUES
        assertEquals(11, EquipmentSlots.GROUPS.size)
        assertContentEquals(all, EquipmentSlots.GROUPS[0])
        assertContentEquals(arrayOf(EquipmentSlots.MAIN_HAND, EquipmentSlots.OFF_HAND), EquipmentSlots.GROUPS[3])
        assertContentEquals(arrayOf(EquipmentSlots.FEET, EquipmentSlots.LEGS, EquipmentSlots.CHEST, EquipmentSlots.HEAD, EquipmentSlots.BODY), EquipmentSlots.GROUPS[8])
        val single = mapOf(1 to EquipmentSlots.MAIN_HAND, 2 to EquipmentSlots.OFF_HAND, 4 to EquipmentSlots.FEET, 5 to EquipmentSlots.LEGS, 6 to EquipmentSlots.CHEST, 7 to EquipmentSlots.HEAD, 9 to EquipmentSlots.BODY, 10 to EquipmentSlots.SADDLE)
        for ((group, slot) in single) assertContentEquals(arrayOf(slot), EquipmentSlots.GROUPS[group])
    }

    @Test
    fun `command slot ids on a player with slot 2 selected`() {
        fun backing(id: Int) = PlayerSlots.commandBacking(id, 2)
        fun menu(id: Int) = PlayerSlots.commandMenu(id, 2)
        assertEquals(listOf(38, 6), listOf(backing(102), menu(102)))
        assertEquals(listOf(39, 38, 37, 36, 41), listOf(103, 102, 101, 100, 105).map(::backing))
        assertEquals(listOf(5, 6, 7, 8, null), listOf(103, 102, 101, 100, 105).map(::menu))
        assertEquals(listOf(6, 42), listOf(backing(6), menu(6)))
        assertEquals(listOf(19, 19), listOf(backing(19), menu(19)))
        assertEquals(listOf(40, 45), listOf(backing(99), menu(99)))
        assertEquals(listOf(2, 38), listOf(backing(98), menu(98)))
        assertEquals(listOf(12, 12), listOf(backing(12), menu(12)))
        assertEquals(listOf(42, null), listOf(backing(106), menu(106)))
        for (id in listOf(36, 53, 104, 200, 226, 300, 307, 499, 500, 504, 514)) assertNull(backing(id), "$id")
        assertEquals(499, PlayerSlots.CURSOR_COMMAND)
        assertEquals(listOf(1, 2, 3, 4), (500..503).map(::menu))
        for (id in listOf(36, 53, 104, 200, 300, 499, 504)) assertNull(menu(id), "$id")
        assertEquals(listOf(0, 26, null, null), listOf(200, 226, 199, 227).map(PlayerSlots::commandEnderChest))
    }
}
