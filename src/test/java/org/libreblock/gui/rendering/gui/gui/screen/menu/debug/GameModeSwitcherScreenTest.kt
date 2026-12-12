/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.debug

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.defaultSelection
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.nextMode
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.slotAt
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.slotX
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.slotY
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** ui/controls statement 66. */
class GameModeSwitcherScreenTest {

    @Test
    fun `initial highlight`() {
        assertEquals(Gamemodes.ADVENTURE, defaultSelection(Gamemodes.SURVIVAL, Gamemodes.ADVENTURE))
        assertEquals(Gamemodes.SURVIVAL, defaultSelection(Gamemodes.CREATIVE, null))
        assertEquals(Gamemodes.CREATIVE, defaultSelection(Gamemodes.SPECTATOR, null))
    }

    @Test
    fun `the switch key cycles creative survival adventure spectator`() {
        assertEquals(Gamemodes.SURVIVAL, nextMode(Gamemodes.CREATIVE))
        assertEquals(Gamemodes.ADVENTURE, nextMode(Gamemodes.SURVIVAL))
        assertEquals(Gamemodes.SPECTATOR, nextMode(Gamemodes.ADVENTURE))
        assertEquals(Gamemodes.CREATIVE, nextMode(Gamemodes.SPECTATOR))
    }

    @Test
    fun `slots on a 427 by 240 GUI`() {
        assertEquals(listOf(154, 185, 216, 247), (0..3).map { slotX(427, it) })
        assertEquals(89, slotY(240))
        assertEquals(0, slotAt(154, 89, 427, 240))
        assertEquals(1, slotAt(210, 114, 427, 240))
        assertEquals(3, slotAt(272, 100, 427, 240))
        assertNull(slotAt(180, 100, 427, 240))
        assertNull(slotAt(154, 115, 427, 240))
    }
}
