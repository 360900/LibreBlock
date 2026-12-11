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

package org.libreblock.input.controls

import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class ScrollInputTest {

    private fun ScrollInput.vertical(offset: Double, sensitivity: Double = 1.0, discrete: Boolean = false) = accumulate(0.0, ScrollInput.scale(offset, sensitivity, discrete))[1]

    @Test
    fun `fractions accumulate`() {
        val scroll = ScrollInput()
        assertEquals(0, scroll.vertical(0.5))
        assertEquals(1, scroll.vertical(0.5))
    }

    @Test
    fun `sign change resets the remainder`() {
        val scroll = ScrollInput()
        assertEquals(0, scroll.vertical(0.6))
        assertEquals(0, scroll.vertical(-0.3))
        assertEquals(-1, scroll.vertical(-0.7))
    }

    @Test
    fun `discrete scrolling`() {
        val scroll = ScrollInput()
        assertEquals(0, scroll.vertical(0.2, 0.5, true))
        assertEquals(1, scroll.vertical(0.2, 0.5, true))
    }

    @Test
    fun `horizontal scrolling resets the vertical remainder`() {
        val scroll = ScrollInput()
        assertContentEquals(intArrayOf(0, 0), scroll.accumulate(0.0, 0.6))
        assertContentEquals(intArrayOf(0, 0), scroll.accumulate(0.5, 0.0))
        assertContentEquals(intArrayOf(0, 0), scroll.accumulate(0.0, 0.6))
    }

    @Test
    fun `hotbar steps by the sign`() {
        assertEquals(8, ScrollInput.hotbar(0, 1))
        assertEquals(0, ScrollInput.hotbar(8, -1))
        assertEquals(3, ScrollInput.hotbar(4, ScrollInput.wheel(ScrollInput().accumulate(0.0, 3.0))))
        assertEquals(5, ScrollInput.hotbar(4, ScrollInput.wheel(ScrollInput().accumulate(1.0, 0.0))))
    }

    @Test
    fun `spectator flight speed`() {
        assertEquals(0.055f, ScrollInput.flightSpeed(0.05f, 1))
        assertEquals(0.2f, ScrollInput.flightSpeed(0.2f, 1))
        assertEquals(0.065f, ScrollInput.flightSpeed(0.05f, 3), 1.0E-7f)
        assertEquals(0.0f, ScrollInput.flightSpeed(0.0f, -1))
    }

    @Test
    fun `wheel sensitivity slider`() {
        assertEquals(0.3162, ScrollInput.wheelSensitivity(-50), 1.0E-4)
        assertEquals("0.32", ScrollInput.wheelLabel(ScrollInput.wheelSensitivity(-50)))
        assertEquals(-31, ScrollInput.wheelSlider(0.5))
        assertEquals(0.01, ScrollInput.wheelSensitivity(-200), 1.0E-12)
        assertEquals(10.0, ScrollInput.wheelSensitivity(100), 1.0E-12)
        assertEquals("1.00", ScrollInput.wheelLabel(ScrollInput.wheelSensitivity(0)))
    }
}
