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
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.PlayerInventoryOps
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.item.behavior.ItemUseOutcome
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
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

    fun `local insertion merges into the selected slot, then the offhand, then backing 0 to 35`() {
        val session = createSession()
        val inventory = session.player.items.inventory
        val ops = PlayerInventoryOps(inventory)
        fun stone(count: Int) = ItemStack(session.registries.item[minecraft("stone")]!!, count)
        session.player.items.hotbar = 2
        inventory.setInventoryItem(0, stone(10))
        inventory.setInventoryItem(2, stone(63))
        inventory.setInventoryItem(40, stone(10))
        assertTrue(ops.insert(stone(3), false))
        assertEquals(inventory.getInventoryItem(2)?.count, 64)
        assertEquals(inventory.getInventoryItem(40)?.count, 12)
        assertEquals(inventory.getInventoryItem(0)?.count, 10)
    }

    fun `the bow finds ammo in every backing slot, armour included`() {
        val session = createSession()
        val inventory = session.player.items.inventory
        val bow = ItemStack(session.registries.item[minecraft("bow")]!!)
        val predictions = session.camera.interactions.use.predictions
        val arrow = session.registries.item[minecraft("arrow")]!!
        session.tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(minecraft("arrows") to Tag(setOf(arrow))))).unsafeCast())
        assertEquals(predictions.useItem(Hands.MAIN, bow), ItemUseOutcome.FAIL)
        inventory.setInventoryItem(39, ItemStack(arrow))
        assertNotEquals(predictions.useItem(Hands.MAIN, bow), ItemUseOutcome.FAIL)
    }

    fun `a damaged stack skips merging and takes the first empty slot`() {
        val session = createSession()
        val inventory = session.player.items.inventory
        val damaged = ItemStack(session.registries.item[minecraft("stone")]!!, components = ItemComponents(added = mapOf(minecraft("max_stack_size") to 4, minecraft("max_damage") to 10, minecraft("damage") to 2)))
        inventory.setInventoryItem(0, damaged)
        assertNull(inventory.add(damaged))
        assertEquals(inventory.getInventoryItem(0)?.count, 1)
        assertEquals(inventory.getInventoryItem(1), damaged)
    }

    fun `an armour slot locks by the prevent_armor_change effect, by Curse of Binding without enchantment data`() {
        val session = createSession()
        val inventory = createInventory(session) as PlayerInventory
        val slot = inventory.slots[PlayerInventory.ARMOR_OFFSET + 1]
        fun enchanted(id: String) = ItemStack(session.registries.item[minecraft("iron_chestplate")]!!, components = ItemComponents(added = mapOf(minecraft("enchantments") to mapOf("minecraft:$id" to 1))))
        session.registries.syncedData.remove(minecraft("enchantment"))
        inventory.items[6] = enchanted("binding_curse")
        assertFalse(slot.mayPickup())
        inventory.items[6] = enchanted("sticky")
        assertTrue(slot.mayPickup())

        session.registries.syncedData[minecraft("enchantment")] = mapOf(
            minecraft("binding_curse") to mapOf("effects" to emptyMap<String, Any>()),
            minecraft("sticky") to mapOf("effects" to mapOf("minecraft:prevent_armor_change" to emptyMap<String, Any>())),
        )
        inventory.items[6] = enchanted("binding_curse")
        assertTrue(slot.mayPickup())
        inventory.items[6] = enchanted("sticky")
        assertFalse(slot.mayPickup())
    }
}
