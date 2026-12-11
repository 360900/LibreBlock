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


package org.libreblock.gui.rendering.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.input.controls.MouseTurn

/** Spec rendering/camera rules 13 to 16. */
class MouseTurnTest {

    @Test
    fun normal() {
        val turn = MouseTurn().turn(10.0, 0.0, 0.05, 0.5, false, false, false, false)
        assertEquals(1.5, turn[0] * MouseTurn.DEGREES_PER_UNIT, 1.0E-6)
    }

    @Test
    fun spyglass() {
        val turn = MouseTurn().turn(10.0, 0.0, 0.05, 0.5, false, true, false, false)
        assertEquals(0.1875, turn[0] * MouseTurn.DEGREES_PER_UNIT, 1.0E-6)
    }

    @Test
    fun smooth() {
        val turn = MouseTurn()
        assertEquals(0.0375, turn.turn(10.0, 0.0, 0.05, 0.5, true, false, false, false)[0] * MouseTurn.DEGREES_PER_UNIT, 1.0E-7)
        assertEquals(0.0553125, turn.turn(0.0, 0.0, 0.05, 0.5, true, false, false, false)[0] * MouseTurn.DEGREES_PER_UNIT, 1.0E-7)
        turn.turn(0.0, 0.0, 0.05, 0.5, false, false, false, false)
        assertEquals(0.0375, turn.turn(10.0, 0.0, 0.05, 0.5, true, false, false, false)[0] * MouseTurn.DEGREES_PER_UNIT, 1.0E-7)
    }
}
