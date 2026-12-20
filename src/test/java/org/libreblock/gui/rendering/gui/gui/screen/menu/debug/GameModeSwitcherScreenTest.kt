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
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.ICON_INSET
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.SLOT_SIZE
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.defaultSelection
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.panelX
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.panelY
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Frame
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.State
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.nextMode
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.slotAt
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.slotX
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Companion.slotY
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** ui/controls statement 66 and the drawing of spec ui/gaps part B. */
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

    @Test
    fun `layout on a 480 by 270 GUI`() {
        assertEquals(178, panelX(480))
        assertEquals(77, panelY(270))
        assertEquals(listOf(181, 212, 243, 274), (0..3).map { slotX(480, it) })
        assertEquals(104, slotY(270))
        assertEquals(26, SLOT_SIZE)
        assertEquals(listOf(186, 217, 248, 279), (0..3).map { slotX(480, it) + ICON_INSET })
        assertEquals(109, slotY(270) + ICON_INSET)
    }

    @Test
    fun `layout on a 427 by 240 GUI`() {
        assertEquals(151, panelX(427))
        assertEquals(62, panelY(240))
        assertEquals(94, slotY(240) + ICON_INSET)
    }

    @Test
    fun `pointer test at 480 by 270`() {
        assertEquals(0, slotAt(206, 129, 480, 270))
        assertNull(slotAt(207, 110, 480, 270))
        assertEquals(1, slotAt(212, 104, 480, 270))
        assertNull(slotAt(181, 130, 480, 270))
    }

    private fun State.frame(x: Int = 0, y: Int = 0) = frame(x, y, 480, 270)

    @Test
    fun `the selection sprite appears on the second frame`() {
        val state = State(Gamemodes.SURVIVAL)
        assertEquals(Frame(Gamemodes.SURVIVAL, emptyList()), state.frame())
        assertEquals(Frame(Gamemodes.SURVIVAL, listOf(1)), state.frame())
    }

    @Test
    fun `the switch key moves the name first and the sprite one frame later`() {
        val state = State(Gamemodes.SURVIVAL)
        state.frame()
        state.frame()
        state.next()
        assertEquals(Frame(Gamemodes.ADVENTURE, listOf(1)), state.frame())
        assertEquals(Frame(Gamemodes.ADVENTURE, listOf(2)), state.frame())
    }

    @Test
    fun `hovering an earlier slot shows no sprite for a frame`() {
        val state = State(Gamemodes.ADVENTURE)
        state.frame(0, 0)
        state.frame(0, 0)
        assertEquals(Frame(Gamemodes.ADVENTURE, listOf(2)), state.frame(190, 110))
        assertEquals(Frame(Gamemodes.CREATIVE, emptyList()), state.frame(190, 110))
        assertEquals(Frame(Gamemodes.CREATIVE, listOf(0)), state.frame(190, 110))
    }

    @Test
    fun `hovering a later slot keeps the old sprite for a frame`() {
        val state = State(Gamemodes.CREATIVE)
        state.frame(0, 0)
        state.frame(0, 0)
        assertEquals(Frame(Gamemodes.CREATIVE, listOf(0)), state.frame(280, 110))
        assertEquals(Frame(Gamemodes.SPECTATOR, listOf(0)), state.frame(280, 110))
        assertEquals(Frame(Gamemodes.SPECTATOR, listOf(3)), state.frame(280, 110))
    }

    @Test
    fun `a pointer resting on a slot at open does not highlight it`() {
        val state = State(Gamemodes.CREATIVE)
        state.frame(220, 110)
        state.frame(220, 110)
        assertEquals(Frame(Gamemodes.CREATIVE, listOf(0)), state.frame(220, 110))
        state.frame(221, 110)
        assertEquals(Gamemodes.SURVIVAL, state.highlighted)
    }

    @Test
    fun `a resize restores the default and clears the sprites`() {
        val state = State(Gamemodes.CREATIVE)
        state.frame(0, 0)
        state.frame(250, 110)
        assertEquals(Gamemodes.ADVENTURE, state.highlighted)
        state.frame(0, 0)
        state.relayout()
        assertEquals(Gamemodes.CREATIVE, state.highlighted)
        assertEquals(Frame(Gamemodes.CREATIVE, emptyList()), state.frame(0, 0))
        assertEquals(Frame(Gamemodes.CREATIVE, listOf(0)), state.frame(0, 0))
    }

    @Test
    fun `a still frame draws without hover and keeps the recorded pointer`() {
        val state = State(Gamemodes.CREATIVE)
        state.frame(0, 0)
        state.relayout()
        assertEquals(Frame(Gamemodes.CREATIVE, emptyList()), state.still())
        assertEquals(Frame(Gamemodes.CREATIVE, listOf(0)), state.still())
        assertEquals(Gamemodes.CREATIVE, state.highlighted)
        assertEquals(Frame(Gamemodes.CREATIVE, listOf(0)), state.frame(250, 110))
        assertEquals(Gamemodes.ADVENTURE, state.highlighted)
    }
}
