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

import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.*
import org.testng.annotations.Test

/** Taking a crafting result uses the grid on the client. */
@Test(groups = ["container"])
class CraftingTakeTest {
    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY) = ItemStack(registries.item[minecraft(name)]!!, count, components = components)
    private fun PlaySession.crafting() = CraftingMenu(this, ContainerTestUtil.menuType("crafting"), null, 1)
    private fun Container.contents(slots: IntRange) = slots.map { slot -> this[slot]?.let { it.item.identifier.path to it.count } }

    fun `the cake leaves three buckets in their cells`() {
        val s = createSession()
        val menu = s.crafting()
        for (slot in 1..3) menu.setItem(slot, s.item("milk_bucket"))
        for ((slot, name) in listOf(4 to "sugar", 5 to "egg", 6 to "sugar", 7 to "wheat", 8 to "wheat", 9 to "wheat")) menu.setItem(slot, s.item(name, 2))
        menu.setItem(0, s.item("cake"))
        menu.click(0, 0, Container.PICKUP)
        assertEquals(menu.floating, s.item("cake"))
        assertNull(menu[0])
        assertEquals(menu.contents(1..9), List(3) { "bucket" to 1 } + listOf("sugar" to 1, "egg" to 1, "sugar" to 1, "wheat" to 1, "wheat" to 1, "wheat" to 1))
        assertTrue((10..45).all { menu[it] == null })
    }

    fun `a leftover of a cell that is not empty goes to the inventory`() {
        val s = createSession()
        val menu = s.crafting()
        menu.setItem(5, s.item("honey_bottle", 2))
        menu.setItem(6, s.item("honey_bottle"))
        menu.setItem(0, s.item("sugar", 3))
        menu.click(0, 0, Container.PICKUP)
        assertEquals(menu.contents(1..9), listOf(null, null, null, null, "honey_bottle" to 1, "glass_bottle" to 1, null, null, null))
        assertEquals((10..45).mapNotNull { menu[it] }, listOf(s.item("glass_bottle")))
    }

    fun `leftovers that do not fit are dropped`() {
        val s = createSession()
        val dropped = ArrayList<ItemStack>()
        val menu = object : Container(s, ContainerTestUtil.menuType("crafting"), null, 1) {
            init {
                result(0, 0, 0) { useGrid(1, 1) }
                own(1, 0, 0, SlotSection.INPUT)
                playerBlock(0, 0)
            }

            override fun drop(stack: ItemStack) {
                dropped += stack
            }
        }
        for (slot in 2..37) menu.setItem(slot, s.item("stone", 64))
        s.player.items.inventory.setItem(45, s.item("stone", 64))
        menu.setItem(1, s.item("lava_bucket", 2))
        menu.setItem(0, s.item("stone"))
        menu.click(0, 0, Container.PICKUP)
        assertEquals(menu[1], s.item("lava_bucket"))
        assertEquals(dropped, listOf(s.item("bucket")))
    }

    fun `only the fixed leftovers stay, whatever the recipe keeps`() {
        val s = createSession()
        for ((name, left) in listOf("water_bucket" to "bucket", "lava_bucket" to "bucket", "milk_bucket" to "bucket", "dragon_breath" to "glass_bottle", "honey_bottle" to "glass_bottle", "written_book" to null, "white_banner" to null, "potion" to null)) {
            val menu = s.crafting()
            menu.setItem(1, s.item(name))
            menu.setItem(0, s.item("stone"))
            menu.click(0, 0, Container.PICKUP)
            assertEquals(menu[1], left?.let { s.item(it) }, name)
        }
    }

    fun `quick move, drop key and the player grid use the grid once per craft`() {
        val s = createSession()
        val inventory = s.player.items.inventory
        for ((mode, button) in listOf(Container.QUICK_MOVE to 0, Container.THROW to 1, Container.THROW to 0, Container.PICKUP to 0)) {
            inventory.clear()
            inventory.floating = null
            inventory.setItem(4, s.item("oak_log", 3))
            inventory.setItem(0, s.item("oak_planks", 4))
            inventory.click(0, button, mode)
            assertEquals(inventory[4]?.count, 2, "$mode $button")
        }
        // a taken result stays empty, a changed grid does not clear one
        assertNull(inventory[0])
        inventory.setItem(0, s.item("oak_planks", 4))
        inventory.setItem(4, null)
        assertEquals(inventory[0]?.count, 4)
    }

    fun `a swap key takes the whole result only into an empty slot`() {
        for (button in listOf(0, Container.OFFHAND_BUTTON)) {
            val s = createSession()
            val menu = s.crafting()
            val inventory = s.player.items.inventory
            menu.setItem(1, s.item("oak_log", 2))
            menu.setItem(0, s.item("oak_planks", 4))
            inventory.setInventoryItem(button, s.item("stone"))
            menu.click(0, button, Container.SWAP)
            assertEquals(inventory.getInventoryItem(button), s.item("stone"))
            assertEquals(menu.contents(0..1), listOf("oak_planks" to 4, "oak_log" to 2))

            inventory.setInventoryItem(button, null)
            menu.click(0, button, Container.SWAP)
            assertEquals(inventory.getInventoryItem(button), s.item("oak_planks", 4))
            assertEquals(menu.contents(0..1), listOf(null, "oak_log" to 1))
        }
    }

    fun `the leftover of a swap sees the result in the hotbar`() {
        val s = createSession()
        val menu = s.crafting()
        val inventory = s.player.items.inventory
        menu.setItem(1, s.item("honey_bottle", 2))
        menu.setItem(0, s.item("sugar", 3))
        menu.click(0, 0, Container.SWAP)
        assertEquals(inventory.getInventoryItem(0), s.item("sugar", 3))
        assertEquals(inventory.getInventoryItem(1), s.item("glass_bottle"))
        assertEquals(menu[1], s.item("honey_bottle"))
    }
}
