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

import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.recipes.book.RecipeBookTestUtil.entry
import org.libreblock.recipes.book.RecipeBookTestUtil.stack
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["recipe_book"])
class RecipeSearchIndexTest {
    private val session by lazy { createSession() }
    private val planks by lazy { RecipeCollection(listOf(entry(1))) }
    private val stone by lazy { RecipeCollection(listOf(entry(2))) }
    private val sword by lazy { RecipeCollection(listOf(entry(3))) }

    private val results by lazy { mapOf(1 to session.stack("oak_planks"), 2 to session.stack("stone"), 3 to session.stack("iron_sword")) }
    private val tooltips by lazy {
        mapOf(
            results[1]!!.item to listOf("Oak Planks"),
            results[2]!!.item to listOf("§7Stone  "),
            results[3]!!.item to listOf("Iron Sword", "", "When in Main Hand:", " 6 Attack Damage", " 1.6 Attack Speed"),
        )
    }
    private val index by lazy { RecipeSearchIndex(listOf(planks, stone, sword), { listOf(results[it.id]) }, { tooltips[it.item]!! }) }

    private fun search(term: String) = listOf(planks, stone, sword).filter { index.matches(it, term) }

    fun `names, lower cased`() {
        assertEquals(search("oak"), listOf(planks))
        assertEquals(search("OAK"), listOf(planks))
        assertEquals(search("plan"), listOf(planks))
        assertEquals(search("stone"), listOf(stone))
    }

    fun `ids need a colon`() {
        assertEquals(search("oak_planks"), emptyList<RecipeCollection>())
        assertEquals(search("minecraft:stone"), listOf(stone))
    }

    fun `namespace and path parts`() {
        assertEquals(search(":plank"), listOf(planks))
        assertEquals(search("mine:"), listOf(planks, stone, sword))
        assertEquals(search("craft:oak_"), listOf(planks))
        assertEquals(search("craft: Oak "), listOf(planks))
        assertEquals(search("other:"), emptyList<RecipeCollection>())
    }

    fun `tooltip lines`() {
        assertEquals(search("attack damage"), listOf(sword))
    }
}
