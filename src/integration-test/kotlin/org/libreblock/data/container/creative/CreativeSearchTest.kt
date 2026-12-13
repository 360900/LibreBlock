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

package org.libreblock.data.container.creative

import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** ui/creative-inventory: search (rules 31 to 39). */
@Test(groups = ["creative"])
class CreativeSearchTest {
    private val session: PlaySession by lazy {
        CreativeTestUtil.session().apply {
            val item = { id: String -> registries.item[minecraft(id)]!! }
            tags = CreativeTestUtil.tags(mapOf(
                minecraft("logs") to setOf(item("oak_log"), item("spruce_log")),
                minecraft("oak_logs") to setOf(item("oak_log"), item("oak_wood")),
                minecraft("planks") to setOf(item("oak_planks")),
            ))
            player.items.creative.update(false)
        }
    }
    private val creative get() = session.player.items.creative
    private val search get() = creative.search
    private val all get() = creative.contents!![CreativeTabs.SEARCH].items

    private fun ids(term: String) = search.search(term).map { it.id }

    fun `empty term shows the search tab contents`() {
        assertEquals(search.search(""), all)
    }

    fun `name search is a substring of a tooltip line`() {
        val result = ids("stone")
        assertTrue(result.containsAll(listOf("stone", "cobblestone", "redstone")))
        val order = all.map { it.id }
        assertEquals(result, order.filter { it in result }.distinct())
        assertEquals(result.toSet().size, search.search("stone").size)
    }

    fun `name search indexes synchronized painting and instrument tooltip lines`() {
        val session = CreativeTestUtil.session()
        val registries = session.registries
        fun sync(registry: String, data: Map<String, Any>) {
            val id = minecraft(registry)
            val name = ResourceLocation.of("lb:custom")
            registries.syncedRegistry(id)!!.add(name, 0, data, registries.version, registries)
            registries.putSynced(id, listOf(name to data))
        }
        sync("painting_variant", mapOf("width" to 3, "height" to 2, "asset_id" to "lb:art", "title" to "Still bay", "author" to "Field team"))
        sync("instrument", mapOf("description" to mapOf("text" to "Reed pipe", "color" to "gold")))
        val creative = session.player.items.creative
        creative.update(false)
        fun matches(term: String) = creative.search.search(term).map { it.id }
        assertEquals(matches("still bay"), listOf("painting"))
        assertEquals(matches("field team"), listOf("painting"))
        assertEquals(matches("reed pipe"), listOf("goat_horn"))
    }

    fun `an id path match without a name match is excluded`() {
        assertTrue(ids("music_disc").isEmpty())
        assertTrue("music_disc_13" in ids("minecraft:music_disc"))
    }

    fun `namespace term matches through names`() {
        val result = ids("minecraft:dust")
        assertTrue("redstone" in result)
        assertTrue("glowstone_dust" in result)
    }

    fun `upper case matches like lower case`() {
        assertEquals(ids("STONE"), ids("stone"))
    }

    fun `colon alone and namespace alone match everything`() {
        assertEquals(search.search(":"), all)
        assertEquals(search.search("minecraft:"), all)
    }

    fun `spaces are part of a term without a colon and trimmed with one`() {
        assertTrue(ids(" stone").none { it == "stone" })
        assertEquals(ids("minecraft: stone "), ids("minecraft:stone"))
    }

    fun `tag search and visible tags`() {
        assertEquals(ids("#logs"), all.map { it.id }.filter { it in setOf("oak_log", "spruce_log", "oak_wood") })
        assertEquals(search.visibleTags, setOf(minecraft("logs"), minecraft("oak_logs")))
        assertEquals(ids("#oak"), listOf("oak_log", "oak_wood").sortedBy { id -> all.indexOfFirst { it.id == id } })
    }

    fun `hash alone matches every tagged entry`() {
        assertEquals(ids("#").toSet(), setOf("oak_log", "spruce_log", "oak_wood", "oak_planks"))
        assertEquals(search.visibleTags, setOf(minecraft("logs"), minecraft("oak_logs"), minecraft("planks")))
        ids("stone")
        assertTrue(search.visibleTags.isEmpty())
    }

    fun `tag parts may match different tags`() {
        assertTrue(CreativeSearch.matchesTags("minecraft:oak", listOf(minecraft("planks"), minecraft("oak_logs"))))
        assertFalse(CreativeSearch.matchesTags("other:oak", listOf(minecraft("oak_logs"))))
    }

    fun `a hash not at the start is literal`() {
        assertTrue(ids("stone#").isEmpty())
    }

    fun `no connection gives no results`() {
        assertTrue(search.search("stone", connected = false).isEmpty())
        assertEquals(search.search("", connected = false), all)
    }

    fun `update tags rebuilds the tag tree`() {
        val creative = CreativeTestUtil.session().player.items.creative
        creative.update(false)
        assertTrue(creative.search.search("#logs").isEmpty())
        val oak = creative.player.session.registries.item[minecraft("oak_log")]!!
        creative.player.session.tags = CreativeTestUtil.tags(mapOf(minecraft("logs") to setOf(oak)))
        creative.onTags()
        assertEquals(creative.search.search("#logs").map { it.id }, listOf("oak_log"))
    }

    fun `tooltip on the search tab`() {
        search.search("#oak_logs")
        val oak = session.registries.stack("oak_log")
        val lines = CreativeTooltip.extend(CreativeTooltip.base(oak, session), oak, CreativeTabs.SEARCH, true, creative.contents!!, search, session)
        assertEquals(lines.map { it.message }, listOf("Oak Log", "Building Blocks", "Natural Blocks", "#minecraft:oak_logs"))
        assertEquals(lines[1].getTextAt(0).color, ChatColors.BLUE)
        assertEquals(lines[3].getTextAt(0).color, ChatColors.DARK_PURPLE)
    }

    fun `tooltip on a category tab`() {
        val stone = session.registries.stack("stone")
        val base = CreativeTooltip.base(stone, session)
        assertEquals(CreativeTooltip.extend(base, stone, CreativeTabs.BUILDING_BLOCKS, true, creative.contents!!, search, session), base)
        assertEquals(CreativeTooltip.extend(base, stone, CreativeTabs.BUILDING_BLOCKS, false, creative.contents!!, search, session).map { it.message }, listOf("Stone", "Building Blocks", "Natural Blocks"))
        assertEquals(CreativeTooltip.extend(emptyList(), stone, CreativeTabs.SEARCH, true, creative.contents!!, search, session), emptyList<Any>())
    }

    fun `non max books get the ingredients line`() {
        val book = creative.contents!![CreativeTabs.INGREDIENTS].search.first { it.id == "enchanted_book" && (it.components[minecraft("stored_enchantments")] as Map<*, *>)[0] == 1 }
        assertFalse(book in creative.contents!![CreativeTabs.INGREDIENTS].items)
        val lines = CreativeTooltip.extend(CreativeTooltip.base(book, session), book, CreativeTabs.SEARCH, true, creative.contents!!, search, session)
        assertTrue(lines.any { it.message == "Ingredients" })
    }

    fun `grid scrolling keeps the start row on refresh`() {
        val grid = CreativeGrid()
        grid.set(all.take(278))
        assertEquals(grid.rows, 26)
        grid.scroll = 0.5f
        assertEquals(grid.startRow, 13)
        grid.refresh(all.take(9 * 15))
        assertEquals(grid.rows, 10)
        assertEquals(grid.scroll, 1.0f)
        grid.set(all.take(10))
        assertEquals(grid.scroll, 0.0f)
        assertFalse(grid.canScroll(CreativeTabs.SEARCH))
    }
}
