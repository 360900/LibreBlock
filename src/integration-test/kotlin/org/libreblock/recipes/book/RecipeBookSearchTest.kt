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
 */

package org.libreblock.recipes.book

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.language.lang.GameLanguage
import org.libreblock.data.language.manager.Language
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookCanvas
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookElement
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["recipe_book"])
class RecipeBookSearchTest {
    private fun entry(id: Int, result: String): RecipeBookEntry {
        val item = CreativeTestUtil.vanilla.item[minecraft(result)]!!
        val itemId = CreativeTestUtil.vanilla.item.getId(item)
        return RecipeBookEntry(
            id,
            ShapelessRecipeDisplay(emptyList(), ItemSlotDisplay(itemId), EmptySlotDisplay),
            null,
            RecipeBookCategories.CRAFTING_BUILDING_BLOCKS,
            emptyList(),
        )
    }

    private fun book(entries: List<RecipeBookEntry>): Pair<org.libreblock.protocol.network.session.play.PlaySession, RecipeBookWidget> {
        val s = CreativeTestUtil.session()
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(entries.map { it to 0 }, replace = true)
        val widget = RecipeBookWidget(s, menu, RecipeBookMenu.of(menu)!!, RecipeBookWidget.ToggleAnchor.CRAFTING).apply { layout(520, 246) }
        return Pair(s, widget)
    }

    fun `search uses full item tooltip lines and rebuilds on language change`() {
        val (s, widget) = book(listOf(entry(1, "iron_sword"), entry(2, "oak_planks"), entry(3, "stone")))
        widget.setSearch("attack damage")
        assertEquals(widget.buttons.map { it.entries.single().id }, listOf(1))
        widget.setSearch("OAK")
        assertEquals(widget.buttons.map { it.entries.single().id }, listOf(2))
        widget.setSearch("oak_planks")
        assertEquals(widget.buttons.map { it.entries.single().id }, emptyList<Int>())
        widget.setSearch("minecraft:stone")
        assertEquals(widget.buttons.map { it.entries.single().id }, listOf(3))

        // Language change rebuilds the index and re-lists an active search.
        widget.setSearch("planks")
        assertEquals(widget.buttons.map { it.entries.single().id }, listOf(2))
        val key = s.registries.item[minecraft("oak_planks")]!!.translationKey.path
        val original = s.language
        try {
            s.language = Language(arrayOf(GameLanguage(mapOf(key to "Boards")), original))
            widget.tick()
            assertEquals(widget.buttons.map { it.entries.single().id }, emptyList<Int>())
            widget.setSearch("Boards")
            assertEquals(widget.buttons.map { it.entries.single().id }, listOf(2))
        } finally {
            s.language = original
        }
    }

    fun `recipe book button tooltip uses the full item tooltip`() {
        val (s, widget) = book(listOf(entry(1, "iron_sword")))
        val gui = GuiRenderTestUtil.create(Vec2f(427, 240))
        gui.context.session = s
        val element = RecipeBookElement(gui, widget, largeResult = false)
        val (stack, more) = element.card(widget.buttons[0], hovered = true)!!
        val lines = RecipeBookCanvas.lines(stack, s) + more
        assertTrue(lines.any { it.message.contains("Attack Damage") }, lines.joinToString("\n") { it.message })
    }
}
