/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.data.container.creative

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.language.lang.GameLanguage
import org.libreblock.data.language.manager.Language
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** ui/creative-inventory 11–12, 31–33, 37; data/resource-packs 37, 39; ui/gaps A2. */
@Test(groups = ["creative"])
class CreativeSearchReloadTest {
    private fun PlaySession.withSearch(term: String, check: (CreativeScreen) -> Unit) {
        val previous = CreativeInventory.selected
        try {
            CreativeInventory.selected = CreativeTabs.SEARCH
            val gui = GuiRenderTestUtil.create(Vec2f(427, 240))
            gui.context.session = this
            val screen = CreativeScreen(gui, player.items.inventory)
            screen.onOpen()
            term.forEach { screen.onCharPress(it.code) }
            assertEquals(screen.searchText, term)
            check(screen)
        } finally {
            CreativeInventory.selected = previous
        }
    }

    private val painting = minecraft("painting_variant")
    private val variant = ResourceLocation.of("lb:estuary")
    private val title = "painting.lb.estuary.title"
    private val data = mapOf("width" to 1, "height" to 1, "asset_id" to "lb:estuary", "title" to mapOf("translate" to title, "fallback" to "Saltmarsh"))

    private fun paintingSession() = CreativeTestUtil.session().apply {
        registries.syncedRegistry(painting)!!.add(variant, 0, data, version, registries)
        registries.putSynced(painting, listOf(variant to data))
    }

    private fun translated() = Language(arrayOf(GameLanguage(mapOf(title to "Riverlight")), CreativeTestUtil.language))

    fun `a translated painting stops matching its fallback on the next open screen tick`() {
        val session = paintingSession()
        session.withSearch("Saltmarsh") { screen ->
            val menu = screen.container
            val contents = menu.contents
            val stack = menu[0]!!
            assertEquals(stack.id, "painting")
            session.language = translated()
            assertTrue(ContainerTooltips.buildLines(session, stack, creative = true).any { it.message == "Riverlight" })
            screen.tick()
            assertSame(menu.contents, contents)
            assertEquals(screen.searchText, "Saltmarsh")
            assertNull(menu[0])
            screen.guiRenderer.scaledSize = Vec2f(480, 270)
            screen.forceSilentApply()
            assertTrue(menu.entries.isEmpty())
            assertNull(menu[0])
        }
    }

    fun `reload layout and resize rerun an unchanged query and a registry revision refreshes it again`() {
        val session = paintingSession()
        session.withSearch("RIVERLIGHT") { screen ->
            val menu = screen.container
            val contents = menu.contents
            assertNull(menu[0])
            session.language = translated()
            screen.forceSilentApply()
            assertEquals(menu[0]?.id, "painting")
            assertSame(menu.contents, contents)
            session.language = CreativeTestUtil.language
            screen.guiRenderer.scaledSize = Vec2f(480, 270)
            screen.forceSilentApply()
            assertNull(menu[0])
            assertEquals(screen.searchText, "RIVERLIGHT")
            assertSame(menu.contents, contents)

            val tabs = menu.shownTabs
            session.registries.putSynced(painting, listOf(variant to (data + ("title" to "Riverlight"))))
            screen.tick()
            assertNotSame(menu.contents, contents)
            assertSame(menu.shownTabs, tabs)
            assertEquals(menu.tab, CreativeTabs.SEARCH)
            assertEquals(menu[0]?.id, "painting")
            val results = menu.entries
            screen.tick()
            assertSame(menu.entries, results)
        }
    }

    fun `language reload rebuilds tags and resizing reruns the tag query keeping or clamping the start row`() {
        val session = CreativeTestUtil.session()
        val creative = session.player.items.creative
        creative.update(false)
        val items = creative.contents!![CreativeTabs.BUILDING_BLOCKS].items
        fun tags(count: Int) = CreativeTestUtil.tags(mapOf(minecraft("logs") to items.take(count).map { it.item }.toSet()))
        session.tags = tags(135)
        creative.onTags()
        session.withSearch("#logs") { screen ->
            val menu = screen.container
            assertTrue(menu.scrollStep(6))
            session.tags = tags(108)
            session.language = translated()
            screen.forceSilentApply()
            assertEquals(menu.entries.size, 108)
            assertEquals(menu.startRow(), 6)
            assertEquals(menu.scroll, 6.0f / 7)
            assertEquals(menu[0]?.item, items[54].item)
            session.registries.putSynced(painting, emptyList())
            screen.tick()
            assertEquals(menu.startRow(), 6)
            assertEquals(menu.tab, CreativeTabs.SEARCH)

            session.tags = tags(63)
            creative.onTags()
            screen.guiRenderer.scaledSize = Vec2f(480, 270)
            screen.forceSilentApply()
            assertEquals(menu.startRow(), 2)
            assertEquals(menu.scroll, 1.0f)
            assertEquals(menu[0]?.item, items[18].item)
            assertEquals(screen.searchText, "#logs")
            assertEquals(creative.search.visibleTags, setOf(minecraft("logs")))
            screen.onCharPress('x'.code)
            assertEquals(menu.scroll, 0.0f)
            assertTrue(creative.search.visibleTags.isEmpty())
        }
    }

    private fun CreativeInventory.swiftness(): ItemStack {
        val id = player.session.registries.potion.getId(minecraft("swiftness"))
        return contents!![CreativeTabs.FOOD_AND_DRINKS].items.single {
            it.id == "potion" && (it.components[minecraft("potion_contents")] as Map<*, *>)["potion_id"] == id
        }
    }

    /** data/potion-effects 14–16. The first colon separates the namespace, the second belongs to the duration. */
    fun `swiftness uses the level rate at name build while the ordinary tooltip follows the live rate`() {
        val session = CreativeTestUtil.session()
        session.world.create()
        session.world.ticks.state(10.0f, false)
        session.withSearch(":06:00") { screen ->
            val menu = screen.container
            val potion = menu.creative.swiftness()
            fun line() = ContainerTooltips.buildLines(session, potion)[1].message
            assertEquals(line(), "Speed (06:00)")
            assertFalse(potion in menu.creative.search.search(":03:00"), "10 ticks/s indexed the 20 ticks/s duration")
            assertFalse(potion in menu.creative.search.search("06:00"))
            assertTrue(potion in menu.entries)

            session.world.ticks.state(20.0f, false)
            assertEquals(line(), "Speed (03:00)")
            menu.creative.onTags()
            screen.tick()
            screen.forceSilentApply()
            assertTrue(potion in menu.entries)
            assertFalse(potion in menu.creative.search.search(":03:00"))

            session.language = translated()
            screen.forceSilentApply()
            assertFalse(potion in menu.entries)
            assertTrue(potion in menu.creative.search.search(":03:00"))
        }
    }

    fun `a reload samples the rate before a world switch and a tab rebuild uses the new world`() {
        val session = CreativeTestUtil.session()
        session.world.create()
        val creative = session.player.items.creative
        creative.update(false)
        val potion = creative.swiftness()
        assertTrue(potion in creative.search.search(":03:00"))
        session.world.ticks.state(10.0f, false)
        assertTrue(potion in creative.search.search(":03:00"))
        session.language = translated()
        session.world.clear()
        session.world.create()
        assertEquals(ContainerTooltips.buildLines(session, potion)[1].message, "Speed (03:00)")
        assertFalse(creative.update(false))
        assertTrue(potion in creative.search.search(":06:00"))
        session.registries.putSynced(painting, emptyList())
        assertTrue(creative.update(false))
        assertTrue(creative.swiftness() in creative.search.search(":03:00"))
        assertFalse(creative.swiftness() in creative.search.search(":06:00"))
    }
}
