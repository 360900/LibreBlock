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

package org.libreblock.protocol.packets.s2c.play.entity.move

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class PositionRotationS2CPTest {

    private fun look(rotation: EntityRotation): Vec3d {
        val yaw = Math.toRadians(rotation.yaw.toDouble())
        val pitch = Math.toRadians(rotation.pitch.toDouble())
        return Vec3d(-sin(yaw) * cos(pitch), -sin(pitch), cos(yaw) * cos(pitch))
    }

    private fun assertClose(expected: Vec3d, actual: Vec3d) {
        assertTrue(abs(expected.x - actual.x) < 1.0E-9 && abs(expected.y - actual.y) < 1.0E-9 && abs(expected.z - actual.z) < 1.0E-9, "expected $expected, got $actual")
    }

    private fun rotate(velocity: Vec3d, from: EntityRotation, to: EntityRotation): Vec3d {
        val pitch = Math.toRadians((from.pitch - to.pitch).toDouble())
        val yaw = Math.toRadians((from.yaw - to.yaw).toDouble())
        val y = velocity.y * cos(pitch) + velocity.z * sin(pitch)
        val z = velocity.z * cos(pitch) - velocity.y * sin(pitch)
        return Vec3d(velocity.x * cos(yaw) + z * sin(yaw), y, z * cos(yaw) - velocity.x * sin(yaw))
    }

    @Test
    fun `velocity along the view follows a yaw change`() {
        val from = EntityRotation(30.0f, 10.0f)
        val to = EntityRotation(120.0f, 10.0f)
        assertClose(look(to), PositionRotationS2CP.rotate(look(from), from, to))
    }

    @Test
    fun `pitch is rotated about the x axis before the yaw`() {
        val from = EntityRotation(30.0f, 10.0f)
        val to = EntityRotation(120.0f, -40.0f)
        val expected = rotate(look(from), from, to)
        val actual = PositionRotationS2CP.rotate(look(from), from, to)
        assertTrue(abs(expected.x - actual.x) < 1.0E-4 && abs(expected.y - actual.y) < 1.0E-4 && abs(expected.z - actual.z) < 1.0E-4, "expected $expected, got $actual")
    }

    @Test
    fun `unchanged rotation keeps velocity`() {
        val rotation = EntityRotation(-75.0f, 20.0f)
        val velocity = Vec3d(0.3, -0.1, 0.7)
        assertClose(velocity, PositionRotationS2CP.rotate(velocity, rotation, rotation))
    }
}
