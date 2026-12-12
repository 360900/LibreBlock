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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** Test vectors of spec ui/gaps A5, A5a and A7. */
class ScreenRelayoutTest {

    @Test
    fun `keyboard focus on entry 7 of an options list scrolls it into view`() {
        val top = 33
        val bottom = 183
        val entryTop = top + ScreenRelayout.FIRST_OFFSET - 0 + 7 * 25
        assertEquals(210, entryTop)
        val scroll = ScreenRelayout.scrollIntoView(0.0, top, bottom, 7 * 25, 25, 10_000)
        assertEquals(54.0, scroll)
        assertEquals(156, top + ScreenRelayout.FIRST_OFFSET - scroll.toInt() + 7 * 25)
    }

    @Test
    fun `an entry already in view keeps the scroll`() {
        assertEquals(30.0, ScreenRelayout.scrollIntoView(30.0, 33, 183, 50, 25, 1000))
    }

    @Test
    fun `a shrunk list clamps the scroll and growing it again does not restore it`() {
        val heights = List(40) { 25 }
        assertEquals(1004, heights.sum() + ScreenRelayout.PADDING)
        assertEquals(504, ScreenRelayout.maxScroll(heights.sum(), 500))
        val shrunk = ScreenRelayout.resize(600.0, 33, 500, heights, null)
        assertEquals(504.0, shrunk)
        assertEquals(504.0, ScreenRelayout.resize(shrunk, 33, 400, heights, null))
    }

    @Test
    fun `language list on a 240 high GUI at index 20`() {
        assertEquals(292.0, ScreenRelayout.languageCentre(240, 20, 100))
        assertEquals(151, ScreenRelayout.languageListHeight(240))
        val entryTop = ScreenRelayout.LANGUAGE_HEADER + ScreenRelayout.FIRST_OFFSET - 292 + 18 * 20
        assertEquals(106, entryTop)
        assertEquals(68, entryTop - ScreenRelayout.LANGUAGE_HEADER - ScreenRelayout.MARGIN)
        assertEquals(61, 187 - entryTop - 18 - ScreenRelayout.MARGIN)
        assertEquals(292.0, ScreenRelayout.languageOpen(240, 20, 100))
    }

    @Test
    fun `language list at index 0`() {
        assertEquals(0.0, ScreenRelayout.languageCentre(240, 0, 100))
        assertEquals(0.0, ScreenRelayout.languageOpen(240, 0, 100))
    }

    @Test
    fun `language list at the last index`() {
        assertEquals(1650.0, ScreenRelayout.languageCentre(240, 99, 100))
        val entryTop = ScreenRelayout.LANGUAGE_HEADER + ScreenRelayout.FIRST_OFFSET - 1650 + 18 * 99
        assertEquals(170, entryTop)
        assertEquals(-3, 187 - entryTop - 18 - ScreenRelayout.MARGIN)
        assertEquals(1653, ScreenRelayout.maxScroll(18 * 100, 151))
        assertEquals(1653.0, ScreenRelayout.languageOpen(240, 99, 100))
    }

    @Test
    fun `an odd GUI height keeps the half pixel`() {
        assertEquals(291.5, ScreenRelayout.languageCentre(241, 20, 100))
        assertEquals(152, ScreenRelayout.languageListHeight(241))
        assertEquals(107, ScreenRelayout.LANGUAGE_HEADER + ScreenRelayout.FIRST_OFFSET - 291 + 18 * 20)
        assertEquals(291.5, ScreenRelayout.languageOpen(241, 20, 100))
    }

    @Test
    fun `scroll into view adds whole pixels to a fractional scroll`() {
        assertEquals(10.5, ScreenRelayout.scrollIntoView(20.5, 0, 100, 10, 18, 1000))
    }
}
