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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.gui.rendering.gui.gui.screen.spec.AdvancementStatsSpec.Side
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Test vectors of spec ui/screens: advancements window and statistics. */
class AdvancementStatsSpecTest {

    @Test
    fun `advancements window`() {
        val window = AdvancementStatsSpec.window(427, 240)
        assertEquals(Point(87, 50), window)
        assertEquals(Point(96, 68), AdvancementStatsSpec.inside(window))
        assertEquals(Point(95, 56), AdvancementStatsSpec.title(window))
        assertEquals(Point(213, 120), AdvancementStatsSpec.emptyText(window))
        assertEquals(Point(213, 172), AdvancementStatsSpec.sadLabel(window))
    }

    @Test
    fun `advancement tabs`() {
        val window = AdvancementStatsSpec.window(427, 240)
        val first = AdvancementStatsSpec.tab(0, window)!!
        assertEquals(Point(87, 22), Point(first.x, first.y))
        assertEquals(Point(93, 31), first.icon)
        assertEquals("advancements/tab_above_left_selected", first.sprite(true))
        assertEquals(183, AdvancementStatsSpec.tab(3, window)!!.x)
        assertEquals("advancements/tab_above_middle", AdvancementStatsSpec.tab(3, window)!!.sprite(false))
        assertEquals("advancements/tab_above_right", AdvancementStatsSpec.tab(7, window)!!.sprite(false))
        val below = AdvancementStatsSpec.tab(8, window)!!
        assertEquals(Side.BELOW, below.side)
        assertEquals(Point(87, 186), Point(below.x, below.y))
        val left = AdvancementStatsSpec.tab(17, window)!!
        assertEquals(Point(59, 78), Point(left.x, left.y))
        assertEquals("advancements/tab_left_bottom", AdvancementStatsSpec.tab(20, window)!!.sprite(false))
        val right = AdvancementStatsSpec.tab(21, window)!!
        assertEquals(Point(335, 50), Point(right.x, right.y))
        assertEquals("advancements/tab_right_top", right.sprite(false))
        assertNull(AdvancementStatsSpec.tab(26, window))
    }

    @Test
    fun `single root tab`() {
        val root = AdvancementStatsSpec.widget(0.0f, 0.0f)
        val bounds = AdvancementStatsSpec.bounds(listOf(root))
        assertEquals(AdvancementStatsSpec.Bounds(0, 28, 0, 27), bounds)
        val (sx, sy) = AdvancementStatsSpec.initialScroll(bounds)
        assertEquals(Pair(103, 43), Pair(sx, sy))
        val inside = AdvancementStatsSpec.inside(AdvancementStatsSpec.window(427, 240))
        assertEquals(Point(202, 111), Point(inside.x + sx + root.x + 3, inside.y + sy + root.y))
        assertEquals(Point(207, 116), Point(inside.x + sx + root.x + 8, inside.y + sy + root.y + 5))
        assertEquals(Point(28, 54), AdvancementStatsSpec.widget(1.0f, 2.0f))
    }

    @Test
    fun `tab scrolling clamps and rejects invalid bounds`() {
        assertEquals(5.0, AdvancementStatsSpec.scroll(5.0, -100.0, 0, 200, 234))
        assertEquals(-66.0, AdvancementStatsSpec.scroll(0.0, -100.0, 0, 300, 234))
        assertEquals(0.0, AdvancementStatsSpec.scroll(-10.0, 100.0, 0, 300, 234))
        assertThrows<IllegalArgumentException> { AdvancementStatsSpec.scroll(0.0, -10.0, -300, 100, 234) }
        assertEquals(-5, AdvancementStatsSpec.tileOrigin(-21))
        assertEquals(5, AdvancementStatsSpec.tileOrigin(21))
    }

    @Test
    fun `hover fade and panel`() {
        assertEquals(0.06f, AdvancementStatsSpec.fade(0.0f, true), 1.0e-6f)
        assertEquals(0.3f, AdvancementStatsSpec.fade(0.29f, true), 1.0e-6f)
        assertEquals(0.0f, AdvancementStatsSpec.fade(0.1f, false))
        assertEquals(76, AdvancementStatsSpec.fadeAlpha(0.3f))
        assertEquals(109, AdvancementStatsSpec.preferredWidth(50, 0))
        assertEquals(125, AdvancementStatsSpec.panelWidth(117, 100) + 0)
        assertEquals(26, AdvancementStatsSpec.titleBarHeight(1))
        assertEquals("advancements/goal_frame_obtained", AdvancementStatsSpec.frameSprite("goal", true))
    }

    @Test
    fun `statistics layout`() {
        assertEquals(Pair(28, 124), AdvancementStatsSpec.tabBar(427))
        assertEquals(listOf(28, 152, 276), List(3) { 28 + 124 * it })
        assertEquals(Pair(14, 98), AdvancementStatsSpec.tabBar(320))
        assertEquals(183, AdvancementStatsSpec.statsListHeight(240))
        val left = AdvancementStatsSpec.statsRowLeft(427)
        assertEquals(73, left)
        assertEquals(77, left + 4)
        assertEquals(347, left + 274)
        assertEquals(29, 26 + 3)
        assertEquals(0xFFBABABA.toInt(), AdvancementStatsSpec.rowColor(1))
        assertEquals(175, AdvancementStatsSpec.itemColumnRight(100, 0))
        assertEquals(157, AdvancementStatsSpec.itemHeader(100, 0))
        assertEquals(179, AdvancementStatsSpec.sortMark(100, 1))
    }

    @Test
    fun `statistic values`() {
        assertEquals("1.00 h", AdvancementStatsSpec.time(72000))
        assertEquals("30.0 s", AdvancementStatsSpec.time(600))
        assertEquals("0.50 min", AdvancementStatsSpec.time(601))
        assertEquals("50 cm", AdvancementStatsSpec.distance(50))
        assertEquals("0.51 m", AdvancementStatsSpec.distance(51))
        assertEquals("49.99 m", AdvancementStatsSpec.distance(4999))
        assertEquals("0.50 km", AdvancementStatsSpec.distance(50001))
        assertEquals("1.50", AdvancementStatsSpec.damage(15))
        assertEquals("1,234,567", AdvancementStatsSpec.default(1234567))
    }
}
