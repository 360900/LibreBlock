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

package org.libreblock.gui.rendering.sky

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.junit.jupiter.api.Test
import org.libreblock.data.world.environment.EndFlash
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.shaking.CameraShaking
import kotlin.math.PI
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of rendering/sky: sky dome, sun, moon, stars, sunrise fan, occluder, end sky and end flash. */
class SkyGeometryTest {

    private fun assertVec(expected: Vec3f, actual: Vec3f, delta: Float = 0.01f) {
        assertEquals(expected.x, actual.x, delta, "x of $actual")
        assertEquals(expected.y, actual.y, delta, "y of $actual")
        assertEquals(expected.z, actual.z, delta, "z of $actual")
    }

    @Test
    fun `sky dome fan`() {
        assertEquals(10, SkyGeometry.DOME.size)
        assertVec(Vec3f(0.0f, 16.0f, 0.0f), SkyGeometry.DOME[0])
        assertVec(Vec3f(-512.0f, 16.0f, 0.0f), SkyGeometry.DOME[1])
        assertVec(Vec3f(0.0f, 16.0f, -512.0f), SkyGeometry.DOME[3])
        assertVec(Vec3f(-512.0f, 16.0f, 0.0f), SkyGeometry.DOME[9])
        assertEquals(1.0f, SkyGeometry.domeFog(512.2f, 512.0f + 0.5f, 512.0f))
        assertEquals(0.03125f, SkyGeometry.domeFog(16.0f, 16.0f, 512.0f))
    }

    @Test
    fun `sun and moon placement`() {
        assertVec(Vec3f(0.0f, 100.0f, 0.0f), SkyGeometry.celestial(0.0f, 0.0f, 30.0f, 0.0f))
        assertVec(Vec3f(-100.0f, 0.0f, 0.0f), SkyGeometry.celestial(0.0f, 0.0f, 30.0f, 90.0f))
        assertVec(Vec3f(100.0f, 0.0f, 0.0f), SkyGeometry.celestial(0.0f, 0.0f, 20.0f, 270.0f))
        assertVec(Vec3f(30.0f, 100.0f, -30.0f), SkyGeometry.celestial(-1.0f, -1.0f, 30.0f, 0.0f))
        assertEquals(Vec2f(1.0f, 1.0f), SkyGeometry.MOON_UV[0])
        assertEquals(org.libreblock.data.world.environment.EnvColor(1.0f, 1.0f, 1.0f, 0.5f), SkyGeometry.celestialColor(0.5f))
        assertEquals(org.libreblock.data.world.environment.EnvColor(1.0f, 1.0f, 1.0f, 0.0f), SkyGeometry.celestialColor(1.0f))
    }

    @Test
    fun `star placement`() {
        assertVec(Vec3f(-100.0f, 0.0f, 0.0f), SkyGeometry.star(Vec3f(0.0f, 100.0f, 0.0f), 90.0f))
        assertVec(Vec3f(0.0f, 100.0f, 0.0f), SkyGeometry.star(Vec3f(0.0f, 100.0f, 0.0f), 0.0f))
        assertVec(Vec3f(0.0f, 0.0f, 100.0f), SkyGeometry.star(Vec3f(100.0f, 0.0f, 0.0f), 0.0f))
    }

    @Test
    fun `star quads face the camera`() {
        val corners = SkyGeometry.starCorners(Vec3f(100.0f, 0.0f, 0.0f), 0.2f, 0.0f)
        for ((index, expected) in listOf(Vec3f(100.0f, -0.2f, 0.2f), Vec3f(100.0f, 0.2f, 0.2f), Vec3f(100.0f, 0.2f, -0.2f), Vec3f(100.0f, -0.2f, -0.2f)).withIndex()) {
            assertVec(expected, corners[index], 0.0001f)
        }
        val rolled = SkyGeometry.starCorners(Vec3f(100.0f, 0.0f, 0.0f), 0.2f, (PI / 2).toFloat())
        for ((index, expected) in listOf(Vec3f(100.0f, -0.2f, -0.2f), Vec3f(100.0f, -0.2f, 0.2f), Vec3f(100.0f, 0.2f, 0.2f), Vec3f(100.0f, 0.2f, -0.2f)).withIndex()) {
            assertVec(expected, rolled[index], 0.0001f)
        }
        assertVec(Vec3f(-0.2f, -0.2f, 100.0f), SkyGeometry.starCorners(Vec3f(0.0f, 0.0f, 100.0f), 0.2f, 0.0f)[0], 0.0001f)
        assertTrue(SkyGeometry.STARS.size in 1 until SkyGeometry.STAR_ATTEMPTS)
    }

    @Test
    fun `sunrise fan placement`() {
        val dusk = SkyGeometry.sunriseFan(1.0f, 77.6f)
        assertEquals(18, dusk.size)
        assertVec(Vec3f(-100.0f, 0.0f, 0.0f), dusk[0])
        assertVec(Vec3f(-120.0f, 40.0f, 0.0f), dusk[1])
        assertVec(Vec3f(0.0f, 0.0f, 120.0f), dusk[5])
        val dawn = SkyGeometry.sunriseFan(0.5f, 282.4f)
        assertVec(Vec3f(100.0f, 0.0f, 0.0f), dawn[0])
        assertVec(Vec3f(120.0f, 20.0f, 0.0f), dawn[1])
    }

    @Test
    fun `sunrise fan centre fragment`() {
        val sunrise = org.libreblock.data.world.environment.EnvColor.argb(0x5fefa333)
        assertEquals(0.9373f, sunrise.r, 0.0001f)
        assertEquals(0.6392f, sunrise.g, 0.0001f)
        assertEquals(0.2f, sunrise.b, 0.0001f)
        assertEquals(0.3725f, sunrise.a, 0.0001f)
        assertEquals(0.1863f, 0.5f * sunrise.a, 0.0001f)
    }

    @Test
    fun `occluder angles`() {
        assertEquals(Vec2f(15.0f, 10.0f), SkyGeometry.occluder(eyeBelowMinimum = true, underwater = true))
        assertEquals(Vec2f(15.0f, 10.0f), SkyGeometry.occluder(eyeBelowMinimum = true, underwater = false))
        assertEquals(Vec2f(40.0f, 20.0f), SkyGeometry.occluder(eyeBelowMinimum = false, underwater = true))
        assertEquals(Vec2f(-1.0f, -8.0f), SkyGeometry.occluder(eyeBelowMinimum = false, underwater = false))
        assertEquals(1.0f, SkyGeometry.smoothstep(-1.0f, -8.0f, -20.0f))
        assertEquals(0.0f, SkyGeometry.smoothstep(-1.0f, -8.0f, 5.0f))
    }

    @Test
    fun `end sky faces`() {
        val faces = SkyGeometry.END_FACES
        assertTrue(faces[0].all { it.y == -100.0f })
        assertTrue(faces[1].all { it.z == -100.0f })
        assertTrue(faces[2].all { it.z == 100.0f })
        assertTrue(faces[3].all { it.y == 100.0f })
        assertTrue(faces[4].all { it.x == 100.0f })
        assertTrue(faces[5].all { it.x == -100.0f })
        for (face in faces) {
            val a = face[1] - face[0]
            val b = face[2] - face[0]
            val normal = Vec3f(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
            val centre = (face[0] + face[2]) * 0.5f
            assertTrue(normal.x * centre.x + normal.y * centre.y + normal.z * centre.z < 0.0f, "face $face is not front-facing from inside")
        }
    }

    /** rendering/sky rule 15: the bottom face's corners in order, the texture tiled 16 times on both axes of every face. */
    @Test
    fun `end sky corners and tiling`() {
        val bottom = listOf(Vec3f(-100.0f, -100.0f, -100.0f), Vec3f(-100.0f, -100.0f, 100.0f), Vec3f(100.0f, -100.0f, 100.0f), Vec3f(100.0f, -100.0f, -100.0f))
        for ((expected, actual) in bottom.zip(SkyGeometry.END_FACES[0])) assertVec(expected, actual, 0.0f)
        assertEquals(listOf(Vec2f(0.0f, 0.0f), Vec2f(0.0f, 16.0f), Vec2f(16.0f, 16.0f), Vec2f(16.0f, 0.0f)), SkyGeometry.END_UV.toList())
    }

    @Test
    fun `end flash placement and intensity`() {
        assertVec(Vec3f(0.0f, 0.0f, 100.0f), SkyGeometry.endFlash(0.0f, 0.0f, 0.0f, 0.0f))
        assertVec(Vec3f(-50.0f, 86.6f, 0.0f), SkyGeometry.endFlash(0.0f, 0.0f, -60.0f, 90.0f))
        assertEquals(1.0f, EndFlash.intensity(100, 50, 100))
        assertEquals(0.0f, EndFlash.intensity(150, 50, 100))
        val flash = EndFlash()
        assertFalse(flash.tick(0))
        assertEquals(-0.0f, flash.intensity)
        assertEquals(0, flash.offset)
        assertEquals(0, flash.duration)
        assertFalse(flash.tick(1))
        assertEquals(0.0f, flash.intensity)
    }

    @Test
    fun `end flash sound direction`() {
        val flash = EndFlash()
        val direction = flash.direction()
        val camera = Vec3d(0.0, 64.0, 0.0)
        for ((camera, expected) in listOf(camera to Vec3d(0.0, 64.0, 10.0), Vec3d(5.0, 64.0, 0.0) to Vec3d(5.0, 64.0, 10.0))) {
            val position = camera + direction * 10.0
            assertEquals(expected.x, position.x, 1e-9)
            assertEquals(expected.y, position.y, 1e-9)
            assertEquals(expected.z, position.z, 1e-9)
        }
    }

    @Test
    fun `depth range keeps a camera transform`() {
        val near = 0.05f
        val far = 4096.0f
        for (zeroToOne in listOf(false, true)) {
            val plain = CameraUtil.perspective(1.2f, 1.8f, near, 768.0f, zeroToOne)
            val expected = CameraUtil.perspective(1.2f, 1.8f, near, far, zeroToOne)
            val rebuilt = SkyGeometry.depthRange(plain, near, far, zeroToOne)
            for (row in 0..3) for (column in 0..3) assertEquals(expected[row, column], rebuilt[row, column], 1.0E-6f, "$row, $column")

            for (angle in listOf(0.0f, 0.5f, 1.5f, 4.0f)) {
                val transform = MMat4f().apply { CameraShaking.distortion(this, 1.0f, angle) }.unsafe
                val sky = SkyGeometry.depthRange(plain * transform, near, far, zeroToOne)
                for (point in listOf(Vec4f(0.0f, 16.0f, -500.0f, 1.0f), Vec4f(300.0f, 16.0f, -200.0f, 1.0f), Vec4f(-40.0f, 100.0f, -10.0f, 1.0f))) {
                    val clip = sky * point
                    val wanted = expected * (transform * point)
                    assertEquals(wanted.x, clip.x, 1.0E-2f)
                    assertEquals(wanted.y, clip.y, 1.0E-2f)
                    assertEquals(wanted.z, clip.z, 1.0E-2f)
                    assertEquals(wanted.w, clip.w, 1.0E-2f)
                    assertTrue(clip.z < clip.w)
                }
            }
        }
    }
}
