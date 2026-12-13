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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point

/** Layout vectors of spec ui/multiplayer-realms 2.4, 2.5, 3.3 and 3.4 at the GUI sizes of ui/screens. */
class ServerScreenLayoutTest {
    private val listWidth = ServerListEntry.ROW_WIDTH + 2 * 14

    @Test
    fun `direct connect places the address box at 116 and the buttons from a quarter of the height`() {
        val small = DirectConnectScreen.layout(427, 240)
        assertEquals(listOf(Point(113, 116), Point(113, 168), Point(113, 192)), small.drop(2))
        assertEquals(Point(113, 104), small[1])
        assertEquals(listOf(Point(140, 116), Point(140, 175), Point(140, 199)), DirectConnectScreen.layout(480, 270).drop(2))
        assertEquals(listOf(Point(380, 116), Point(380, 243), Point(380, 267)), DirectConnectScreen.layout(960, 540).drop(2))
    }

    @Test
    fun `add and edit server place the boxes at 66 and 106 and the buttons from a quarter of the height`() {
        val small = ServerEditScreen.layout(427, 240)
        assertEquals(listOf(Point(113, 66), Point(113, 106), Point(113, 132), Point(113, 174), Point(113, 198)), listOf(small[2], small[4], small[5], small[6], small[7]))
        assertEquals(listOf(Point(113, 54), Point(113, 94)), listOf(small[1], small[3]))
        val large = ServerEditScreen.layout(960, 540)
        assertEquals(listOf(Point(380, 66), Point(380, 106), Point(380, 207), Point(380, 249), Point(380, 273)), listOf(large[2], large[4], large[5], large[6], large[7]))
    }

    @Test
    fun `multiplayer screen has a 33 header and two button rows centred in a 60 footer`() {
        assertEquals(listOf(Point(59, 12), Point(61 - 14, 33), Point(59, 188), Point(59, 212)), MultiplayerScreen.layout(427, 240, listWidth))
        assertEquals(listOf(Point(86, 12), Point(88 - 14, 33), Point(86, 218), Point(86, 242)), MultiplayerScreen.layout(480, 270, listWidth))
        assertEquals(listOf(Point(326, 12), Point(328 - 14, 33), Point(326, 488), Point(326, 512)), MultiplayerScreen.layout(960, 540, listWidth))
    }
}
