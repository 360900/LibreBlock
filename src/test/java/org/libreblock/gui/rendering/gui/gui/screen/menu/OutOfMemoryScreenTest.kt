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

package org.libreblock.gui.rendering.gui.gui.screen.menu

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import kotlin.test.assertEquals

/** Test vectors of spec other/gaps-8 Part 1 (W 427, H 240). */
class OutOfMemoryScreenTest {

    @Test
    fun `memory message uses the standard translation key`() {
        assertEquals("outOfMemory.message", OutOfMemoryScreen.MESSAGE)
    }

    @Test
    fun `ten lines`() {
        val layout = OutOfMemoryScreen.layout(427, 240, 10)
        assertEquals(12, ScreenSpec.HeaderFooter(427, 240).titleY)
        assertEquals(Point(63, 63), layout.panel)
        assertEquals(98, layout.panelHeight)
        assertEquals(Point(59, 214), layout.toTitle)
        assertEquals(Point(217, 214), layout.quit)
    }

    @Test
    fun `sixteen lines move the panel up`() {
        val layout = OutOfMemoryScreen.layout(427, 240, 16)
        assertEquals(152, layout.panelHeight)
        assertEquals(55, layout.panel.y)
    }
}
