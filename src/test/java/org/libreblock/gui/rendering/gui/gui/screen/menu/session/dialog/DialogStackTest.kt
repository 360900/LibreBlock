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


package org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog

import org.junit.jupiter.api.Test
import org.libreblock.data.dialog.AfterAction
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog.DialogStack.Kinds
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DialogStackTest {

    private fun kind(screen: String) = when (screen[0]) {
        'D', 'N' -> Kinds.DIALOG
        'S' -> Kinds.WAITING
        'W' -> Kinds.WARNING
        else -> Kinds.OTHER
    }

    private fun show(vararg stack: String) = stack.toMutableList().also { DialogStack.show(it, "N", ::kind) }

    private fun clear(vararg stack: String) = stack.toMutableList().also { DialogStack.clear(it, ::kind) }

    @Test
    fun `dialogs replace dialogs and waiting screens`() {
        assertEquals(listOf("N"), show())
        assertEquals(listOf("N", "P"), show("P"))
        assertEquals(listOf("N", "P"), show("D", "P"))
        assertEquals(listOf("N", "P"), show("S", "P"))
        assertEquals(listOf("N"), show("D"))
    }

    @Test
    fun `dialogs behind a warning screen`() {
        assertEquals(listOf("W", "N", "P"), show("W", "D", "P"))
        assertEquals(listOf("W", "N", "S", "P"), show("W", "S", "P"))
        assertEquals(listOf("W", "N"), show("W"))
    }

    @Test
    fun `clear dialog`() {
        assertEquals(listOf("P"), clear("D", "P"))
        assertEquals(emptyList(), clear("D"))
        assertEquals(listOf("S", "P"), clear("S", "P"))
        assertEquals(listOf("P"), clear("P"))
        assertEquals(listOf("W", "P"), clear("W", "D", "P"))
        assertEquals(listOf("W", "S", "P"), clear("W", "S", "P"))
        assertEquals(emptyList(), clear())
    }

    @Test
    fun `after actions`() {
        fun transition(after: AfterAction) = mutableListOf("D", "P").also { DialogStack.transition(it, "D", after) { "S" } }
        assertEquals(listOf("D", "P"), transition(AfterAction.NONE))
        assertEquals(listOf("P"), transition(AfterAction.CLOSE))
        assertEquals(listOf("S", "P"), transition(AfterAction.WAIT_FOR_RESPONSE))
    }

    @Test
    fun `waiting screen back button`() {
        for (ticks in intArrayOf(0, 19)) assertFalse(WaitingForResponseScreen.state(ticks).visible)
        for ((ticks, countdown) in listOf(20 to 4, 40 to 3, 60 to 2, 80 to 1, 99 to 1)) {
            val state = WaitingForResponseScreen.state(ticks)
            assertTrue(state.visible)
            assertFalse(state.active)
            assertEquals(countdown, state.countdown)
        }
        val active = WaitingForResponseScreen.state(100)
        assertTrue(active.visible && active.active)
        assertNull(active.countdown)
    }

    @Test
    fun `reconfiguration disconnect delay`() {
        assertFalse(ReconfigureScreen.disconnectEnabled(599))
        assertTrue(ReconfigureScreen.disconnectEnabled(600))
    }
}
