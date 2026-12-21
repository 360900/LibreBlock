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

import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.recipes.book.RecipeBookCategories.CRAFTING_BUILDING_BLOCKS
import org.libreblock.recipes.book.RecipeBookCategories.CRAFTING_EQUIPMENT
import org.libreblock.recipes.book.RecipeBookTestUtil.entry
import org.libreblock.recipes.book.RecipeBookTestUtil.item
import org.libreblock.recipes.book.RecipeBookTestUtil.sent
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["recipe_book"])
class RecipeBookWidgetTest {
    private var clicks = 0

    private fun crafting(session: PlaySession) = CraftingMenu(session, ContainerTestUtil.menuType("crafting"), null, 1)

    private fun widget(session: PlaySession, width: Int = 427, container: Container = crafting(session), anchor: RecipeBookWidget.ToggleAnchor = RecipeBookWidget.ToggleAnchor.CRAFTING): RecipeBookWidget {
        clicks = 0
        return RecipeBookWidget(session, container, RecipeBookMenu.of(container)!!, anchor) { clicks++ }.apply { layout(width, 240) }
    }

    private fun session(open: Boolean = true, vararg entries: Pair<RecipeBookEntry, Int>): PlaySession {
        val session = createSession()
        session.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, open)
        session.player.recipeBook.add(entries.toList(), false)
        return session
    }

    private fun PlaySession.uncraftable(id: Int) = entry(id, requirements = listOf(setOf(item("stick"))))

    fun `place an uncraftable recipe once`() {
        val session = session(true)
        session.player.recipeBook.add(listOf(Pair(session.uncraftable(7), 0)), false)
        val widget = widget(session)
        widget.pressButton(0, true)
        assertEquals(session.sent(), listOf("27 01 07 01"))
        assertEquals(widget.lastPlaced, 7)
        widget.pressButton(0, false)
        assertEquals(session.sent(), emptyList<String>())
        assertEquals(clicks, 2)
    }

    fun `narrow book hides after placing`() {
        val session = session(true)
        session.player.recipeBook.add(listOf(Pair(session.uncraftable(7), 0)), false)
        val widget = widget(session, 320)
        widget.pressButton(0, false)
        assertEquals(session.sent(), listOf("27 01 07 00", "2F 00 00 00"))
        assertFalse(widget.visible)
        assertFalse(session.player.recipeBook.isOpen(RecipeBookTypes.CRAFTING))
    }

    fun `server opens the book`() {
        val session = session(false)
        val widget = widget(session, container = ContainerTestUtil.createFurnace(session), anchor = RecipeBookWidget.ToggleAnchor.FURNACE)
        val image = widget.imageLeft
        val toggle = Pair(widget.toggleX, widget.toggleY)
        assertFalse(widget.visible)
        session.player.recipeBook.settings(booleanArrayOf(false, false, true, false, false, false, false, false))
        widget.tick()
        assertTrue(widget.visible)
        assertEquals(session.sent(), listOf("2F 01 01 00"))
        assertEquals(widget.imageLeft, image)
        assertEquals(Pair(widget.toggleX, widget.toggleY), toggle)
        assertEquals(image, (427 - 176) / 2)
    }

    fun `toggle press shifts the image`() {
        val session = session(false)
        val widget = widget(session)
        assertEquals(widget.imageLeft, 125)
        widget.pressToggle()
        assertEquals(session.sent(), listOf("2F 00 01 00"))
        assertEquals(widget.imageLeft, 202)
        assertEquals(widget.toggleX, 207)
        widget.pressToggle()
        assertEquals(session.sent(), listOf("2F 00 00 00"))
        assertEquals(widget.imageLeft, 125)
    }

    fun `stale filter button`() {
        val session = session(true)
        val book = session.player.recipeBook
        book.add(listOf(Pair(entry(1), 0), Pair(session.uncraftable(2), 0)), false)
        val widget = widget(session)
        assertEquals(widget.buttons.size, 2)
        book.settings(booleanArrayOf(true, true, false, false, false, false, false, false))
        widget.poll()
        assertFalse(widget.filterButton)
        widget.pressFilter()
        assertFalse(book.isFiltering(RecipeBookTypes.CRAFTING))
        assertEquals(session.sent(), listOf("2F 00 01 00"))
        assertTrue(widget.filterButton)
        assertTrue(widget.listFiltering)
        assertEquals(widget.buttons.map { it.entries.single().id }, listOf(1))
    }

    fun `highlight seen once`() {
        val session = session(true, Pair(entry(5), 2))
        val widget = widget(session)
        assertEquals(session.sent(), listOf("30 05"))
        assertFalse(session.player.recipeBook.isHighlighted(5))
        widget.layout(427, 240)
        assertEquals(session.sent(), emptyList<String>())
    }

    fun `first show squeezes tabs with unseen highlights`() {
        val entries = listOf(Pair(entry(5, CRAFTING_EQUIPMENT), 2)) + (100 until 120).map { Pair(entry(it, CRAFTING_EQUIPMENT), 0) } + Pair(entry(9, CRAFTING_BUILDING_BLOCKS), 2)
        val session = session(true, *entries.toTypedArray())
        val widget = widget(session)
        assertEquals(session.sent(), listOf("30 05"))
        assertEquals(widget.pages, 2)
        assertEquals(widget.tabSqueeze[RecipeBookTypes.CRAFTING.tabs.indexOf(CRAFTING_BUILDING_BLOCKS)], RecipeBookLayout.SQUEEZE)
        assertEquals(widget.tabSqueeze[RecipeBookTypes.CRAFTING.tabs.indexOf(CRAFTING_EQUIPMENT)], 0.0f)
        assertTrue(session.player.recipeBook.isHighlighted(9))
    }

    fun `refresh squeezes before marking seen`() {
        val session = session(true, Pair(entry(1), 0))
        val widget = widget(session)
        session.player.recipeBook.add(listOf(Pair(entry(5, CRAFTING_EQUIPMENT), 2)), false)
        widget.poll()
        assertEquals(widget.tabSqueeze[RecipeBookTypes.CRAFTING.tabs.indexOf(CRAFTING_EQUIPMENT)], RecipeBookLayout.SQUEEZE)
        assertEquals(session.sent(), listOf("30 05"))
        assertFalse(session.player.recipeBook.isHighlighted(5))
        assertEquals(widget.buttonSqueeze[0], RecipeBookLayout.SQUEEZE)
    }

    fun `refresh squeezes tabs when an inventory change arrives in the same tick`() {
        val session = session(true, Pair(entry(1), 0))
        val widget = widget(session)
        session.player.items.inventory.setItem(36, ItemStack(session.item("stick")))
        session.player.recipeBook.add(listOf(Pair(entry(5, CRAFTING_EQUIPMENT), 2)), false)
        widget.tick()
        assertEquals(widget.tabSqueeze[RecipeBookTypes.CRAFTING.tabs.indexOf(CRAFTING_EQUIPMENT)], RecipeBookLayout.SQUEEZE)
        assertEquals(session.sent(), listOf("30 05"))
        assertFalse(session.player.recipeBook.isHighlighted(5))
    }

    fun `toggle filter and page buttons play the click sound`() {
        val entries = (1..21).map { Pair(entry(it), 0) }.toTypedArray()
        val session = session(true, *entries)
        val widget = widget(session)
        assertEquals(widget.pages, 2)
        widget.changePage(1)
        assertEquals(clicks, 1)
        widget.changePage(-1)
        assertEquals(clicks, 2)
        widget.pressFilter()
        assertEquals(clicks, 3)
        widget.pressToggle()
        assertEquals(clicks, 4)
        widget.pressToggle()
        assertEquals(clicks, 5)
    }

    fun `listing again does not cut a running button squeeze`() {
        val session = session(true, Pair(entry(5), 2), Pair(entry(6), 0))
        val widget = widget(session)
        assertEquals(widget.buttonSqueeze[0], RecipeBookLayout.SQUEEZE)
        widget.relist(false)
        assertEquals(widget.buttonSqueeze[0], RecipeBookLayout.SQUEEZE)
        assertEquals(widget.buttonSqueeze[1], 0.0f)
    }

    fun `tabs show only with selected collections`() {
        val session = session(true, Pair(entry(1, CRAFTING_EQUIPMENT), 0))
        val widget = widget(session)
        assertEquals(widget.tabs, listOf(null, CRAFTING_EQUIPMENT))
        assertEquals(widget.selected, 0)
        widget.selectTab(1)
        widget.selectTab(1)
        widget.selectTab(2)
        assertEquals(clicks, 1)
        assertEquals(widget.selected, 1)
    }

    fun `button cycle`() {
        val session = session(true, Pair(entry(1, group = 1), 0), Pair(entry(2, group = 1), 0), Pair(entry(3, group = 1), 0))
        val widget = widget(session)
        val results = mapOf(1 to listOf("A"), 2 to listOf("B", "C"), 3 to listOf("D"))
        widget.clock = 95.0
        assertEquals(widget.displayed(widget.buttons.single()) { results[it.id]!! }, "A")
        assertEquals(widget.current(widget.buttons.single())!!.id, 1)
        widget.clock = 125.0
        assertEquals(widget.displayed(widget.buttons.single()) { results[it.id]!! }, "C")
        widget.pressButton(0, false)
        assertEquals(session.sent(), listOf("27 01 02 00"))
    }

    fun `escape on a narrow book`() {
        val session = session(true, Pair(entry(1, group = 1), 0), Pair(entry(2, group = 1), 0))
        val widget = widget(session, 320)
        widget.openOverlay(0, 97, 68)
        assertEquals(widget.overlay!!.entries.map { it.id }, listOf(1, 2))
        assertTrue(widget.escape())
        assertNull(widget.overlay)
        assertTrue(widget.visible)
        assertEquals(session.sent(), emptyList<String>())
        assertTrue(widget.escape())
        assertFalse(widget.visible)
        assertEquals(session.sent(), listOf("2F 00 00 00"))
        assertFalse(widget.escape())
    }

    fun `escape on a wide book closes the screen`() {
        val session = session(true)
        assertFalse(widget(session).escape())
    }

    fun `crafting slot click clears the ghost and last placed`() {
        val session = session(true)
        session.player.recipeBook.add(listOf(Pair(session.uncraftable(7), 0)), false)
        val widget = widget(session)
        widget.pressButton(0, false)
        session.sent()
        session.player.recipeBook.ghost = GhostRecipe(1, 0, emptyMap())
        widget.slotClicked(20)
        assertEquals(widget.lastPlaced, 7)
        widget.slotClicked(3)
        assertNull(widget.ghost)
        assertNull(widget.lastPlaced)
        assertTrue(widget.pressRepeat(false))
        assertEquals(session.sent(), listOf("27 01 07 00"))
    }
}
