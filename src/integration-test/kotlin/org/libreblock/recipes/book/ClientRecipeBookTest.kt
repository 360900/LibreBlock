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

import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.recipes.RecipeBookAddS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipeBookRemoveS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipeBookSettingsS2CP
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.recipes.book.RecipeBookCategories.CRAFTING_BUILDING_BLOCKS
import org.libreblock.recipes.book.RecipeBookCategories.CRAFTING_EQUIPMENT
import org.libreblock.recipes.book.RecipeBookTestUtil.entry
import org.libreblock.recipes.book.RecipeBookTestUtil.ids
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["recipe_book"])
class ClientRecipeBookTest {

    private fun ClientRecipeBook.add(vararg ids: Int, flags: Int = 0, replace: Boolean = false) = add(ids.map { Pair(entry(it), flags) }, replace)

    private fun ClientRecipeBook.order() = ids(CRAFTING_BUILDING_BLOCKS).map { it.single() }

    fun `bucket order`() {
        val book = ClientRecipeBook()
        book.add(40, 3, 19)
        assertEquals(book.order(), listOf(3, 19, 40))
    }

    fun `insertion order inside a bucket`() {
        val book = ClientRecipeBook()
        book.add(19, 3)
        assertEquals(book.order(), listOf(19, 3))
    }

    fun `table grows at the 13th entry`() {
        val book = ClientRecipeBook()
        book.add(*IntArray(13) { it })
        book.add(20)
        assertEquals(book.order(), (0..12).toList() + 20)
    }

    fun `replace keeps the table size`() {
        val book = ClientRecipeBook()
        book.add(*IntArray(13) { it })
        book.add(20, 5, replace = true)
        assertEquals(book.order(), listOf(5, 20))
    }

    fun `known id keeps its place, removed id goes to the end of its bucket`() {
        val book = ClientRecipeBook()
        book.add(19, 3)
        book.add(19)
        assertEquals(book.order(), listOf(19, 3))
        book.remove(listOf(19))
        book.add(19)
        assertEquals(book.order(), listOf(3, 19))
    }

    fun `groups are per category`() {
        val book = ClientRecipeBook()
        book.add(listOf(Pair(entry(5, group = 2), 0), Pair(entry(6, group = 2), 0), Pair(entry(7, CRAFTING_EQUIPMENT, group = 2), 0)), false)
        assertEquals(book.ids(CRAFTING_BUILDING_BLOCKS), listOf(listOf(5, 6)))
        assertEquals(book.ids(CRAFTING_EQUIPMENT), listOf(listOf(7)))
    }

    fun `all tab order`() {
        val book = ClientRecipeBook()
        book.add(listOf(Pair(entry(1, RecipeBookCategories.CRAFTING_REDSTONE), 0), Pair(entry(2), 0), Pair(entry(3, CRAFTING_EQUIPMENT), 0), Pair(entry(4, RecipeBookCategories.CRAFTING_MISC), 0), Pair(entry(5, RecipeBookCategories.STONECUTTER), 0)), false)
        assertEquals(book.collections(RecipeBookTypes.CRAFTING, null).map { it.entries.single().id }, listOf(3, 2, 4, 1))
        assertTrue(RecipeBookTypes.entries.none { type -> book.collections(type, null).any { it.entries.single().id == 5 } })
    }

    fun `highlights follow removal`() {
        val book = ClientRecipeBook()
        book.add(3, flags = 2)
        assertTrue(book.isHighlighted(3))
        book.remove(listOf(3, 99))
        assertFalse(book.isHighlighted(3))
        book.add(3)
        assertFalse(book.isHighlighted(3))
    }

    fun `add packet`() {
        val session = PlayPacketTestUtil.session()
        val packet = readVector(session, "4C 01 00 00 01 04 01 04 02 04 03 00 00 01 01 02 01 03 00", ::RecipeBookAddS2CP)
        assertFalse(packet.replace)
        packet.handle(session)
        val book = session.player.recipeBook
        val entry = book[0]!!
        assertEquals(entry.display, ShapelessRecipeDisplay(listOf(ItemSlotDisplay(1)), ItemSlotDisplay(2), ItemSlotDisplay(3)))
        assertEquals(entry.group, null)
        assertEquals(entry.category, CRAFTING_BUILDING_BLOCKS)
        assertEquals(entry.requirements, listOf(setOf(session.registries.item[1])))
        assertTrue(book.isHighlighted(0))
        val toast = book.toasts.single()
        val resolver = SlotDisplayResolver(session)
        assertEquals(resolver.first(toast.display.craftingStation)!!.item, session.registries.item[3])
        assertEquals(resolver.first(toast.display.result)!!.item, session.registries.item[2])
    }

    fun `only the notification flag of an entry decides about its toast`() {
        val book = ClientRecipeBook()
        book.add(listOf(Pair(entry(1), 0), Pair(entry(2), 2)), false)
        assertTrue(book.toasts.isEmpty())
        val flagged = RecipeBookCategories.entries.mapIndexed { index, category -> entry(index, category) } + entry(0)
        book.add(flagged.map { Pair(it, 1) }, false)
        assertEquals(book.toasts.map { it.id }, flagged.map { it.id })
    }

    fun `remove packet`() {
        val session = PlayPacketTestUtil.session()
        val book = session.player.recipeBook
        book.add(3, 7, 8, flags = 2)
        readVector(session, "4D 02 03 07", ::RecipeBookRemoveS2CP).handle(session)
        assertEquals(book.ids, listOf(8))
        assertFalse(book.isHighlighted(3))
        assertFalse(book.isHighlighted(7))
        assertTrue(book.isHighlighted(8))
    }

    fun `settings packet`() {
        val session = PlayPacketTestUtil.session()
        val book = session.player.recipeBook
        val revision = book.revision
        readVector(session, "4E 01 01 00 00 00 00 01 00", ::RecipeBookSettingsS2CP).handle(session)
        assertTrue(book.isOpen(RecipeBookTypes.CRAFTING))
        assertTrue(book.isFiltering(RecipeBookTypes.CRAFTING))
        assertTrue(book.isOpen(RecipeBookTypes.SMOKER))
        assertFalse(book.isFiltering(RecipeBookTypes.SMOKER))
        assertFalse(book.isOpen(RecipeBookTypes.FURNACE))
        assertFalse(book.isOpen(RecipeBookTypes.BLAST_FURNACE))
        assertEquals(book.revision, revision + 1)
    }
}
