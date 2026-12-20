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
import org.libreblock.data.entities.EntityRotation
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MouseTurnTest {

    private fun yaw(sensitivity: Double, dx: Double, scoping: Boolean = false): Float {
        val turn = MouseTurn().turn(dx, 0.0, 0.016, sensitivity, false, scoping, false, false)
        return MouseTurn.rotate(EntityRotation(0.0f, 0.0f), turn[0], turn[1]).yaw
    }

    private fun pitch(pitch: Float, dy: Double, invertY: Boolean): Float {
        val turn = MouseTurn().turn(0.0, dy, 0.016, 0.5, false, false, false, invertY)
        return MouseTurn.rotate(EntityRotation(0.0f, pitch), turn[0], turn[1]).pitch
    }

    @Test
    fun `sensitivity factors`() {
        assertEquals(1.0000000894, 8.0 * MouseTurn.multiplier(0.5), 1.0E-9)
        assertEquals(15.0f, yaw(0.5, 100.0), 1.0E-4f)
        assertEquals(6.144f, yaw(1.0, 10.0), 1.0E-3f)
        assertEquals(0.096f, yaw(0.0, 10.0), 1.0E-3f)
        assertEquals(1.875f, yaw(0.5, 100.0, scoping = true), 1.0E-4f)
    }

    @Test
    fun `pitch is clamped and inverted`() {
        assertEquals(90.0f, pitch(80.0f, 100.0, false))
        assertEquals(-15.0f, pitch(0.0f, 100.0, true), 1.0E-4f)
        assertEquals(15.0f, pitch(0.0f, 100.0, false), 1.0E-4f)
    }

    @Test
    fun `yaw is not wrapped`() {
        assertEquals(370.0f, MouseTurn.rotate(EntityRotation(355.0f, 0.0f), 100.0, 0.0).yaw, 1.0E-3f)
    }

    @Test
    fun `non-finite turns are discarded`() {
        val rotation = MouseTurn.rotate(EntityRotation(10.0f, 20.0f), Double.NaN, Double.POSITIVE_INFINITY)
        assertEquals(EntityRotation(10.0f, 20.0f), rotation)
    }

    @Test
    fun `the previous rotation takes the whole turn and only a clamp`() {
        assertEquals(90.0f, MouseTurn.rotate(EntityRotation(0.0f, 90.0f), 0.0, 100.0).pitch)
        assertEquals(EntityRotation(15.0f, 90.0f), MouseTurn.rotateOld(EntityRotation(0.0f, 85.0f), 100.0, 100.0).let { EntityRotation(Math.round(it.yaw).toFloat(), it.pitch) })
        assertEquals(-90.0f, MouseTurn.rotateOld(EntityRotation(0.0f, -80.0f), 0.0, -2400.0).pitch)
        assertEquals(Float.NaN, MouseTurn.rotateOld(EntityRotation(10.0f, 20.0f), Double.NaN, 0.0).yaw)
    }

    @Test
    fun `smoother eases toward the target`() {
        val smoother = MouseTurn.Smoother()
        assertEquals(0.25, smoother.feed(10.0, 0.05), 1.0E-12)
        assertEquals(5.0, smoother.lastValue, 1.0E-12)
        assertEquals(0.36875, smoother.feed(0.0, 0.05), 1.0E-12)
        assertEquals(7.375, smoother.lastValue, 1.0E-12)
        assertEquals(0.61875, smoother.travelledValue, 1.0E-12)
        assertEquals(0.41890625, smoother.feed(0.0, 0.05), 1.0E-12)
        assertEquals(8.378125, smoother.lastValue, 1.0E-12)
    }

    @Test
    fun `smoother keeps a small remainder`() {
        val smoother = MouseTurn.Smoother(10.0, 9.9, 3.0)
        assertEquals(0.1, smoother.feed(0.0, 1.0), 1.0E-12)
        assertEquals(1.55, smoother.lastValue, 1.0E-12)
    }

    @Test
    fun `smoother with zero delta halves last`() {
        val smoother = MouseTurn.Smoother(5.0, 5.0, 4.0)
        assertEquals(0.0, smoother.feed(0.0, 1.0))
        assertEquals(2.0, smoother.lastValue)
    }

    @Test
    fun `smooth camera uses the smoothers`() {
        val turn = MouseTurn()
        val first = turn.turn(10.0, 0.0, 0.05, 0.5, true, false, false, false)
        assertEquals(10.0 * 8.0 * MouseTurn.multiplier(0.5) * 0.5 * 0.05 * 8.0 * MouseTurn.multiplier(0.5), first[0], 1.0E-9)
        val next = turn.turn(0.0, 0.0, 0.05, 0.5, true, false, false, false)
        assert(next[0] > 0.0)
    }

    @Test
    fun `sensitivity label`() {
        assertNull(MouseTurn.sensitivityPercent(0.0))
        assertNull(MouseTurn.sensitivityPercent(1.0))
        assertEquals(100, MouseTurn.sensitivityPercent(0.5))
        assertEquals(1, MouseTurn.sensitivityPercent(0.009))
    }
}
