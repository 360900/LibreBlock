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

package org.libreblock.gui.rendering.camera

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.entities.EntityRotation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CameraUtilTest {

    @Test
    fun perspective() {
        val mat = CameraUtil.perspective(60.0f, 1.5f, 0.1f, 100.0f, false)
        val expected = Mat4f(
            -0.10407997f, 0.0f, 0.0f, 0.0f,
            0.0f, -0.15611996f, 0.0f, 0.0f,
            0.0f, 0.0f, 1.002002f, 0.2002002f,
            0.0f, 0.0f, -1.0f, 0.0f,
        )

        assertEquals(mat, expected)
    }

    private fun Mat4f.linearDepth(depth: Float) = this[2, 3] / (depth + this[2, 2])

    @Test
    fun `reversed depth with zero to one clip depth`() {
        val mat = CameraUtil.perspective(1.0f, 1.0f, 0.05f, 100.0f, true)
        assertEquals(0.05f / 99.95f, mat[2, 2], 1.0E-7f)
        assertEquals(5.0f / 99.95f, mat[2, 3], 1.0E-7f)
        assertEquals(0.05f, mat.linearDepth(1.0f), 1.0E-6f)
        assertEquals(0.09995f, mat.linearDepth(0.5f), 1.0E-6f)
        assertEquals(100.0f, mat.linearDepth(0.0f), 1.0E-3f)
    }

    @Test
    fun `reversed depth with minus one to one clip depth`() {
        val mat = CameraUtil.perspective(1.0f, 1.0f, 0.05f, 100.0f, false)
        assertEquals(100.05f / 99.95f, mat[2, 2], 1.0E-6f)
        assertEquals(10.0f / 99.95f, mat[2, 3], 1.0E-7f)
        assertEquals(0.05f, mat.linearDepth((1.0f - 0.5f) * 2.0f), 1.0E-6f)
        assertEquals(100.0f, mat.linearDepth((0.0f - 0.5f) * 2.0f), 1.0E-2f)
    }

    @Test
    fun `near maps to depth one and far to zero`() {
        val mat = CameraUtil.perspective(1.0f, 1.0f, 0.05f, 100.0f, true)
        val near = mat * Vec4f(0.0f, 0.0f, -0.05f, 1.0f)
        val far = mat * Vec4f(0.0f, 0.0f, -100.0f, 1.0f)
        assertEquals(1.0f, near.z / near.w, 1.0E-5f)
        assertEquals(0.0f, far.z / far.w, 1.0E-5f)
    }

    @Test
    fun `world far plane`() {
        assertEquals(2048.0f, MatrixHandler.farPlane(12, 128))
        assertEquals(2048.0f, MatrixHandler.farPlane(32, 128))
        assertEquals(2560.0f, MatrixHandler.farPlane(40, 128))
    }

    @Test
    fun layering() {
        assertEquals(4095.0f / 4096.0f, CameraUtil.layering(1.0f)[0, 0])
        assertEquals(4095.0f / 4096.0f, CameraUtil.layering(1.0f)[2, 2])
        assertEquals(1.0f, CameraUtil.layering(1.0f)[3, 3])
        assertEquals(4097.0f / 4096.0f, CameraUtil.layering(-1.0f)[1, 1])
        val ortho = CameraUtil.layering(1.0f, false)
        assertEquals(1.0f / 512.0f, ortho[2, 3])
        assertEquals(1.0f, ortho[2, 2])
    }

    @Test
    fun `forward layering in world space scales about the camera`() {
        // rendering/shaders-core 5 with bias −1 (the painting's forward Z offset): a point 4096 blocks ahead of the camera moves 1 block away
        val camera = Vec3f(3, 4, 5)
        val matrix = CameraUtil.layering(-1.0f, camera)
        val moved = matrix * Vec3f(3, 4, 5 + 4096)
        assertEquals(3.0f, moved.x, 1e-3f)
        assertEquals(4.0f, moved.y, 1e-3f)
        assertEquals(5.0f + 4097.0f, moved.z, 1e-3f)
        val same = matrix * camera
        assertEquals(5.0f, same.z, 1e-4f)
    }

    @Test
    fun `look at`() {
        val mat = CameraUtil.lookAt(Vec3f(3, 4, 5), Vec3f(1, 2, 3).normalize(), Vec3f(0, 0, 1))
        val expected = Mat4f(
            -0.78523135f, 0.6192025f, 0.0f, -0.12111592f,
            -0.42677248f, -0.5412044f, 0.7245433f, -0.17758131f,
            0.44863898f, 0.5689341f, 0.68922925f, -7.0677996f,
            0.0f, 0.0f, 0.0f, 1.0f,
        )

        assertEquals(mat, expected)
    }

    @Test
    fun `look straight down`() {
        val rotation = EntityRotation(30.0f, 90.0f)
        val eye = Vec3f(1, 2, 3)
        val mat = CameraUtil.lookAt(eye, eye + rotation.front, rotation.up)

        val below = mat * Vec4f(1.0f, 0.0f, 3.0f, 1.0f)
        assertEquals(0.0f, below.x, 1.0E-5f)
        assertEquals(0.0f, below.y, 1.0E-5f)
        assertEquals(-2.0f, below.z, 1.0E-5f)

        val ahead = EntityRotation(30.0f, 0.0f).front
        val top = mat * Vec4f(eye.x + ahead.x, eye.y - 1.0f, eye.z + ahead.z, 1.0f)
        assertEquals(0.0f, top.x, 1.0E-5f)
        assertEquals(1.0f, top.y, 1.0E-5f)
    }

    @Test
    fun `look straight down at large coordinates is finite`() {
        val rotation = EntityRotation(0.0f, 90.0f)
        val eye = Vec3f(100, 70, 200)
        val mat = CameraUtil.lookAt(eye, eye + rotation.front, rotation.up)
        for (row in 0 until 4) {
            for (col in 0 until 4) {
                assertTrue(mat[row, col].isFinite())
            }
        }
        val below = mat * Vec4f(100.0f, 68.0f, 200.0f, 1.0f)
        assertEquals(0.0f, below.x, 1.0E-5f)
        assertEquals(0.0f, below.y, 1.0E-5f)
        assertEquals(-2.0f, below.z, 1.0E-5f)
    }
}
