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

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.FurnaceRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapedRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.recipes.book.RecipeBookTestUtil.entry
import org.libreblock.recipes.book.RecipeBookTestUtil.item
import org.libreblock.recipes.book.RecipeBookTestUtil.stack
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["recipe_book"])
class RecipeSelectionTest {
    private val session by lazy { createSession() }

    private fun items(vararg stacks: ItemStack, plain: Boolean = true) = AvailableItems().apply { for (stack in stacks) add(stack, plain) }

    private fun craftable(requirements: List<Set<String>>?, items: AvailableItems, type: RecipeBookTypes = RecipeBookTypes.CRAFTING): Boolean {
        val display = if (type.furnace) FurnaceRecipeDisplay(EmptySlotDisplay, EmptySlotDisplay, EmptySlotDisplay, EmptySlotDisplay, 200, 0.0f) else RecipeBookTestUtil.SHAPELESS
        val entry = entry(1, display = display, requirements = requirements?.map { set -> set.map { session.item(it) }.toSet() })
        val collection = RecipeCollection(listOf(entry))
        collection.update(items, type, 3, 3)
        assertTrue(collection.isSelected(entry))
        return collection.isCraftable(entry)
    }

    fun `one unit per requirement`() {
        val sticks = listOf(setOf("stick"), setOf("stick"))
        assertFalse(craftable(sticks, items(session.stack("stick"))))
        assertTrue(craftable(sticks, items(session.stack("stick", 2))))
    }

    fun `matching chooses distinct types`() {
        assertTrue(craftable(listOf(setOf("oak_planks", "birch_planks"), setOf("oak_planks")), items(session.stack("oak_planks"), session.stack("birch_planks"))))
    }

    fun `damaged stacks only count in furnace slots`() {
        val sword = ItemStack(session.item("diamond_sword"), components = ItemComponents(mapOf(minecraft("damage") to 5)))
        assertFalse(craftable(listOf(setOf("diamond_sword")), items(sword)))
        assertTrue(craftable(listOf(setOf("diamond_sword")), items(sword, plain = false), RecipeBookTypes.FURNACE))
    }

    fun `enchanted and named stacks do not count, stored enchantments do`() {
        val enchanted = ItemStack(session.item("stick"), components = ItemComponents(mapOf(minecraft("enchantments") to mapOf(1 to 1))))
        val stored = ItemStack(session.item("stick"), components = ItemComponents(mapOf(minecraft("stored_enchantments") to mapOf(1 to 1))))
        val named = ItemStack(session.item("stick"), components = ItemComponents(mapOf(minecraft("custom_name") to "x")))
        assertFalse(craftable(listOf(setOf("stick")), items(enchanted, named)))
        assertTrue(craftable(listOf(setOf("stick")), items(stored)))
    }

    fun `stack size is capped`() {
        assertEquals(items(session.stack("stick", 100))[session.item("stick")], 64)
    }

    fun `absent requirements are never craftable`() {
        assertFalse(craftable(null, items(session.stack("stick", 64))))
        val entry = entry(1, requirements = null)
        val collection = RecipeCollection(listOf(entry))
        collection.update(items(), RecipeBookTypes.CRAFTING, 3, 3)
        assertEquals(collection.shown(true), emptyList<RecipeBookEntry>())
        assertEquals(collection.shown(false), listOf(entry))
    }

    fun `empty requirements are craftable`() {
        assertTrue(craftable(emptyList(), items()))
    }

    fun `player inventory grid selection`() {
        val shaped = entry(1, display = ShapedRecipeDisplay(3, 3, List(9) { EmptySlotDisplay }, EmptySlotDisplay, EmptySlotDisplay))
        val shapeless = entry(2, display = ShapelessRecipeDisplay(List(4) { EmptySlotDisplay }, EmptySlotDisplay, EmptySlotDisplay))
        val collection = RecipeCollection(listOf(shaped, shapeless))
        collection.update(items(), RecipeBookTypes.CRAFTING, 2, 2)
        assertFalse(collection.isSelected(shaped))
        assertTrue(collection.isSelected(shapeless))
        assertEquals(collection.shown(false), listOf(shapeless))
    }

    fun `furnace books select only furnace displays`() {
        val furnace = entry(1, display = FurnaceRecipeDisplay(EmptySlotDisplay, EmptySlotDisplay, EmptySlotDisplay, EmptySlotDisplay, 200, 0.0f))
        val shapeless = entry(2)
        val collection = RecipeCollection(listOf(furnace, shapeless))
        collection.update(items(), RecipeBookTypes.SMOKER, 1, 1)
        assertTrue(collection.isSelected(furnace))
        assertFalse(collection.isSelected(shapeless))
        collection.update(items(), RecipeBookTypes.CRAFTING, 3, 3)
        assertFalse(collection.isSelected(furnace))
    }
}
