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

package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.shaking.CameraShaking

/** other/gaps-5 test vectors, Part 3. */
class HandFogTest {
    private val v = Vec3f(0.36f, -0.30f, -0.60f)
    private val level = CameraUtil.lookAt(Vec3f(8.0f, 70.0f, -3.0f), Vec3f(8.0f, 70.0f, -2.0f), Vec3f(0.0f, 1.0f, 0.0f))
    private val down = CameraUtil.lookAt(Vec3f(8.0f, 70.0f, -3.0f), Vec3f(8.0f, 69.0f, -3.0f), Vec3f(0.0f, 0.0f, 1.0f))

    private fun p(view: Mat4f) = HandFog.position(HandFog.rotation(view), v)

    @Test
    fun `lava tints the hand by the spherical distance`() {
        assertEquals(0.76131f, HandFog.spherical(p(level)), 1.0E-5f)
        assertEquals(0.76131f, HandFog.spherical(p(down)), 1.0E-5f)
        assertEquals(0.68175f, HandFog.amount(p(level), 0.25f, 1.0f, 172.8f, 192.0f), 1.0E-5f)
    }

    @Test
    fun `the cylindrical distance follows the camera orientation`() {
        assertEquals(0.69971f, HandFog.cylindrical(p(level)), 1.0E-5f)
        assertEquals(0.30f, kotlin.math.abs(p(level).y), 1.0E-6f)
        assertEquals(0.60f, HandFog.cylindrical(p(down)), 1.0E-6f)
        assertEquals(0.46861f, p(down).let { kotlin.math.sqrt(it.x * it.x + it.z * it.z) }, 1.0E-5f)
    }

    @Test
    fun `water and atmospheric fog`() {
        assertEquals(0.08424f, HandFog.amount(p(level), -8.0f, 96.0f, 172.8f, 192.0f), 1.0E-5f)
        assertEquals(0.0f, HandFog.amount(p(level), 100.0f, 192.0f, 172.8f, 192.0f))
        assertEquals(0.0f, HandFog.amount(p(down), 100.0f, 192.0f, 28.0f, 32.0f))
    }

    @Test
    fun `the fog position excludes the camera position`() {
        val rotation = HandFog.rotation(level)
        for (row in 0 until 3) assertEquals(0.0f, rotation[row, 3])
        assertEquals(HandFog.position(rotation, v), HandFog.position(HandFog.rotation(CameraUtil.lookAt(Vec3f.EMPTY, Vec3f(0.0f, 0.0f, 1.0f), Vec3f(0.0f, 1.0f, 0.0f))), v))
    }

    /** Statement 25: under the view rotation the pose draws where the tilt, bobbing and hand transforms put the vertex, and alone it gives the fog position. */
    @Test
    fun `the pose starts with the inverse view rotation`() {
        val shaking = MMat4f().apply {
            CameraShaking.damageTilt(this, 6.0f, 10, 30.0f, null, 1.0f)
            CameraShaking.bob(this, 2.3f, 2.2f, 0.08f, 0.07f, 0.5f)
        }.unsafe
        val hand = MMat4f().apply {
            HandTransforms.itemArm(this, 1.0f, 0.2f)
            rotateYAssign(20.0f.rad)
        }.unsafe
        val vertex = Vec3f(0.1f, 0.2f, -0.3f)
        val expected = (shaking * hand) * vertex
        for (view in listOf(level, down)) {
            val rotation = HandFog.rotation(view)
            val pose = HandFog.pose(rotation, shaking) * hand
            val drawn = (rotation * pose) * vertex
            assertEquals(expected.x, drawn.x, 1.0E-5f)
            assertEquals(expected.y, drawn.y, 1.0E-5f)
            assertEquals(expected.z, drawn.z, 1.0E-5f)
            val fog = pose * vertex
            val p = HandFog.position(rotation, expected)
            assertEquals(p.x, fog.x, 1.0E-5f)
            assertEquals(p.y, fog.y, 1.0E-5f)
            assertEquals(p.z, fog.z, 1.0E-5f)
            assertEquals(HandFog.spherical(expected), HandFog.spherical(fog), 1.0E-5f)
        }
    }
}
