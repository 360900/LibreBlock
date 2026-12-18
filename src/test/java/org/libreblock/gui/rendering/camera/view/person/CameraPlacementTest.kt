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


package org.libreblock.gui.rendering.camera.view.person

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.registries.shapes.aabb.AABB

/** Spec rendering/camera rules 9, 12 and 17 to 20. */
class CameraPlacementTest {
    private val eye = Vec3d(0.5, 65.62, 0.5)

    private fun assertVec(expected: Vec3d, actual: Vec3d, delta: Double = 1.0E-6) {
        assertEquals(expected.x, actual.x, delta)
        assertEquals(expected.y, actual.y, delta)
        assertEquals(expected.z, actual.z, delta)
    }

    @Test
    fun `standing camera`() {
        val position = Vec3d(10.5, 64.0, -3.5)
        for (partial in doubleArrayOf(0.0, 0.3, 1.0)) {
            assertVec(Vec3d(10.5, 65.62, -3.5), CameraPlacement.eye(position, position, 1.62, partial))
        }
    }

    @Test
    fun `frozen camera entity uses partial tick 1`() {
        assertEquals(1.0f, CameraPlacement.partial(true, 0.25f))
        assertEquals(0.25f, CameraPlacement.partial(false, 0.25f))
        val position = Vec3d(10.5, 64.0, -3.5)
        assertVec(Vec3d(12.5, 65.62, -3.5), CameraPlacement.eye(position, Vec3d(12.5, 64.0, -3.5), 1.62, CameraPlacement.partial(true, 0.25f).toDouble()))
    }

    @Test
    fun `other living camera entity turns by its head yaw`() {
        assertEquals(175.0f, CameraPlacement.headYaw(0.25f, 170.0f, -170.0f))
        assertEquals(-170.0f, CameraPlacement.headYaw(1.0f, 170.0f, -170.0f))
    }

    @Test
    fun `local player rotation interpolates by the partial tick`() {
        val previous = EntityRotation(170.0f, 10.0f)
        val current = EntityRotation(-170.0f, 30.0f)
        assertEquals(EntityRotation(175.0f, 15.0f), CameraPlacement.rotation(0.25f, previous, current))
        assertEquals(current, CameraPlacement.rotation(1.0f, previous, current))
    }

    @Test
    fun `minecart camera follows the interpolated cart`() {
        val cart = Vec3d(3.0, 64.0, 5.0)
        val riding = Vec3d(3.0, 64.1875, 5.0)
        val attachment = Vec3d(0.0, 0.6, 0.0)
        assertVec(Vec3d(2.25, 63.5875 + 1.62, 5.5), CameraPlacement.minecart(Vec3d(2.25, 64.0, 5.5), riding, cart, attachment, 1.62))
        assertVec(Vec3d(3.0, 65.2075, 5.0), CameraPlacement.minecart(cart, riding, cart, attachment, 1.62))
    }

    @Test
    fun `third person back and front`() {
        val rotation = EntityRotation(0.0f, 0.0f)
        assertVec(Vec3d(0.5, 65.62, -3.5), CameraPlacement.detach(eye, rotation, 4.0f))
        assertVec(Vec3d(0.5, 65.62, 4.5), CameraPlacement.detach(eye, CameraPlacement.front(rotation), 4.0f))
    }

    @Test
    fun `third person pitch 30`() {
        val rotation = EntityRotation(0.0f, 30.0f)
        assertVec(Vec3d(0.5, 67.62, -2.9641016), CameraPlacement.detach(eye, rotation, 4.0f))
        assertVec(Vec3d(0.5, 63.62, 3.9641016), CameraPlacement.detach(eye, CameraPlacement.front(rotation), 4.0f))
    }

    @Test
    fun `yaw 0 looks south and positive pitch looks down`() {
        assertVec(Vec3d(0.0, 0.0, 1.0), CameraPlacement.forward(EntityRotation(0.0f, 0.0f)))
        assertVec(Vec3d(0.0, -1.0, 0.0), CameraPlacement.forward(EntityRotation(0.0f, 90.0f)))
        assertVec(Vec3d(1.0, 0.0, 0.0), CameraPlacement.left(EntityRotation(0.0f, 0.0f)))
    }

    @Test
    fun `collision with a full block`() {
        val block = AABB(0.0, 65.0, -3.0, 1.0, 66.0, -2.0)
        val rotation = EntityRotation(0.0f, 0.0f)
        val distance = CameraPlacement.collide(eye, rotation, 4.0f, 70.0, 16.0 / 9.0) { start, direction -> block.raycast(start, direction)?.distance }
        assertEquals(2.4f, distance, 1.0E-5f)
        assertVec(Vec3d(0.5, 65.62, -1.9), CameraPlacement.detach(eye, rotation, distance), 1.0E-5)
    }

    @Test
    fun `collision ignores far hits`() {
        val block = AABB(0.0, 65.0, -13.0, 1.0, 66.0, -12.0)
        assertEquals(4.0f, CameraPlacement.collide(eye, EntityRotation(0.0f, 0.0f), 4.0f, 70.0, 16.0 / 9.0) { start, direction -> block.raycast(start, direction)?.distance })
    }

    @Test
    fun jitter() {
        val rotation = EntityRotation(0.0f, 0.0f)
        assertEquals(0.0871758, CameraPlacement.jitterLength(rotation, 70.0, 16.0 / 9.0), 1.0E-6)
        assertEquals(0.1, CameraPlacement.jitter(rotation, 70.0, 16.0 / 9.0))
        assertEquals(0.154, CameraPlacement.jitter(rotation, 110.0, 16.0 / 9.0), 1.0E-3)
    }

    @Test
    fun distance() {
        assertEquals(4.0f, CameraPlacement.distance(1.0f, 4.0f, null, null))
        assertEquals(8.0f, CameraPlacement.distance(2.0f, 4.0f, null, null))
        assertEquals(12.0f, CameraPlacement.distance(1.0f, 4.0f, 3.0f, 4.0f))
    }

    @Test
    fun sleeping() {
        assertEquals(EntityRotation(90.0f, 0.0f), CameraPlacement.sleeping(PersonView.BED_YAW[org.libreblock.data.direction.Directions.EAST]))
        assertEquals(EntityRotation(0.0f, 0.0f), CameraPlacement.sleeping(null as Float?))
        assertVec(Vec3d(0.5, 65.77, 0.5), CameraPlacement.sleeping(eye))
    }
}
