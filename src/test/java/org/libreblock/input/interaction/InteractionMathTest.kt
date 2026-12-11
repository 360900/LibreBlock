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

package org.libreblock.input.interaction

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.direction.Directions

/** combat/interaction: Terms (statements 3 and 4) and Placing blocks (statements 66 and 68). */
class InteractionMathTest {

    @Test
    fun `view vector pitch 90`() {
        val view = InteractionMath.view(90.0f, 0.0f)
        assertEquals(0.0, view.x)
        assertEquals(-1.0, view.y)
        assertEquals(0.0, view.z)
    }

    @Test
    fun `view vector pitch 0 is minus zero on y`() {
        val view = InteractionMath.view(0.0f, 0.0f)
        assertEquals(0.0, view.x)
        assertEquals((-0.0).toRawBits(), view.y.toRawBits())
        assertEquals(1.0, view.z)
    }

    @Test
    fun `approximate direction`() {
        assertEquals(Directions.DOWN, InteractionMath.approximate(0.0, 0.0, 0.0))
        assertEquals(Directions.NORTH, InteractionMath.approximate(Double.NaN, 0.0, 0.0))
        assertEquals(Directions.UP, InteractionMath.approximate(0.0, 4.5, 0.0))
        assertEquals(Directions.SOUTH, InteractionMath.approximate(0.0, 0.0, 3.2))
        assertEquals(Directions.WEST, InteractionMath.approximate(-1.0, 0.5, 0.5))
    }

    @Test
    fun `nearest looking directions pitch 30 yaw 30`() {
        assertArrayEquals(arrayOf(Directions.SOUTH, Directions.DOWN, Directions.WEST, Directions.EAST, Directions.UP, Directions.NORTH), InteractionMath.nearestLooking(30.0f, 30.0f))
    }

    @Test
    fun `nearest looking directions move the clicked face opposite to the front`() {
        assertArrayEquals(arrayOf(Directions.DOWN, Directions.SOUTH, Directions.WEST, Directions.EAST, Directions.UP, Directions.NORTH), InteractionMath.nearestLooking(30.0f, 30.0f, Directions.UP))
    }

    @Test
    fun `nearest vertical`() {
        assertEquals(Directions.UP, InteractionMath.nearestVertical(-0.1f))
        assertEquals(Directions.DOWN, InteractionMath.nearestVertical(0.0f))
    }

    @Test
    fun `horizontal direction yaw 89_9`() {
        assertEquals(Directions.WEST, InteractionMath.horizontal(89.9f))
        assertEquals(Directions.SOUTH, InteractionMath.horizontal(0.0f))
        assertEquals(Directions.NORTH, InteractionMath.horizontal(180.0f))
        assertEquals(Directions.EAST, InteractionMath.horizontal(-90.0f))
    }
}
