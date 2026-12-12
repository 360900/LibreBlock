/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenSpec.Controls
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Layout test vectors of spec ui/pack-selection. */
class PackScreenSpecTest {

    private fun list(width: Int, height: Int, packs: Int, selected: Boolean = false) = PackList().apply {
        left = if (selected) PackScreenSpec.selectedLeft(width) else PackScreenSpec.availableLeft(width)
        this.height = PackScreenSpec.listHeight(height)
        repeat(packs) { add(PackScreenModelTest.folder("file/$it")) }
    }

    @Test
    fun `header stack`() {
        var header = PackScreenSpec.header(427, 111, 251)
        assertEquals(listOf(Point(158, 4), Point(88, 17), Point(113, 30)), listOf(header.title, header.hint, header.search))
        header = PackScreenSpec.header(854, 111, 251)
        assertEquals(listOf(Point(371, 4), Point(301, 17), Point(326, 30)), listOf(header.title, header.hint, header.search))
        assertEquals(Point(327, 30), PackScreenSpec.header(854, 111, 200).search)
        assertEquals(49, 4 + 9 + 4 + 9 + 4 + PackScreenSpec.SEARCH_HEIGHT + 4)
    }

    @Test
    fun `a header stack wider than the screen starts at 0`() {
        val header = PackScreenSpec.header(320, 111, 340)
        assertEquals(listOf(Point(114, 4), Point(0, 17), Point(70, 30)), listOf(header.title, header.hint, header.search))
    }

    @Test
    fun `lists`() {
        assertEquals(-2, PackScreenSpec.availableLeft(427))
        assertEquals(228, PackScreenSpec.selectedLeft(427))
        assertEquals(158, PackScreenSpec.listHeight(240))
        assertEquals(207, list(427, 240, 0).bottom)
        assertEquals(212, PackScreenSpec.availableLeft(854))
        assertEquals(442, PackScreenSpec.selectedLeft(854))
        assertEquals(398, PackScreenSpec.listHeight(480))
        assertEquals(447, list(854, 480, 0).bottom)
    }

    @Test
    fun `footer buttons`() {
        assertEquals(Point(59, 214), PackScreenSpec.folder(427, 240))
        assertEquals(Point(217, 214), PackScreenSpec.done(427, 240))
        assertEquals(Point(273, 454), PackScreenSpec.folder(854, 480))
        assertEquals(Point(431, 454), PackScreenSpec.done(854, 480))
        assertEquals(0, PackScreenSpec.folder(300, 240).x)
    }

    @Test
    fun `rows of three packs`() {
        val available = list(427, 240, 3)
        assertEquals(0, available.rowLeft)
        assertEquals(196, available.rowWidth)
        assertEquals(53, available.top(0) + 2)
        assertEquals(98, available.rowLeft + available.rowWidth / 2)
        assertEquals(64, available.top(1))
        assertEquals(Point(2, 66), Point(available.iconLeft, available.top(1) + 2))
        assertEquals(Point(36, 67), Point(available.iconLeft + PackScreenSpec.TEXT_LEFT, available.top(1) + 2 + PackScreenSpec.NAME_TOP))
        assertEquals(78, available.top(1) + 2 + PackScreenSpec.DESCRIPTION_TOP)
        assertEquals(100, available.top(2))
        val selected = list(427, 240, 3, true)
        assertEquals(230, selected.rowLeft)
        assertEquals(328, selected.rowLeft + selected.rowWidth / 2)
        assertEquals(232, selected.iconLeft)
        assertEquals(266, selected.iconLeft + PackScreenSpec.TEXT_LEFT)
        assertEquals(listOf(214, 312, 216), list(854, 480, 3).let { listOf(it.rowLeft, it.rowLeft + it.rowWidth / 2, it.iconLeft) })
        assertEquals(listOf(444, 542, 446), list(854, 480, 3, true).let { listOf(it.rowLeft, it.rowLeft + it.rowWidth / 2, it.iconLeft) })
    }

    @Test
    fun `scroll bar columns`() {
        assertEquals(192, list(427, 240, 0).barLeft)
        assertEquals(422, list(427, 240, 0, true).barLeft)
        assertEquals(406, list(854, 480, 0).barLeft)
        assertEquals(636, list(854, 480, 0, true).barLeft)
        val list = list(427, 240, 10)
        assertTrue(list.overBar(192.0, 49.0))
        assertTrue(list.overBar(198.0, 206.0))
        assertFalse(list.overBar(191.0, 100.0))
        assertFalse(list.overBar(195.0, 207.0))
        assertFalse(list(427, 240, 3).overBar(195.0, 100.0))
    }

    @Test
    fun `content and scrolling`() {
        var list = list(427, 240, 3)
        assertEquals(125, PackScreenSpec.content(3))
        assertFalse(list.canScroll)
        assertEquals(Pair(196, 157), Pair(list.rowWidth, list.textWidth))
        list = list(427, 240, 4)
        assertEquals(161, PackScreenSpec.content(4))
        assertEquals(3, list.maxScroll)
        assertEquals(Pair(190, 151), Pair(list.rowWidth, list.textWidth))
        assertEquals(95, list.rowWidth / 2)
        assertEquals(150, list.bar.handleHeight)
        list = list(427, 240, 10)
        assertEquals(377, PackScreenSpec.content(10))
        assertEquals(219, list.maxScroll)
        assertEquals(66, list.bar.handleHeight)
        list.scrollTo(219.0)
        assertEquals(141, list.bar.handleTop)
        assertFalse(list(854, 480, 10).canScroll)
        list = list(854, 480, 11)
        assertEquals(413, PackScreenSpec.content(11))
        assertEquals(15, list.maxScroll)
        assertEquals(383, list.bar.handleHeight)
    }

    @Test
    fun `wheel`() {
        val list = list(427, 240, 10)
        list.wheel(-1.0)
        assertEquals(18.0, list.scroll)
        assertEquals(46, list.top(1))
        assertEquals(33, list.top(0))
        list.scrollTo(210.0)
        list.wheel(-1.0)
        assertEquals(219.0, list.scroll)
        assertEquals(18.0, PackScreenSpec.wheel(0.0, -1.0, 219))
        assertEquals(219.0, PackScreenSpec.wheel(210.0, -1.0, 219))
    }

    @Test
    fun `dragging the scroll bar`() {
        val list = list(427, 240, 10)
        list.drag(100.0, 46.0)
        assertEquals(0.0, list.scroll)
        list.dragging = true
        list.drag(100.0, 46.0)
        assertEquals(46.0 * 219 / (158 - 66), list.scroll)
        list.drag(48.0, -1.0)
        assertEquals(0.0, list.scroll)
        list.drag(208.0, 1.0)
        assertEquals(219.0, list.scroll)
    }

    @Test
    fun `partial maximum`() {
        assertEquals(0, PackScreenSpec.partialMax(2, 240))
        assertEquals(3, PackScreenSpec.partialMax(3, 240))
        assertEquals(147, PackScreenSpec.partialMax(7, 240))
        assertEquals(0, PackScreenSpec.partialMax(0, 480))
    }

    @Test
    fun `select zone`() {
        val list = list(427, 240, 3)
        fun highlighted(x: Int, y: Int) = Controls.SELECT.inZone(x - list.iconLeft, y - list.top(1) - 2)
        assertTrue(highlighted(2, 66))
        assertTrue(highlighted(33, 97))
        assertFalse(highlighted(34, 66))
        assertEquals("transferable_list/select_highlighted", Controls.SELECT.sprite(0, 0))
        assertEquals("transferable_list/select", Controls.SELECT.sprite(32, 0))
    }

    @Test
    fun `selected zones`() {
        val list = list(427, 240, 3, true)
        val all = PackScreenSpec.controls(true, false, true, true)
        assertEquals(listOf(Controls.UNSELECT, Controls.MOVE_UP, Controls.MOVE_DOWN), all)
        fun highlighted(x: Int, y: Int) = all.filter { it.inZone(x - list.iconLeft, y - list.top(1) - 2) }
        assertEquals(listOf(Controls.UNSELECT), highlighted(247, 80))
        assertEquals(listOf(Controls.MOVE_UP), highlighted(248, 81))
        assertEquals(listOf(Controls.MOVE_DOWN), highlighted(248, 82))
        assertEquals(listOf(Controls.MOVE_DOWN), highlighted(263, 97))
        assertEquals(emptyList(), highlighted(264, 97))
        assertEquals("transferable_list/move_up_highlighted", Controls.MOVE_UP.sprite(16, 15))
        assertEquals("transferable_list/move_down", Controls.MOVE_DOWN.sprite(16, 15))
        assertEquals("transferable_list/unselect_highlighted", Controls.UNSELECT.sprite(15, 31))
    }

    @Test
    fun `shown controls`() {
        assertEquals(listOf(Controls.SELECT), PackScreenSpec.controls(false, true, true, true))
        assertEquals(listOf(Controls.MOVE_UP), PackScreenSpec.controls(true, true, true, false))
        assertEquals(listOf(Controls.UNSELECT, Controls.MOVE_DOWN), PackScreenSpec.controls(true, false, false, true))
    }

    @Test
    fun `incompatible fill`() {
        var list = list(427, 240, 3)
        assertEquals(listOf(1, 195, 65, 99), listOf(list.rowLeft + 1, list.rowLeft + list.rowWidth - 1, list.top(1) + 1, list.top(1) + 36 - 1))
        list = list(427, 240, 4)
        assertEquals(189, list.rowLeft + list.rowWidth - 1)
    }

    @Test
    fun `refresh countdown`() {
        val countdown = PackScreenSpec.Countdown()
        val refreshes = ArrayList<Int>()
        for (tick in 1..140) {
            if (countdown.tick(tick == 100)) refreshes += tick
            if (tick == 100) assertEquals(19, countdown.value)
        }
        assertEquals(listOf(119), refreshes)
        refreshes.clear()
        for (tick in 1..140) if (countdown.tick(tick == 100 || tick == 110)) refreshes += tick
        assertEquals(listOf(129), refreshes)
    }

    @Test
    fun `rejected alert button`() {
        assertEquals(Point(138, 136), PackScreenSpec.alertButton(427, 240, 2))
        assertEquals(Point(352, 176), PackScreenSpec.alertButton(854, 480, 2))
        assertEquals(216, PackScreenSpec.alertButton(427, 240, 20).y)
    }

    @Test
    fun `symlink warning column`() {
        val warning = PackScreenSpec.warning(427, 240, 60, 370, 3)
        assertEquals(Point(28, 82), warning.column)
        assertEquals(listOf(Point(28, 138), Point(153, 138), Point(278, 138)), warning.buttons)
        assertEquals(Point(28, 101), warning.message)
        assertEquals(Point(183, 82), warning.title)
    }
}
