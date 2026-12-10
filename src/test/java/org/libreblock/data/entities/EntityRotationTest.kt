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

package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.EntityRotation.Companion.interpolateYaw
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EntityRotationTest {

    @Test
    fun interpolation1() {
        assertEquals(50.0f, interpolateYaw(0.5f, 0.0f, 100.0f))
    }

    @Test
    fun interpolation2() {
        assertEquals(0.0f, interpolateYaw(-1.0f, 0.0f, 100.0f))
    }

    @Test
    fun interpolation3() {
        assertEquals(100.0f, interpolateYaw(2.0f, 0.0f, 100.0f))
    }

    @Test
    fun interpolation4() {
        assertEquals(-180.0f, interpolateYaw(0.1f, 180.0f, -180.0f))
    }

    @Test
    fun interpolation5() {
        assertEquals(-180.0f, interpolateYaw(0.9f, 180.0f, -180.0f))
    }

    @Test
    fun interpolation6() {
        assertEquals(-170.0f, interpolateYaw(0.5f, 180.0f, -160.0f))
    }

    @Test
    fun interpolation7() {
        assertEquals(150.0f, interpolateYaw(0.5f, 110.0f, -170.0f))
    }

    @Test
    fun front1() {
        val front = EntityRotation(10.0f, 20.0f).front
        assertEquals(front, Vec3f(-0.16317593f, -0.34202015f, 0.92541665f))
    }

    @Test
    fun front2() {
        val front = EntityRotation(-10.0f, -20.0f).front
        assertEquals(front, Vec3f(0.16317593f, 0.34202015f, 0.92541665f))
    }

    @Test
    fun front3() {
        val front = EntityRotation(-80.0f, 80.0f).front
        assertEquals(front, Vec3f(0.1710101f, -0.9848077f, 0.030153705f))
    }

    @Test
    fun up1() {
        val up = EntityRotation(10.0f, 0.0f).up
        assertEquals(0.0f, up.x, 1.0E-6f)
        assertEquals(1.0f, up.y, 1.0E-6f)
        assertEquals(0.0f, up.z, 1.0E-6f)
    }

    @Test
    fun `up looking straight down`() {
        val rotation = EntityRotation(-80.0f, 90.0f)
        val up = rotation.up
        val ahead = EntityRotation(-80.0f, 0.0f).front
        assertEquals(ahead.x, up.x, 1.0E-6f)
        assertEquals(0.0f, up.y, 1.0E-6f)
        assertEquals(ahead.z, up.z, 1.0E-6f)
        assertEquals(0.0f, up dot rotation.front, 1.0E-6f)
    }

    @Test
    fun `up looking straight up`() {
        val rotation = EntityRotation(-80.0f, -90.0f)
        val up = rotation.up
        val ahead = EntityRotation(-80.0f, 0.0f).front
        assertEquals(-ahead.x, up.x, 1.0E-6f)
        assertEquals(0.0f, up.y, 1.0E-6f)
        assertEquals(-ahead.z, up.z, 1.0E-6f)
        assertEquals(0.0f, up dot rotation.front, 1.0E-6f)
    }
}
