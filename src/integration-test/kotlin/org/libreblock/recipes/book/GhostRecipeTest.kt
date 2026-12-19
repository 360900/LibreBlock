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

import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.item.CraftingRecipeS2CP
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.FurnaceRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapedRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.SlotDisplay
import org.libreblock.protocol.protocol.buffers.play.StonecutterRecipeDisplay
import org.libreblock.recipes.book.RecipeBookTestUtil.stack
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["recipe_book"])
class GhostRecipeTest {
    private val a = ItemSlotDisplay(1)
    private val b = ItemSlotDisplay(2)
    private val result = ItemSlotDisplay(9)

    private fun place(gridWidth: Int, gridHeight: Int, width: Int, height: Int, ingredients: List<String>): Map<Int, String> {
        val placed = LinkedHashMap<Int, String>()
        GhostRecipePlacement.shaped(gridWidth, gridHeight, width, height, ingredients) { index, ingredient -> placed[index] = ingredient }
        return placed
    }

    private fun cells(display: org.libreblock.protocol.protocol.buffers.play.RecipeDisplay, type: RecipeBookTypes = RecipeBookTypes.CRAFTING, size: Int = 3, fuelEmpty: Boolean = true) = GhostRecipePlacement.cells(display, type, size, size, fuelEmpty).toMap()

    private fun shaped(width: Int, height: Int, vararg ingredients: SlotDisplay) = ShapedRecipeDisplay(width, height, ingredients.toList(), result, EmptySlotDisplay)

    fun `centred 1 x 1`() {
        assertEquals(cells(shaped(1, 1, a)), mapOf(0 to result, 5 to a))
        assertEquals(cells(shaped(1, 1, a), size = 2), mapOf(0 to result, 1 to a))
    }

    fun `centred rows and columns`() {
        assertEquals(place(3, 3, 2, 1, listOf("A", "B")), mapOf(3 to "A", 4 to "B"))
        assertEquals(place(3, 3, 1, 2, listOf("A", "B")), mapOf(1 to "A", 4 to "B"))
    }

    fun `larger than the grid`() {
        assertEquals(place(2, 2, 3, 3, listOf("a", "b", "c", "d", "e", "f", "g", "h", "i")), mapOf(0 to "a", 1 to "b", 2 to "c", 3 to "d"))
    }

    fun `negative height skips rows`() {
        assertEquals(place(3, 3, 65537, -65535, listOf("A")), mapOf(3 to "A"))
        assertEquals(cells(shaped(65537, -65535, a)), mapOf(0 to result, 4 to a))
        assertThrows(IllegalStateException::class.java) { place(3, 3, 3, -1431655764, listOf("A", "B", "C", "D")) }
    }

    fun `nothing placed`() {
        assertEquals(place(3, 3, 0, 0, emptyList()), emptyMap<Int, String>())
        assertEquals(place(3, 3, -1, -1, listOf("A")), emptyMap<Int, String>())
    }

    fun `shapeless fills the grid in order`() {
        val display = ShapelessRecipeDisplay(List(5) { ItemSlotDisplay(it + 1) }, result, EmptySlotDisplay)
        assertEquals(cells(display, size = 2), mapOf(0 to result, 1 to ItemSlotDisplay(1), 2 to ItemSlotDisplay(2), 3 to ItemSlotDisplay(3), 4 to ItemSlotDisplay(4)))
    }

    fun `furnace fuel only into an empty slot`() {
        val display = FurnaceRecipeDisplay(a, b, result, EmptySlotDisplay, 200, 0.1f)
        assertEquals(cells(display, RecipeBookTypes.FURNACE, 1, fuelEmpty = false), mapOf(2 to result, 0 to a))
        assertEquals(cells(display, RecipeBookTypes.SMOKER, 1), mapOf(2 to result, 0 to a, 1 to b))
    }

    fun `foreign display types set only the result`() {
        assertEquals(cells(FurnaceRecipeDisplay(a, b, result, EmptySlotDisplay, 200, 0.1f)), mapOf(0 to result))
        assertEquals(cells(shaped(1, 1, a), RecipeBookTypes.FURNACE, 1), mapOf(2 to result))
        assertEquals(cells(StonecutterRecipeDisplay(a, result, EmptySlotDisplay)), mapOf(0 to result))
    }

    fun `miniature centres`() {
        val cells = place(3, 3, 2, 2, listOf("a", "b", "c", "d")).keys.map { RecipeBookLayout.miniature(it) }
        assertEquals(cells, listOf(Pair(5, 5), Pair(12, 5), Pair(5, 12), Pair(12, 12)))
    }

    fun `reply fills the open menu`() {
        val session = PlayPacketTestUtil.session()
        val furnace = ContainerTestUtil.createFurnace(session)
        furnace.items[1] = session.stack("coal")
        session.player.items.opened = furnace
        session.player.recipeBook.screen = furnace
        readVector(session, "41 09 02 04 01 04 02 04 03 00 ${varInt(200)} 00 00 00 00", ::CraftingRecipeS2CP).handle(session)
        val ghost = session.player.recipeBook.ghost!!
        assertEquals(ghost.windowId, 9)
        assertEquals(ghost.slots.keys, setOf(2, 0))
        assertEquals(ghost.slots[0]!!.single()!!.item, session.registries.item[1])

        readVector(session, "41 08 02 04 01 04 02 04 03 00 ${varInt(200)} 00 00 00 00", ::CraftingRecipeS2CP).handle(session)
        assertEquals(session.player.recipeBook.ghost!!.windowId, 9)
    }

    fun `reply needs the recipe-book screen to be current`() {
        val session = PlayPacketTestUtil.session()
        val furnace = ContainerTestUtil.createFurnace(session)
        session.player.items.opened = furnace
        val reply = "41 09 02 04 01 04 02 04 03 00 ${varInt(200)} 00 00 00 00"
        readVector(session, reply, ::CraftingRecipeS2CP).handle(session)
        assertNull(session.player.recipeBook.ghost)

        session.player.recipeBook.screen = furnace
        readVector(session, reply, ::CraftingRecipeS2CP).handle(session)
        assertEquals(session.player.recipeBook.ghost!!.windowId, 9)
    }

    fun `reply crashing the grid is a handling error`() {
        val session = PlayPacketTestUtil.session()
        val crafting = CraftingMenu(session, ContainerTestUtil.menuType("crafting"), null, 1)
        session.player.items.containers[1] = crafting
        session.player.items.opened = crafting
        session.player.recipeBook.screen = crafting
        val packet = readVector(session, "41 01 01 03 ${varInt(-1431655764)} 04 ${repeat("04 01", 4)} 04 02 00", ::CraftingRecipeS2CP)
        assertThrows(IllegalStateException::class.java) { packet.handle(session) }

        readVector(session, "41 01 01 ${varInt(65537)} ${varInt(-65535)} 01 04 01 04 02 00", ::CraftingRecipeS2CP).handle(session)
        assertEquals(session.player.recipeBook.ghost!!.slots.keys, setOf(0, 4))
    }
}
