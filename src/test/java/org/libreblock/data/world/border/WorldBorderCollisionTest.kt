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

package org.libreblock.data.world.border

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.Axes
import org.libreblock.data.registries.shapes.aabb.AABB
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldBorderCollisionTest {

    @Test
    fun `close test exact boundary`() {
        val border = WorldBorder()
        border.setSize(20.0) // edges ±10
        val box = AABB(7.7, 64.0, -0.3, 8.3, 65.8, 0.3).extend(0.0, 0.0, 0.1)
        assertFalse(border.isClose(8.0, 0.0, box))

        val boxClose = AABB(7.71, 64.0, -0.3, 8.31, 65.8, 0.3).extend(0.0, 0.0, 0.1)
        assertTrue(border.isClose(8.01, 0.0, boxClose))
    }

    @Test
    fun `movement sweep against fractional and integer border faces`() {
        val fractional = WorldBorder()
        fractional.setSize(20.5) // edges ±10.25 -> solid face at x = 11
        val box1 = AABB(9.7, 64.0, -0.3, 10.3, 65.8, 0.3)
        assertTrue(fractional.isClose(10.0, 0.0, box1.extend(1.0, 0.0, 0.0)))
        assertEquals(11.0, fractional.shape.x1)
        assertEquals(0.7, fractional.shape.calculateMaxDistance(box1, Vec3d.EMPTY, 1.0, Axes.X), 1.0E-12)

        val integer = WorldBorder()
        integer.setSize(20.0) // edges ±10
        val box2 = AABB(9.2, 64.0, -0.3, 9.8, 65.8, 0.3)
        assertTrue(integer.isClose(9.5, 0.0, box2.extend(1.0, 0.0, 0.0)))
        assertEquals(0.2, integer.shape.calculateMaxDistance(box2, Vec3d.EMPTY, 1.0, Axes.X), 1.0E-12)
    }

    @Test
    fun `box already poking through face can keep moving outward`() {
        val border = WorldBorder()
        border.setSize(20.0) // edges ±10
        val box = AABB(10.6, 64.0, -0.3, 11.2, 65.8, 0.3)
        assertTrue(border.isClose(10.9, 0.0, box.extend(0.5, 0.0, 0.0)))
        assertEquals(0.5, border.shape.calculateMaxDistance(box, Vec3d.EMPTY, 0.5, Axes.X), 1.0E-12)
    }

    @Test
    fun `zero width column fills all space for overlap but does not stop sweeps`() {
        val border = WorldBorder()
        border.setSize(0.0)
        assertTrue(border.shape.fillsAll)
        val box = AABB(-0.3, 64.0, -0.3, 0.3, 65.8, 0.3)
        assertTrue(border.shape.intersects(box))
        assertEquals(1.0, border.shape.calculateMaxDistance(box, Vec3d.EMPTY, 1.0, Axes.X))
    }

    @Test
    fun `entities leaving the border are stopped on every side`() {
        val border = WorldBorder()
        border.setSize(20.0) // edges ±10
        val west = AABB(-9.8, 64.0, -0.3, -9.2, 65.8, 0.3)
        assertEquals(-0.2, border.shape.calculateMaxDistance(west, Vec3d.EMPTY, -1.0, Axes.X), 1.0E-12)
        val east = AABB(9.2, 64.0, -0.3, 9.8, 65.8, 0.3)
        assertEquals(0.2, border.shape.calculateMaxDistance(east, Vec3d.EMPTY, 1.0, Axes.X), 1.0E-12)
        val north = AABB(-0.3, 64.0, -9.8, 0.3, 65.8, -9.2)
        assertEquals(-0.2, border.shape.calculateMaxDistance(north, Vec3d.EMPTY, -1.0, Axes.Z), 1.0E-12)
        val south = AABB(-0.3, 64.0, 9.2, 0.3, 65.8, 9.8)
        assertEquals(0.2, border.shape.calculateMaxDistance(south, Vec3d.EMPTY, 1.0, Axes.Z), 1.0E-12)
    }

    @Test
    fun `off-axis box slides along an outside face without phantom stops`() {
        val border = WorldBorder()
        border.setSize(20.0) // edges ±10
        val east = AABB(10.6, 64.0, 9.4, 11.2, 65.8, 9.8)
        assertEquals(1.0, border.shape.calculateMaxDistance(east, Vec3d.EMPTY, 1.0, Axes.Z), 1.0E-12)
        val corner = AABB(-11.2, 64.0, -11.2, -10.6, 65.8, -10.6)
        assertEquals(1.0, border.shape.calculateMaxDistance(corner, Vec3d.EMPTY, 1.0, Axes.X), 1.0E-12)
        assertEquals(1.0, border.shape.calculateMaxDistance(corner, Vec3d.EMPTY, 1.0, Axes.Z), 1.0E-12)
        val poking = AABB(9.7, 64.0, 10.6, 10.3, 65.8, 11.2)
        assertEquals(1.0, border.shape.calculateMaxDistance(poking, Vec3d.EMPTY, 1.0, Axes.X), 1.0E-12)
    }

    @Test
    fun `overlap requires positive volume`() {
        val border = WorldBorder()
        border.setSize(20.0) // edges ±10
        assertFalse(border.shape.intersects(AABB(9.4, 64.0, -0.3, 10.0, 65.8, 0.3)))
        assertFalse(border.shape.intersects(AABB(9.4, 64.0, -0.3, 10.0 + 0.3f.toDouble() - 0.3, 65.8, 0.3)))
        assertTrue(border.shape.intersects(AABB(9.5, 64.0, -0.3, 10.1, 65.8, 0.3)))
    }
}
