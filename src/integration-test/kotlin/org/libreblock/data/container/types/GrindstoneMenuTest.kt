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

import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["container"])
class GrindstoneMenuTest {
    private fun grindstone(): GrindstoneMenu {
        val s = createSession()
        val enchantment = minecraft("enchantment")
        s.tags = SyncedRegistryCollector().apply {
            addEntries(enchantment, listOf("sharpness", "vanishing_curse", "binding_curse").map { minecraft(it) to mapOf("supported_items" to "#minecraft:swords", "max_level" to 5, "anvil_cost" to 1) })
            addTags(mapOf(enchantment to mapOf(minecraft("curse") to intArrayOf(CURSE, BINDING))))
        }.finish(s.registries, TagManager(), KnownPackRepository.EMPTY, emptySet(), strict = false)
        val menu = GrindstoneMenu(s, ContainerTestUtil.menuType("grindstone"), null, 2)
        s.player.items.containers[2] = menu
        s.player.items.opened = menu
        return menu
    }

    private fun GrindstoneMenu.stack(name: String, vararg components: Pair<String, Any?>, count: Int = 1) =
        ItemStackUtil.of(session.registries.item[minecraft(name)]!!, count, session, ItemComponents(added = components.associate { (type, value) -> minecraft(type) to value }))!!

    private fun GrindstoneMenu.put(first: ItemStack?, second: ItemStack? = null): ItemStack? {
        setItem(0, first)
        setItem(1, second)
        return this[2]
    }

    private fun GrindstoneMenu.int(type: String) = (ItemRules.component(session, this[2]!!, minecraft(type)) as? Number)?.toInt() ?: 0
    private fun GrindstoneMenu.enchantments(type: String = "enchantments") = (ItemRules.component(session, this[2]!!, minecraft(type)) as? Map<*, *>).orEmpty()

    private fun damage(item: String, first: Int, second: Int): Int {
        val menu = grindstone()
        assertNotNull(menu.put(menu.stack(item, "damage" to first), menu.stack(item, "damage" to second)))
        return menu.int("damage")
    }

    fun `a single input without an enchantment gives nothing`() {
        val menu = grindstone()
        assertNull(menu.put(menu.stack("iron_sword", "damage" to 100)))
        assertNull(menu.put(null, menu.stack("iron_sword", "damage" to 100)))
    }

    fun `a single enchanted input loses its enchantments in either slot`() {
        for (slot in 0..1) {
            val menu = grindstone()
            val sword = menu.stack("iron_sword", "damage" to 100, "enchantments" to mapOf(SHARPNESS to 3), "repair_cost" to 7)
            menu.setItem(slot, sword)
            assertEquals(menu[2]!!.components.added, mapOf(minecraft("damage") to 100))
            assertTrue(menu[2]!!.enchanting.enchantments.isEmpty())
            assertEquals(menu.int("repair_cost"), 0)
        }
    }

    fun `curses stay and set the repair cost`() {
        val menu = grindstone()
        menu.put(menu.stack("iron_sword", "enchantments" to mapOf(SHARPNESS to 3, CURSE to 1)))
        assertEquals(menu.enchantments(), mapOf(CURSE to 1))
        assertEquals(menu.int("repair_cost"), 1)
        menu.put(menu.stack("iron_sword", "enchantments" to mapOf(CURSE to 1, BINDING to 1)))
        assertEquals(menu.enchantments(), mapOf(CURSE to 1, BINDING to 1))
        assertEquals(menu.int("repair_cost"), 3)
    }

    fun `enchanted books`() {
        val menu = grindstone()
        menu.put(menu.stack("enchanted_book", "stored_enchantments" to mapOf(SHARPNESS to 3), "custom_name" to "X"))
        assertEquals(menu[2]!!.item.identifier, minecraft("book"))
        assertEquals(menu[2]!!.components, ItemComponents(added = mapOf(minecraft("custom_name") to "X")))
        assertEquals(menu.int("repair_cost"), 0)

        val dull = menu.stack("enchanted_book", "stored_enchantments" to mapOf(SHARPNESS to 3)).let { it.copy(components = it.components.copy(removed = setOf(minecraft("enchantment_glint_override")))) }
        menu.put(dull)
        assertEquals(menu[2]!!.components, ItemComponents.EMPTY)

        menu.put(menu.stack("enchanted_book", "stored_enchantments" to mapOf(SHARPNESS to 3, CURSE to 1)))
        assertEquals(menu[2]!!.item.identifier, minecraft("enchanted_book"))
        assertEquals(menu.enchantments("stored_enchantments"), mapOf(CURSE to 1))
        assertEquals(menu.int("repair_cost"), 1)

        val book = menu.stack("enchanted_book", "stored_enchantments" to mapOf(SHARPNESS to 3))
        assertNull(menu.put(book, book))
        assertNull(menu.put(book, menu.stack("enchanted_book", "stored_enchantments" to mapOf(CURSE to 1))))
    }

    fun `stored enchantments on another item are accepted and stay`() {
        val menu = grindstone()
        val stick = menu.stack("stick", "stored_enchantments" to mapOf(SHARPNESS to 3))
        assertTrue(menu.slots[0].mayPlace(stick))
        menu.put(stick)
        assertEquals(menu.enchantments("stored_enchantments"), mapOf(SHARPNESS to 3))
    }

    fun `two damageable items are repaired`() {
        assertEquals(damage("iron_sword", 200, 100), 38)
        assertEquals(damage("iron_sword", 0, 0), 0)
        assertEquals(damage("iron_sword", 240, 245), 223)
        assertEquals(damage("diamond_pickaxe", 1500, 1561), 1422)
        assertEquals(damage("shears", 100, 200), 51)
        assertEquals(damage("bow", 300, 380), 277)

        val menu = grindstone()
        menu.put(menu.stack("iron_sword", "max_damage" to 100, "damage" to 50), menu.stack("iron_sword", "damage" to 200))
        assertEquals(menu.int("max_damage"), 250)
        assertEquals(menu.int("damage"), 138)
        assertNull(menu.put(menu.stack("iron_sword"), menu.stack("diamond_sword")))
    }

    fun `enchantments of the second input are merged into the first`() {
        val menu = grindstone()
        menu.put(menu.stack("iron_sword", "enchantments" to mapOf(CURSE to 1)), menu.stack("iron_sword", "enchantments" to mapOf(CURSE to 3)))
        assertEquals(menu.enchantments(), mapOf(CURSE to 1))
        menu.put(menu.stack("iron_sword"), menu.stack("iron_sword", "enchantments" to mapOf(CURSE to 3, SHARPNESS to 5)))
        assertEquals(menu.enchantments(), mapOf(CURSE to 3))
        assertEquals(menu.int("repair_cost"), 1)

        val removed = ItemStack(menu.stack("iron_sword").item, components = ItemComponents(removed = setOf(ItemRules.ENCHANTMENTS)))
        menu.put(removed, menu.stack("iron_sword", "enchantments" to mapOf(CURSE to 3)))
        assertEquals(menu[2]!!.components, removed.components)
        assertEquals(menu.int("repair_cost"), 0)
    }

    fun `every other component comes from the first input`() {
        val menu = grindstone()
        menu.put(menu.stack("iron_sword", "custom_name" to "X"), menu.stack("iron_sword", "custom_name" to "Y"))
        assertEquals(menu[2]!!.components.added[minecraft("custom_name")], "X")
        menu.put(menu.stack("iron_sword"), menu.stack("iron_sword", "custom_name" to "Y"))
        assertFalse(minecraft("custom_name") in menu[2]!!.components.added)

        val unbreakable = menu.stack("iron_sword", "unbreakable" to Unit, "enchantments" to mapOf(SHARPNESS to 1))
        assertNull(menu.put(unbreakable, menu.stack("iron_sword")))
        menu.put(menu.stack("iron_sword"), unbreakable)
        assertEquals(menu[2]!!.components, ItemComponents.EMPTY)
    }

    fun `two equal stackable items give both`() {
        val menu = grindstone()
        val stick = menu.stack("stick", "enchantments" to mapOf(SHARPNESS to 1))
        menu.put(stick, stick)
        assertEquals(menu[2]!!.count, 2)
        assertEquals(menu[2]!!.components, ItemComponents.EMPTY)
        assertNull(menu.put(stick, menu.stack("stick", "enchantments" to mapOf(SHARPNESS to 1), "custom_name" to "X")))
        assertNull(menu.put(menu.stack("stick", "enchantments" to mapOf(SHARPNESS to 1), count = 2)))
    }

    fun `taking the result empties both inputs`() {
        for (mode in listOf(Container.PICKUP, Container.QUICK_MOVE, Container.SWAP)) {
            val menu = grindstone()
            menu.put(menu.stack("iron_sword", "damage" to 200), menu.stack("iron_sword", "damage" to 100))
            ContainerClicks.click(menu, 2, 0, mode)
            for (slot in 0..2) assertNull(menu[slot], "mode $mode slot $slot")
            val taken = menu.floating ?: menu.slots.firstNotNullOf { it.stack }
            assertEquals(taken.components.added, mapOf(minecraft("damage") to 38))
        }
    }

    private companion object {
        const val SHARPNESS = 0
        const val CURSE = 1
        const val BINDING = 2
    }
}
