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


package org.libreblock.data.entities.entities.swing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.entities.entities.player.Hands

/** Spec rendering/camera rules 47 to 51. */
class SwingTest {

    @Test
    fun `duration 6`() {
        val swing = Swing()
        swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6)
        val values = mutableListOf<Float>()
        repeat(7) {
            swing.tick()
            values += swing.value
        }
        assertEquals(listOf(0.0f, 1 / 6.0f, 2 / 6.0f, 3 / 6.0f, 4 / 6.0f, 5 / 6.0f, 1.0f), values)
        swing.tick()
        assertNull(swing.active)
        assertEquals(0.0f, swing.value)
        assertEquals(1.0f, swing.value(0.0f))
    }

    @Test
    fun adjust() {
        assertEquals(5, Swing.adjust(6, 0, null))
        assertEquals(8, Swing.adjust(6, null, 0))
        assertEquals(5, Swing.adjust(6, 0, 0))
        assertEquals(6, Swing.adjust(6, null, null))
    }

    @Test
    fun `refused in first half`() {
        val swing = Swing()
        swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6)
        swing.tick()
        swing.tick()
        assertFalse(swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6))
        swing.tick()
        swing.tick()
        assertTrue(swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6))
        assertEquals(0, swing.ticks)
        assertEquals(3 / 6.0f, swing.value)
    }

    @Test
    fun `restart with another hand resets`() {
        val swing = Swing()
        swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6)
        repeat(5) { swing.tick() }
        assertTrue(swing.start(Hands.OFF, SwingTypes.WHACK, 6, 6))
        assertEquals(0.0f, swing.value)
        assertEquals(0.0f, swing.value0)
    }

    @Test
    fun `adjusted duration 0 ends on the second tick`() {
        val swing = Swing()
        swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 0)
        swing.tick()
        assertEquals(0.0f, swing.value)
        assertTrue(swing.active != null)
        swing.tick()
        assertNull(swing.active)
    }

    @Test
    fun `negative adjusted duration ends on the first tick`() {
        val swing = Swing()
        swing.start(Hands.MAIN, SwingTypes.WHACK, 6, -1)
        swing.tick()
        assertNull(swing.active)
    }

    @Test
    fun `wrapped value`() {
        val swing = Swing()
        swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6)
        repeat(4) { swing.tick() }
        assertEquals((2 / 6.0f + 3 / 6.0f) / 2.0f, swing.value(0.5f), 1.0E-6f)
    }

    @Test
    fun types() {
        assertEquals(SwingTypes.NONE, SwingTypes[0])
        assertEquals(SwingTypes.WHACK, SwingTypes[1])
        assertEquals(SwingTypes.STAB, SwingTypes[2])
        assertEquals(Pair(SwingTypes.WHACK, 6), SwingTypes.of(null, true))
    }
}
