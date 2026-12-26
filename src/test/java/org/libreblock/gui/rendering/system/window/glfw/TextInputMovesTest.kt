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

package org.libreblock.gui.rendering.system.window.glfw

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.window.glfw.TextInputMoves.Companion.REST
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextInputMovesTest {
    private val moves = TextInputMoves()

    @Test
    fun `a line that is typed is reported once, where it ends`() {
        val reported = ArrayList<Int>()
        var applied: Int? = null
        for (frame in 0 until 400) {
            val area = minOf(frame / 4, 50) // a letter each 40 ms
            if (area != applied && moves.due(area, composing = false, now = frame * REST / 30)) {
                applied = area
                reported += area
            }
        }
        assertEquals(listOf(50), reported)
    }

    @Test
    fun `a composition gets its place at once, however long the cursor moved before`() {
        for (frame in 0 until 1000) assertEquals(false, moves.due(frame, composing = false, now = frame * REST / 30))
        for (frame in 1000 until 1010) assertTrue(moves.due(frame, composing = true, now = frame * REST / 30)) // it starts, and moves on
    }

    @Test
    fun `the first place of a composition is reported`() {
        assertEquals(false, moves.due(1, composing = false, now = 0))
        assertTrue(moves.due(2, composing = true, now = 1))
    }
}
