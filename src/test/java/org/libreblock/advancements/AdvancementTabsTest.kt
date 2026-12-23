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
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.advancements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementWidgetViews
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.advancement.tab.AdvancementOpenTabC2SP
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AdvancementTabsTest {
    private val sent: MutableList<PlayC2SPacket> = mutableListOf()
    private val advancements = ClientAdvancements { sent += it }
    private val opened get() = sent.filterIsInstance<AdvancementOpenTabC2SP>().map { it.tab!!.path }

    private fun id(path: String) = ResourceLocation("minecraft", path)

    private fun display(background: Boolean) = AdvancementDisplay(ChatComponent.of("T"), ChatComponent.of("D"), ItemStackTemplate(1, 1, ItemComponents.EMPTY), AdvancementFrames.TASK, if (background) id("b") else null, Vec2f.EMPTY)

    private fun entry(path: String, parent: String? = null, display: Boolean = true, background: Boolean = parent == null, x: Float = 0.0f, y: Float = 0.0f) =
        id(path) to Advancement(parent?.let { id(it) }, if (display) display(background) else null, emptySet(), listOf(listOf("x")), Vec2f(x, y))

    private fun update(vararg entries: Pair<ResourceLocation, Advancement>, reset: Boolean = false) = advancements.update(reset, entries.toList(), emptySet(), emptyMap(), true)

    @Test
    fun `window is centered`() {
        assertEquals(354, AdvancementTab.windowLeft(960))
        assertEquals(200, AdvancementTab.windowTop(540))
    }

    @Test
    fun `tab placement around the window`() {
        assertEquals(AdvancementTab.Box(354, 172, 28, 32, 6, 9, "advancements/tab_above_left"), AdvancementTab.box(0, 354, 200, false))
        assertEquals(AdvancementTab.Box(450, 172, 28, 32, 6, 9, "advancements/tab_above_middle_selected"), AdvancementTab.box(3, 354, 200, true))
        assertEquals(AdvancementTab.Box(578, 172, 28, 32, 6, 9, "advancements/tab_above_right"), AdvancementTab.box(7, 354, 200, false))
        assertEquals(AdvancementTab.Box(354, 336, 28, 32, 6, 6, "advancements/tab_below_left"), AdvancementTab.box(8, 354, 200, false))
        assertEquals(AdvancementTab.Box(578, 336, 28, 32, 6, 6, "advancements/tab_below_right"), AdvancementTab.box(15, 354, 200, false))
        assertEquals(AdvancementTab.Box(326, 200, 32, 28, 10, 5, "advancements/tab_left_top"), AdvancementTab.box(16, 354, 200, false))
        assertEquals(AdvancementTab.Box(326, 312, 32, 28, 10, 5, "advancements/tab_left_bottom"), AdvancementTab.box(20, 354, 200, false))
        assertEquals(AdvancementTab.Box(602, 200, 32, 28, 6, 5, "advancements/tab_right_top"), AdvancementTab.box(21, 354, 200, false))
        assertEquals(AdvancementTab.Box(602, 256, 32, 28, 6, 5, "advancements/tab_right_middle_selected"), AdvancementTab.box(23, 354, 200, true))
        assertEquals(AdvancementTab.Box(602, 312, 32, 28, 6, 5, "advancements/tab_right_bottom"), AdvancementTab.box(25, 354, 200, false))
    }

    @Test
    fun `tab hit test is strict`() {
        val box = AdvancementTab.box(0, 354, 200, false)
        assertTrue(box.contains(355.0f, 173.0f))
        assertFalse(box.contains(354.0f, 180.0f))
        assertFalse(box.contains(382.0f, 180.0f))
        assertFalse(box.contains(360.0f, 172.0f))
        assertFalse(box.contains(360.0f, 204.0f))
    }

    @Test
    fun `tabs need a background and are capped at 26`() {
        update(*Array(30) { entry("r$it") }, entry("plain", background = false))
        val tabs = AdvancementTab.build(advancements.tree, emptyList())
        assertEquals(26, tabs.size)
        assertEquals((0 until 26).map { "r$it" }, tabs.map { it.root.id.path })
        assertEquals((0 until 26).toList(), tabs.map { it.index })
    }

    @Test
    fun `widgets attach to the nearest displayed ancestor`() {
        update(entry("r"), entry("hidden", "r", display = false), entry("c", "hidden", x = 1.0f), entry("other", background = true), entry("o", "other"))
        val tab = AdvancementTab.build(advancements.tree, emptyList()).first()
        assertEquals(listOf("r", "c"), tab.widgets.keys.map { it.path })
        assertSame(tab.rootWidget, tab.widgets[id("c")]!!.parent)
        assertEquals(listOf(tab.widgets[id("c")]), tab.rootWidget.children)
    }

    @Test
    fun `widgets attach to an ancestor added after them`() {
        update(entry("a"), entry("c", "a", x = 2.0f))
        update(entry("b", "a", x = 1.0f), entry("c", "b", x = 2.0f))
        assertEquals(listOf("a", "c", "b"), advancements.tree.nodes.keys.map { it.path })
        val tab = AdvancementTab.build(advancements.tree, emptyList()).single()
        val b = tab.widgets[id("b")]!!
        val c = tab.widgets[id("c")]!!
        assertEquals(listOf(b), tab.rootWidget.children)
        assertEquals(listOf(c), b.children)
        assertSame(b, c.parent)
    }

    private fun tabs() = AdvancementTab.build(advancements.tree, emptyList()).associateBy { it.root.id.path }
    private fun AdvancementTab.widget(path: String) = widgets[id(path)]
    private fun remove(vararg ids: String) = advancements.update(false, emptyList(), ids.mapTo(LinkedHashSet()) { id(it) }, emptyMap(), true)

    private fun AdvancementTab.drawn(): List<String> {
        fun collect(widget: AdvancementWidget): List<String> = listOf(widget.node.id.path) + widget.children.flatMap { collect(it) }
        return collect(rootWidget)
    }

    private fun family() = update(entry("r"), entry("q"), entry("p", "r", x = 1.0f), entry("c", "p", x = 2.0f, y = 1.0f), entry("d", "c", x = 9.0f, y = 1.0f))

    @Test
    fun `a parent added again under the same root takes its old children at their own places`() {
        family()
        val old = advancements.tree[id("p")]!!
        update(entry("p", "r", x = 1.0f, y = 2.0f))
        val p = advancements.tree[id("p")]!!
        assertNotSame(old, p)
        assertTrue(p.children.isEmpty())
        assertSame(old, advancements.tree[id("c")]!!.parent)
        assertEquals(1.0f to 0.0f, old.x to old.y)
        val tab = tabs().getValue("r")
        val c = tab.widget("c")!!
        assertSame(p, c.parent!!.node)
        assertEquals(56 to 27, c.x to c.y)
        assertEquals(listOf("r", "p", "c", "d"), tab.drawn())
    }

    @Test
    fun `a child of a parent sent again under another root is hovered but not drawn`() {
        family()
        update(entry("p", "q", x = 1.0f))
        val r = tabs().getValue("r")
        assertEquals(listOf("r", "c", "d"), r.widgets.keys.map { it.path })
        assertEquals(listOf("r"), r.drawn())
        val c = r.widget("c")!!
        assertNull(c.parent)
        assertEquals(listOf(r.widget("d")), c.children)
        assertEquals(9 * 28 + 28, r.maxX)
        assertEquals(27 + 27, r.maxY)
        r.tick(r.sx + c.x + 5, r.sy + c.y + 5) { null }
        assertSame(c, r.hovered)
        assertEquals(listOf("q", "p"), tabs().getValue("q").drawn())
        update(entry("c", "p", x = 2.0f, y = 1.0f))
        val q = tabs().getValue("q")
        assertEquals(listOf("q", "p", "c"), q.drawn())
        assertSame(q.widget("p"), q.widget("c")!!.parent)
    }

    @Test
    fun `a parent that loses its display detaches its old children`() {
        family()
        update(entry("p", "r", display = false))
        val r = tabs().getValue("r")
        assertNull(r.widget("p"))
        assertNull(r.widget("c")!!.parent)
        assertEquals(listOf("r"), r.drawn())
    }

    @Test
    fun `a parent that gains a display keeps its old children on their ancestor`() {
        update(entry("r"), entry("p", "r", display = false), entry("c", "p", x = 2.0f))
        update(entry("p", "r", x = 1.0f))
        var r = tabs().getValue("r")
        assertSame(r.rootWidget, r.widget("c")!!.parent)
        assertEquals(listOf("r", "p", "c"), r.drawn())

        update(entry("r", display = false), entry("p", "r"), entry("c", "p", x = 2.0f), reset = true)
        update(entry("r"))
        r = tabs().getValue("r")
        assertSame(r.widget("p"), r.widget("c")!!.parent)
        assertNull(r.widget("p")!!.parent)
        assertEquals(listOf("r"), r.drawn())
    }

    @Test
    fun `children of a former root have no widget`() {
        for (change in listOf(entry("p", "r"), entry("p", display = false), entry("p", background = false))) {
            update(entry("r"), entry("p"), entry("c", "p"), reset = true)
            update(change)
            assertTrue(id("c") in advancements.tree.nodes)
            assertTrue(tabs().values.none { id("c") in it.widgets })
        }
    }

    @Test
    fun `a child that becomes a root leaves its children in the old tab`() {
        family()
        update(entry("p"))
        val tabs = tabs()
        assertEquals(setOf("r", "q", "p"), tabs.keys)
        assertEquals(listOf("p"), tabs.getValue("p").drawn())
        assertNull(tabs.getValue("r").widget("c")!!.parent)
        assertEquals(listOf("r"), tabs.getValue("r").drawn())
    }

    @Test
    fun `removing a parent added again keeps its old children`() {
        family()
        update(entry("p", "r"), entry("e", "p"))
        remove("p")
        assertEquals(listOf("r", "q", "c", "d"), advancements.tree.nodes.keys.map { it.path })
        remove("r")
        assertEquals(listOf("q"), advancements.tree.nodes.keys.map { it.path })
    }

    @Test
    fun `removing the old parent removes the old children and the new node but not its children`() {
        family()
        update(entry("p", "q"))
        update(entry("n", "p"))
        remove("r")
        assertEquals(listOf("q", "n"), advancements.tree.nodes.keys.map { it.path })
        val q = tabs().getValue("q")
        assertNull(q.widget("n")!!.parent)
        assertEquals(listOf("q"), q.drawn())
    }

    @Test
    fun `an advancement in the tree can become its own child`() {
        family()
        val old = advancements.tree[id("p")]!!
        update(entry("p", "p"))
        val p = advancements.tree[id("p")]!!
        assertSame(old, p.parent)
        assertEquals(listOf(p), old.children.filter { it.id == p.id })
        update(entry("s", "s"))
        assertNull(advancements.tree[id("s")])
    }

    @Test
    fun `the node inserted last wins and earlier children keep the old one`() {
        update(entry("r"), entry("p", "q", x = 4.0f), entry("p", "r", x = 1.0f), entry("c", "p"), entry("q"))
        val p = advancements.tree[id("p")]!!
        assertEquals("q", p.parent!!.id.path)
        assertTrue(p.children.isEmpty())
        assertEquals("r", advancements.tree[id("c")]!!.parent!!.parent!!.id.path)
    }

    private fun scrollable(): AdvancementTabs {
        update(entry("a"), entry("a1", "a", x = 10.0f, y = 5.0f), entry("b"), entry("b1", "b", x = 10.0f, y = 5.0f))
        return AdvancementTabs(advancements).apply { open() }
    }

    private fun AdvancementTabs.assertScroll(x: Double, y: Double) = assertEquals(Pair(x, y), Pair(active!!.scrollX, active!!.scrollY))

    @Test
    fun `first drag only starts scrolling`() {
        val tabs = scrollable()
        tabs.active!!.scroll(-16.0, -24.0)
        tabs.assertScroll(-53.0, -49.0)
        assertNull(tabs.cursor())
        tabs.drag(true, 100.0, 100.0)
        tabs.assertScroll(-53.0, -49.0)
        assertEquals(AdvancementTab.Cursor.RESIZE_ALL, tabs.cursor())
        tabs.drag(true, 100.0, 100.0)
        tabs.assertScroll(0.0, 0.0)
        tabs.drag(false, -10.0, -10.0)
        assertNull(tabs.cursor())
        tabs.drag(true, -10.0, -10.0)
        tabs.assertScroll(0.0, 0.0)
        tabs.release()
        tabs.drag(true, -10.0, -10.0)
        tabs.assertScroll(0.0, 0.0)
    }

    @Test
    fun `an update does not interrupt a drag`() {
        val tabs = scrollable()
        tabs.drag(true, -5.0, -5.0)
        tabs.assertScroll(-37.0, -25.0)
        update(entry("c", "a"))
        assertEquals(AdvancementTab.Cursor.RESIZE_ALL, tabs.cursor())
        tabs.drag(true, -5.0, -5.0)
        tabs.assertScroll(-42.0, -30.0)
    }

    @Test
    fun `a drag continues on the tab the server selects and ends with the release`() {
        val tabs = scrollable()
        tabs.drag(true, -5.0, -5.0)
        advancements.selectFromServer(id("b"))
        tabs.drag(true, -5.0, -5.0)
        tabs.assertScroll(-42.0, -30.0)
        tabs.release()
        assertNull(tabs.cursor())
        advancements.selectFromServer(id("a"))
        tabs.drag(true, -5.0, -5.0)
        tabs.assertScroll(-37.0, -25.0)
    }

    @Test
    fun `rebuilds keep the view of the previous tab`() {
        update(entry("r"), entry("c", "r", x = 10.0f, y = 5.0f))
        val previous = AdvancementTab.build(advancements.tree, emptyList())
        previous.first().scroll(-10.0, -10.0)
        update(entry("c", "r", x = 1.0f, y = 1.0f))
        val tab = AdvancementTab.build(advancements.tree, previous).first()
        assertEquals(308, tab.maxX)
        assertEquals(162, tab.maxY)
        assertEquals(-47.0, tab.scrollX)
        assertEquals(-35.0, tab.scrollY)
        assertTrue(tab.centered)
    }

    @Test
    fun `opening selects and announces the first tab twice`() {
        update(entry("a"), entry("b"))
        advancements.selectFromServer(id("b"))
        val tabs = AdvancementTabs(advancements)
        tabs.open()
        assertEquals(listOf("a", "a"), opened)
        assertEquals("a", tabs.active!!.root.id.path)
        assertEquals("a", advancements.selected!!.id.path)
    }

    @Test
    fun `opening without tabs sends nothing`() {
        update(entry("a", background = false))
        val tabs = AdvancementTabs(advancements)
        tabs.open()
        assertNull(tabs.active)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `server selection of an unknown tab clears the open screen`() {
        update(entry("a"), entry("b"))
        val tabs = AdvancementTabs(advancements)
        tabs.open()
        advancements.selectFromServer(id("b"))
        assertEquals("b", tabs.active!!.root.id.path)
        advancements.selectFromServer(id("missing"))
        assertNull(tabs.active)
        assertEquals(listOf("a", "a"), opened)
    }

    @Test
    fun `clicking a tab announces it even when selected`() {
        update(entry("a"), entry("b"))
        val tabs = AdvancementTabs(advancements)
        tabs.open()
        tabs.select(tabs.tabs[1])
        tabs.select(tabs.tabs[1])
        assertEquals(listOf("a", "a", "b", "b"), opened)
    }

    @Test
    fun `open screen replaces icons when an update reuses advancement ids`() {
        val root = entry("root")
        val child = entry("child", "root")
        update(root, child)
        val views = AdvancementWidgetViews { it.display.icon.item }
        val tabs = AdvancementTabs(advancements, views::rebuild)
        tabs.open()
        fun icons() = tabs.active!!.let { listOf(views[it.rootWidget], views[it.widgets.getValue(id("child"))]) }
        assertEquals(listOf(1, 1), icons())

        fun Advancement.icon(item: Int) = copy(display = display!!.copy(icon = ItemStackTemplate(item, 1, ItemComponents.EMPTY)))
        update(root.first to root.second.icon(2), child.first to child.second.icon(3), reset = true)
        assertEquals(listOf(2, 3), icons())
        update(child.first to child.second.icon(4))
        assertEquals(listOf(2, 4), icons())
    }

    @Test
    fun `updates rebuild the open screen`() {
        update(entry("a"))
        val tabs = AdvancementTabs(advancements)
        tabs.open()
        update(entry("b"), reset = true)
        assertEquals(listOf("b"), tabs.tabs.map { it.root.id.path })
        assertEquals("b", tabs.active!!.root.id.path)
        assertEquals(listOf("a", "a", "b"), opened)
        tabs.close()
        update(entry("c"))
        assertEquals(listOf("b"), tabs.tabs.map { it.root.id.path })
    }
}
