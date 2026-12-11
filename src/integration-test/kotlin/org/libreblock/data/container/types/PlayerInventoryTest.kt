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

package org.libreblock.data.container.types

import org.libreblock.data.container.ContainerTestUtil.createInventory
import org.libreblock.data.container.TestItem1
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** Player inventory menu indices of inventory/containers: 5 head, 6 chest, 7 legs, 8 feet, 36 to 44 hotbar, 45 offhand. */
@Test(groups = ["container"], dependsOnGroups = ["block", "item", "item_stack"])
class PlayerInventoryTest {

    fun `armour and offhand menu indices`() {
        val session = createSession()
        val inventory = createInventory(session) as PlayerInventory
        for ((slot, index) in listOf(EquipmentSlots.HEAD to 5, EquipmentSlots.CHEST to 6, EquipmentSlots.LEGS to 7, EquipmentSlots.FEET to 8, EquipmentSlots.OFF_HAND to 45)) {
            val stack = ItemStack(TestItem1)
            inventory.items[index] = stack
            assertEquals(inventory[slot], stack, "$slot")
            assertEquals(inventory.equipment[slot], stack, "$slot")
        }
    }

    fun `set slot 6 of window 0 equips the chest and leaves the hotbar empty`() {
        val session = createSession()
        val inventory = createInventory(session) as PlayerInventory
        val chestplate = ItemStack(TestItem1)
        inventory.items[6] = chestplate
        assertEquals(inventory[EquipmentSlots.CHEST], chestplate)
        for (slot in 0 until PlayerInventory.HOTBAR_SLOTS) assertNull(inventory.getHotbarSlot(slot))
    }

    fun `menu index 38 is hotbar slot 2, not the chest`() {
        val session = createSession()
        val inventory = createInventory(session) as PlayerInventory
        val stack = ItemStack(TestItem1)
        inventory.items[38] = stack
        assertEquals(inventory.getHotbarSlot(2), stack)
        assertNull(inventory[EquipmentSlots.CHEST])
    }
}
