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


package org.libreblock.gui.rendering.camera.shaking

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

/** Camera shaking: hand sway, damage tilt and walk bobbing. */
class CameraShakingTest {

    private fun assertMatrix(expected: Mat4f, actual: Mat4f, delta: Float = 1.0E-4f) {
        for (row in 0 until 4) for (column in 0 until 4) {
            assertEquals(expected[row, column], actual[row, column], delta, "[$row, $column]")
        }
    }

    private fun expected(block: MMat4f.() -> Unit) = MMat4f().apply(block).unsafe

    @Test
    fun `bob at half phase`() {
        val matrix = MMat4f()
        CameraShaking.bob(matrix, 0.5f, 0.5f, 0.1f, 0.1f, 0.0f)
        assertMatrix(expected {
            translateAssign(-0.05f, 0.0f, 0.0f)
            rotateZAssign((-0.3f).rad)
            rotateXAssign(0.0993f.rad)
        }, matrix.unsafe)
    }

    @Test
    fun `bob at quarter phase`() {
        val matrix = MMat4f()
        CameraShaking.bob(matrix, 0.25f, 0.25f, 0.1f, 0.1f, 0.0f)
        assertMatrix(expected {
            translateAssign(-0.035355f, -0.070711f, 0.0f)
            rotateZAssign((-0.212132f).rad)
            rotateXAssign(0.2763f.rad)
        }, matrix.unsafe)
    }

    @Test
    fun `hurt tilt`() {
        val matrix = MMat4f()
        CameraShaking.damageTilt(matrix, 9.0f - 0.5f, 10, 0.0f, null, 1.0f)
        assertMatrix(expected { rotateZAssign((-13.967f).rad) }, matrix.unsafe)
    }

    @Test
    fun `hurt tilt from the front tips the view down without moving the eye`() {
        val matrix = MMat4f()
        CameraShaking.damageTilt(matrix, 9.0f - 0.5f, 10, 90.0f, null, 1.0f)
        assertMatrix(expected { rotateXAssign(13.967f.rad) }, matrix.unsafe)
        val eye = matrix.unsafe * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(0.0f, eye.x, 1.0E-6f); assertEquals(0.0f, eye.y, 1.0E-6f); assertEquals(0.0f, eye.z, 1.0E-6f)
        val ahead = matrix.unsafe * Vec4f(0.0f, 0.0f, -2.0f, 1.0f)
        assertEquals(0.0f, ahead.x, 1.0E-4f); assertEquals(0.48271f, ahead.y, 1.0E-4f); assertEquals(-1.94086f, ahead.z, 1.0E-4f)
    }

    @Test
    fun `hurt tilt vector of entity combat-visuals`() {
        val matrix = MMat4f()
        CameraShaking.damageTilt(matrix, 5.0f, 10, 45.0f, null, 1.0f)
        assertMatrix(expected { rotateYAssign((-45.0f).rad); rotateZAssign((-2.731264f).rad); rotateYAssign(45.0f.rad) }, matrix.unsafe, 1.0E-6f)
    }

    @Test
    fun `hurt tilt at start is zero`() {
        val matrix = MMat4f()
        CameraShaking.damageTilt(matrix, 10.0f, 10, 0.0f, null, 1.0f)
        assertMatrix(Mat4f(), matrix.unsafe, 1.0E-6f)
    }

    @Test
    fun `no tilt after hurt`() {
        assertFalse(CameraShaking.damageTilt(MMat4f(), -0.5f, 10, 0.0f, null, 1.0f))
    }

    @Test
    fun `never hurt camera at residual 0 applies no tilt`() {
        val matrix = MMat4f()
        assertFalse(CameraShaking.damageTilt(matrix, 0.0f, 10, 0.0f, null, 1.0f))
        assertMatrix(Mat4f(), matrix.unsafe, 0.0f)
    }

    @Test
    fun `death roll at 0 hurt ticks still applies`() {
        assertTrue(CameraShaking.damageTilt(MMat4f(), 0.0f, 10, 0.0f, 20.0f, 1.0f))
    }

    @Test
    fun `dead roll`() {
        val matrix = MMat4f()
        CameraShaking.damageTilt(matrix, -1.0f, 10, 0.0f, 20.0f, 1.0f)
        assertMatrix(expected { rotateZAssign(3.6364f.rad) }, matrix.unsafe)
        val capped = MMat4f()
        CameraShaking.damageTilt(capped, -1.0f, 10, 0.0f, 25.0f, 1.0f)
        assertMatrix(matrix.unsafe, capped.unsafe, 1.0E-6f)
    }

    @Test
    fun `distortion scale`() {
        assertEquals(0.629378f, CameraShaking.distortionScale(1.0f), 1.0E-6f)
        assertEquals(1.58887f, 1.0f / CameraShaking.distortionScale(1.0f), 1.0E-5f)
        assertEquals(0.869334f, CameraShaking.distortionScale(0.5f), 1.0E-6f)
        assertEquals(1.150306f, 1.0f / CameraShaking.distortionScale(0.5f), 1.0E-5f)
    }

    @Test
    fun `distortion without rotation scales x`() {
        val matrix = MMat4f()
        CameraShaking.distortion(matrix, 1.0f, 0.0f)
        assertMatrix(expected { scaleAssign(1.58887f, 1.0f, 1.0f) }, matrix.unsafe)
        assertFalse(CameraShaking.distortion(MMat4f(), 0.0f, 10.0f))
    }

    @Test
    fun `nausea distorts a copy and leaves the hand matrix tilted only`() {
        val matrix = MMat4f()
        CameraShaking.damageTilt(matrix, 5.0f, 10, 0.0f, null, 1.0f)
        val world = CameraShaking.distorted(matrix, 1.0f, 0.0f)!!
        assertMatrix(expected { rotateZAssign((-2.731264f).rad) }, matrix.unsafe)
        assertMatrix(expected { rotateZAssign((-2.731264f).rad); scaleAssign(1.58887f, 1.0f, 1.0f) }, world.unsafe)
        assertEquals(null, CameraShaking.distorted(matrix, 0.0f, 0.0f))
    }

    @Test
    fun `distortion axis`() {
        val half = (sqrt(2.0) / 2.0).toFloat()
        val rotation = CameraShaking.rotation(90.0f.rad)
        val axis = rotation * Vec4f(0.0f, half, half, 1.0f)
        assertEquals(0.0f, axis.x, 1.0E-6f); assertEquals(half, axis.y, 1.0E-6f); assertEquals(half, axis.z, 1.0E-6f)
        val x = rotation * Vec4f(1.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(0.0f, x.x, 1.0E-6f); assertEquals(half, x.y, 1.0E-6f); assertEquals(-half, x.z, 1.0E-6f)
    }
}
