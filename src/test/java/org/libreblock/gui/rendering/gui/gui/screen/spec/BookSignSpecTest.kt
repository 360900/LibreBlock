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
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import kotlin.test.assertEquals

/** Test vectors of spec ui/screens: sign editor and books. */
class BookSignSpecTest {

    @Test
    fun `standing sign editor`() {
        assertEquals(90, BookSignSpec.boxWidth(0, false, 427))
        assertEquals(168, 427 / 2 - BookSignSpec.boxWidth(0, false, 427) / 2)
        val top = BookSignSpec.signTop(240, false)
        assertEquals(listOf(74, 84, 94, 104), List(4) { top + it * BookSignSpec.lineHeight(false) })
        assertEquals(12, ScreenSpec.HeaderFooter(427, 240).titleY)
        assertEquals(Point(138, 214), Point(ScreenSpec.HeaderFooter(427, 240).centerX(150), ScreenSpec.HeaderFooter(427, 240).footerButtonY))
    }

    @Test
    fun `hanging sign editor`() {
        assertEquals(60, BookSignSpec.boxWidth(0, true, 427))
        assertEquals(183, 427 / 2 - BookSignSpec.boxWidth(0, true, 427) / 2)
        val top = BookSignSpec.signTop(240, true)
        assertEquals(listOf(80, 89, 98, 107), List(4) { top + it * BookSignSpec.lineHeight(true) })
    }

    @Test
    fun `sign boxes widen for longer text up to the screen`() {
        assertEquals(120, BookSignSpec.boxWidth(120, false, 427))
        assertEquals(427, BookSignSpec.boxWidth(500, false, 427))
    }

    @Test
    fun `sign image and wood`() {
        val standing = BookSignSpec.signImage(427, 240, hanging = false, wall = false)
        assertEquals(213.5f - 46.8f, standing.x, 1.0e-4f)
        assertEquals(120.0f - 50.7f, standing.y, 1.0e-4f)
        assertEquals(101.4f, standing.height, 1.0e-4f)
        assertEquals(46.8f, BookSignSpec.signImage(427, 240, hanging = false, wall = true).height, 1.0e-4f)
        val hanging = BookSignSpec.signImage(427, 240, hanging = true, wall = false)
        assertEquals(72.0f, hanging.width, 1.0e-4f)
        assertEquals(120.0f - 72.0f, hanging.y, 1.0e-4f)
        assertEquals("dark_oak", BookSignSpec.wood("dark_oak_wall_hanging_sign"))
        assertEquals("pale_oak", BookSignSpec.wood("pale_oak_sign"))
        assertEquals("poplar", BookSignSpec.wood("poplar_wall_sign"))
        assertEquals("oak", BookSignSpec.wood("oak_wall_sign"))
        assertEquals("textures/gui/hanging_signs/cherry", BookSignSpec.signTexture("cherry", true))
    }

    @Test
    fun `book layout`() {
        assertEquals(117, BookSignSpec.bookLeft(427))
        assertEquals(265, BookSignSpec.indicatorRight(427))
        assertEquals(153, BookSignSpec.textX(427))
        assertEquals(listOf(32, 41), listOf(BookSignSpec.lineY(0), BookSignSpec.lineY(1)))
        assertEquals(Point(233, 159), BookSignSpec.next(427))
        assertEquals(Point(160, 159), BookSignSpec.previous(427))
        assertEquals(Point(113, 196), BookSignSpec.readingDone(427))
        assertEquals(Point(148, 28), BookSignSpec.editField(427))
        assertEquals(Point(113, 196), BookSignSpec.sign(427))
        assertEquals(Point(215, 196), BookSignSpec.editDone(427))
        assertEquals(Point(153, 50), BookSignSpec.titleBox(427))
    }

    @Test
    fun `book pages`() {
        assertEquals(Pair(false, true), BookSignSpec.pageButtons(0, 3))
        assertEquals(Pair(true, false), BookSignSpec.pageButtons(2, 3))
        assertEquals(Pair(false, false), BookSignSpec.pageButtons(0, 1))
        assertEquals(false, BookSignSpec.editNext(99))
        assertEquals(true, BookSignSpec.editNext(98))
        assertEquals(listOf("a", "", "b"), BookSignSpec.trimPages(listOf("a", "", "b", "", "")))
    }
}
