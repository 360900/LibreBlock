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
import org.libreblock.advancements.AdvancementTab.Fill
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdvancementTabTest {

    private fun node(path: String, parent: AdvancementNode?, x: Float, y: Float, hidden: Boolean = false): AdvancementNode {
        val display = AdvancementDisplay(ChatComponent.of("T"), ChatComponent.of("D"), ItemStackTemplate(1, 1, ItemComponents.EMPTY), AdvancementFrames.TASK, ResourceLocation("minecraft", "b"), Vec2f(x, y), hidden = hidden)
        val node = AdvancementNode(ResourceLocation("minecraft", path), Advancement(parent?.id, display, emptySet(), listOf(listOf("x"))), parent)
        node.x = x
        node.y = y
        parent?.children?.add(node)
        return node
    }

    private fun tab(vararg children: Pair<Float, Float>): AdvancementTab {
        val root = node("r", null, 0.0f, 0.0f)
        val tab = AdvancementTab(0, root)
        for ((index, position) in children.withIndex()) tab.add(node("c$index", root, position.first, position.second))
        tab.center()
        return tab
    }

    private fun AdvancementTab.assertScroll(x: Double, y: Double) {
        assertEquals(x, scrollX)
        assertEquals(y, scrollY)
    }

    @Test
    fun `single root is centered and does not scroll`() {
        val tab = tab()
        assertEquals(0, tab.rootWidget.x)
        assertEquals(0, tab.rootWidget.y)
        assertEquals(listOf(0, 28, 0, 27), listOf(tab.minX, tab.maxX, tab.minY, tab.maxY))
        tab.assertScroll(103.0, 43.0)
        assertFalse(tab.horizontal)
        assertFalse(tab.vertical)
        tab.wheel(1.0, -2.0)
        tab.assertScroll(103.0, 43.0)
    }

    @Test
    fun `wheel scrolling clamps`() {
        val tab = tab(10.0f to 5.0f)
        val child = tab.widgets.values.last()
        assertEquals(280, child.x)
        assertEquals(135, child.y)
        assertEquals(listOf(0, 308, 0, 162), listOf(tab.minX, tab.maxX, tab.minY, tab.maxY))
        tab.assertScroll(-37.0, -25.0)
        tab.wheel(1.0, -2.0)
        tab.assertScroll(-53.0, -49.0)
        tab.wheel(0.0, -2.0)
        tab.assertScroll(-53.0, -49.0)
    }

    @Test
    fun `first drag only starts scrolling`() {
        val tab = tab(10.0f to 5.0f)
        tab.scroll(-16.0, -24.0)
        tab.assertScroll(-53.0, -49.0)
        tab.drag(true, 100.0, 100.0)
        tab.assertScroll(-53.0, -49.0)
        assertEquals(AdvancementTab.Cursor.RESIZE_ALL, tab.cursor())
        tab.drag(true, 100.0, 100.0)
        tab.assertScroll(0.0, 0.0)
        tab.drag(false, -10.0, -10.0)
        assertNull(tab.cursor())
        tab.drag(true, -10.0, -10.0)
        tab.assertScroll(0.0, 0.0)
        tab.release()
        tab.drag(true, -10.0, -10.0)
        tab.assertScroll(0.0, 0.0)
    }

    @Test
    fun `cursor follows the scrollable axes`() {
        val horizontal = tab(10.0f to 0.0f)
        horizontal.drag(true, 0.0, 0.0)
        assertEquals(AdvancementTab.Cursor.RESIZE_HORIZONTAL, horizontal.cursor())
        val vertical = tab(0.0f to 5.0f)
        vertical.drag(true, 0.0, 0.0)
        assertEquals(AdvancementTab.Cursor.RESIZE_VERTICAL, vertical.cursor())
        val none = tab()
        none.drag(true, 0.0, 0.0)
        assertNull(none.cursor())
    }

    @Test
    fun `positions floor and nan is zero`() {
        val tab = tab(-0.5f to 0.1f, Float.NaN to Float.NaN)
        val widgets = tab.widgets.values.toList()
        assertEquals(-14, widgets[1].x)
        assertEquals(2, widgets[1].y)
        assertEquals(0, widgets[2].x)
        assertEquals(0, widgets[2].y)
    }

    @Test
    fun `invalid bounds are rejected`() {
        val tab = tab(-10.0f to 0.0f)
        assertTrue(runCatching { tab.checkBounds() }.isFailure)
        tab(10.0f to 5.0f).checkBounds()
    }

    @Test
    fun `line primitives`() {
        assertEquals(Fill(3, 7, 9, 8), AdvancementTab.horizontal(8, 3, 7))
        assertEquals(Fill(5, 11, 6, 20), AdvancementTab.vertical(5, 20, 10))
        assertNull(AdvancementTab.vertical(5, 10, 11))
        assertEquals(Fill(5, 10, 6, 11), AdvancementTab.vertical(5, 10, 10))
    }

    @Test
    fun `connection lines`() {
        assertEquals(listOf(Fill(23, 33, 41, 34), Fill(40, 60, 52, 61), Fill(40, 34, 41, 60)), AdvancementTab.lines(0, 0, 28, 27, 10, 20, false))
        assertEquals(
            listOf(
                Fill(23, 32, 41, 33), Fill(23, 33, 42, 34), Fill(23, 34, 41, 35),
                Fill(39, 59, 52, 60), Fill(39, 60, 52, 61), Fill(39, 61, 52, 62),
                Fill(39, 34, 40, 60), Fill(41, 34, 42, 60),
            ),
            AdvancementTab.lines(0, 0, 28, 27, 10, 20, true),
        )
    }

    @Test
    fun `hidden widgets show once done`() {
        val root = node("r", null, 0.0f, 0.0f)
        val tab = AdvancementTab(0, root)
        val widget = tab.add(node("h", root, 1.0f, 0.0f, hidden = true))!!
        assertFalse(widget.visible(null))
        assertFalse(widget.visible(AdvancementProgress.reconcile(listOf(listOf("x")), emptyMap())))
        assertTrue(widget.visible(AdvancementProgress.reconcile(listOf(listOf("x")), mapOf("x" to 1L))))
        assertEquals(56, tab.maxX)
        assertEquals(listOf(widget), tab.rootWidget.children)
    }

    @Test
    fun `background tiles keep the sign of the scroll`() {
        val tiles = AdvancementTab.tiles(-37, 43)
        assertEquals(17 * 10, tiles.size)
        assertEquals(Pair(-5 - 16, 11 - 16), tiles.first())
        assertEquals(Pair(-5 + 16 * 15, 11 + 16 * 8), tiles.last())
    }
}
