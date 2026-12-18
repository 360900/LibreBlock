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

package org.libreblock.gui.rendering.shader.generic

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.camera.CameraDefinition
import org.libreblock.gui.rendering.camera.CameraUtil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.assertNotNull

/** Screen-space lines clip against the view-space plane z = -0.05 (rendering/shaders-core 38), so chunk border posts spanning the world height keep their pixel width (ui/debug-overlay 8.2). */
class LineProjectionTest {
    private val screen = Vec2f(1280.0f, 720.0f)
    private val projection = CameraUtil.perspective(1.2f, screen.x / screen.y, CameraDefinition.NEAR_PLANE, 1024.0f, true)

    private fun view(pitch: Float) = CameraUtil.lookAt(Vec3f(0.0f, 0.0f, 0.0f), Vec3f(0.0f, -sin(pitch), cos(pitch)), Vec3f(0.0f, 1.0f, 0.0f))

    private fun pixels(clip: Vec4f) = Vec2f((clip.x / clip.w + 1.0f) * screen.x / 2.0f, (clip.y / clip.w + 1.0f) * screen.y / 2.0f)

    private fun vertex(pitch: Float, position: Vec3f, direction: Vec3f, side: Float, width: Float = 4.0f) = LineProjection.vertex(view(pitch), projection, screen, 1.0f, 1.0f, position, direction, side, width)

    /** The pixel vector from the side -1 to the side +1 vertex at [position]. Both are in front of the camera: a quad with a corner behind it interpolates the side across its diagonal with a flipped sign and widens into a wedge. */
    private fun across(pitch: Float, position: Vec3f, direction: Vec3f): Vec2f {
        val plus = assertNotNull(vertex(pitch, position, direction, 1.0f))
        val minus = assertNotNull(vertex(pitch, position, direction, -1.0f))
        assertTrue(plus.w > 0.0f && minus.w > 0.0f)
        return Vec2f(pixels(plus).x - pixels(minus).x, pixels(plus).y - pixels(minus).y)
    }

    @Test
    fun `post through the camera height stays one strip of its width`() {
        val bottom = Vec3f(2.0f, -65.6f, 3.0f)
        val top = Vec3f(2.0f, 319.4f, 3.0f)
        val up = Vec3f(0.0f, 1.0f, 0.0f)
        for (pitch in floatArrayOf(1.05f, -1.05f, 0.3f)) {
            val start = across(pitch, bottom, up)
            val end = across(pitch, top, up)
            assertEquals(4.0f, hypot(start.x, start.y), 1.0E-2f)
            assertEquals(4.0f, hypot(end.x, end.y), 1.0E-2f)
            assertEquals(start.x, end.x, 1.0E-2f)
            assertEquals(start.y, end.y, 1.0E-2f)
        }
    }

    @Test
    fun `endpoints in front are only expanded`() {
        val position = Vec3f(1.0f, -1.0f, 6.0f)
        val center = assertNotNull(vertex(0.3f, position, Vec3f(1.0f, 0.0f, 0.0f), 0.0f))
        val projected = projection * (view(0.3f) * Vec4f(position.x, position.y, position.z, 1.0f))
        assertEquals(projected.x / projected.w, center.x / center.w, 1.0E-5f)
        assertEquals(projected.y / projected.w, center.y / center.w, 1.0E-5f)
        assertEquals(projected.w, center.w, 1.0E-5f)
    }

    @Test
    fun `line behind the camera collapses or is dropped`() {
        val back = Vec3f(0.0f, 0.0f, -1.0f)
        val near = assertNotNull(vertex(0.0f, Vec3f(0.0f, 0.0f, -3.0f), back, 0.0f))
        val far = assertNotNull(vertex(0.0f, Vec3f(0.0f, 0.0f, -6.0f), back, 0.0f))
        assertEquals(near.w, far.w, 1.0E-6f)
        assertEquals(near.x, far.x, 1.0E-6f)
        assertEquals(near.y, far.y, 1.0E-6f)
        assertTrue(near.w > 0.0f)
        assertNull(vertex(0.0f, Vec3f(-1.0f, 0.0f, -3.0f), Vec3f(1.0f, 0.0f, 0.0f), 1.0f))
    }

    @Test
    fun `point is a square of its width in pixels`() {
        val position = Vec3f(1.0f, -1.0f, 6.0f)
        val corners = (0 until 4).map { pixels(assertNotNull(LineProjection.vertex(view(0.3f), projection, screen, 2.5f, 1.0f, position, Vec3f(0.0f, 0.0f, 0.0f), it.toFloat(), 0.8f))) }
        assertEquals(2.0f, corners[2].x - corners[0].x, 1.0E-3f)
        assertEquals(2.0f, corners[2].y - corners[0].y, 1.0E-3f)
        assertEquals(corners[0].y, corners[1].y, 1.0E-3f)
        assertEquals(corners[0].x, corners[3].x, 1.0E-3f)
        val center = pixels(projection * (view(0.3f) * Vec4f(position.x, position.y, position.z, 1.0f)))
        assertEquals(center.x, (corners[0].x + corners[2].x) / 2.0f, 1.0E-3f)
        assertEquals(center.y, (corners[0].y + corners[2].y) / 2.0f, 1.0E-3f)
        assertNull(LineProjection.vertex(view(0.0f), projection, screen, 2.5f, 1.0f, Vec3f(0.0f, 0.0f, -3.0f), Vec3f(0.0f, 0.0f, 0.0f), 0.0f, 0.8f))
    }

    @Test
    fun `shader expands points by their corner`() {
        val source = LineShader::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/generic/line/line.vsh")!!.use { it.readAllBytes().decodeToString() }
        assertTrue("if (vinDirection == vec3(0.0f))" in source)
    }

    @Test
    fun `shader uses the same clip plane`() {
        val source = LineShader::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/generic/line/line.vsh")!!.use { it.readAllBytes().decodeToString() }
        assertTrue("#define CLIP_Z ${LineProjection.CLIP_Z}f" in source)
    }

    @Test
    fun `line layering scales perspective and offsets orthographic Z before the shrink`() {
        val source = LineShader::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/generic/line/line.vsh")!!.use { it.readAllBytes().decodeToString() }
        assertTrue(listOf("uniform bool uOrthographic;", "position.z += 1.0f / 512.0f;", "position *= LAYERING;", "along *= LAYERING;", "position *= uViewScale;", "along *= uViewScale;").all { it in source })
        assertTrue("1.0f / 4096.0f" !in source, "the perspective layering constant comes from the shader define")
    }
}
