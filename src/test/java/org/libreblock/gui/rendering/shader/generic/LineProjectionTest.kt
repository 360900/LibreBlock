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

/** Screen-space gizmo lines clip against the view-space plane z = -0.05 (rendering/shaders-core), so chunk border posts spanning the world height keep their pixel width (ui/debug-overlay). */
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
    fun `only gizmo lines clip against the near plane`() {
        val position = Vec3f(0.5f, 0.0f, 0.02f)
        val direction = Vec3f(1.0f, 0.0f, 0.0f)
        assertNull(vertex(0.0f, position, direction, 0.0f))
        val outline = assertNotNull(LineProjection.vertex(view(0.0f), projection, screen, 1.0f, 1.0f, position, direction, 0.0f, 4.0f, clip = false))
        val projected = projection * (view(0.0f) * Vec4f(position.x, position.y, position.z, 1.0f))
        assertEquals(projected.x, outline.x, 1.0E-5f)
        assertEquals(projected.w, outline.w, 1.0E-5f)
        val source = LineShader::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/generic/line/line.vsh")!!.use { it.readAllBytes().decodeToString() }
        assertTrue("if (uClip && position.z > CLIP_Z)" in source)
    }

    private val source get() = LineShader::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/generic/line/line.vsh")!!.use { it.readAllBytes().decodeToString() }

    @Test
    fun `gizmo endpoints clip before layering and the shrink and fog at the clipped point`() {
        val front = Vec3f(0.3f, 0.0f, 5.0f)
        val rear = Vec3f(0.3f, 0.0f, -500.0f)
        val direction = Vec3f(rear.x - front.x, rear.y - front.y, rear.z - front.z)
        val scale = 0.99f
        val clipped = assertNotNull(LineProjection.vertex(view(0.0f), projection, screen, 1.0f, scale, rear, direction, 0.0f, 4.0f))
        val expected = projection * Vec4f(0.3f * scale, 0.0f, LineProjection.CLIP_Z * scale, 1.0f)
        val viewX = (view(0.0f) * Vec4f(rear.x, rear.y, rear.z, 1.0f)).x
        val expectedX = (projection * Vec4f(viewX * scale, 0.0f, LineProjection.CLIP_Z * scale, 1.0f)).x
        // the clip point is found from an endpoint 500 blocks away, so it is exact to float precision at that distance
        assertEquals(expected.w, clipped.w, 1.0E-4f)
        assertEquals(expectedX, clipped.x, 1.0E-4f)
        assertEquals(expected.z, clipped.z, 1.0E-4f)

        val fogged = assertNotNull(LineProjection.fog(view(0.0f), rear, direction))
        assertEquals(-LineProjection.CLIP_Z, fogged.z, 1.0E-4f)
        assertTrue(hypot(fogged.x, fogged.z) < 0.5f, "the rear endpoint is fogged where it was clipped, not 500 blocks away: $fogged")
        assertEquals(rear, LineProjection.fog(view(0.0f), rear, direction, clip = false))
        assertEquals(front, LineProjection.fog(view(0.0f), front, direction))

        val code = source
        val clip = code.indexOf("if (uClip && position.z > CLIP_Z)")
        assertTrue(clip >= 0 && clip < code.indexOf("position *= LAYERING;") && clip < code.indexOf("position *= uViewScale;"), code)
        assertTrue("world += direction * t;" in code && "finFragmentPosition = world;" in code && "finFragmentPosition = vinPosition;" !in code, code)
    }

    @Test
    fun `outline width stays constant at and across w = 0`() {
        val a = Vec3f(-1.0f, 0.3f, 3.0f)
        val b = Vec3f(2.0f, -0.5f, -4.0f)
        val direction = Vec3f(b.x - a.x, b.y - a.y, b.z - a.z)
        val zero = Vec3f(a.x + direction.x * 3.0f / 7.0f, a.y + direction.y * 3.0f / 7.0f, 0.0f)
        fun outline(position: Vec3f, dir: Vec3f, side: Float) = assertNotNull(LineProjection.vertex(view(0.0f), projection, screen, 1.0f, 1.0f, position, dir, side, 4.0f, clip = false))

        val at = outline(zero, direction, 1.0f)
        assertEquals(0.0f, at.w, 1.0E-5f)
        assertTrue(at.x.isFinite() && at.y.isFinite() && at.z.isFinite(), "$at")
        assertTrue(outline(zero, direction, -1.0f).let { it.x.isFinite() && it.y.isFinite() })

        // reversed directions, as either endpoint may be added first, give the same quad
        for (dir in listOf(direction, Vec3f(-direction.x, -direction.y, -direction.z))) {
            val plusA = outline(a, dir, 1.0f)
            val minusA = outline(a, dir, -1.0f)
            val plusB = outline(b, dir, 1.0f)
            val minusB = outline(b, dir, -1.0f)
            assertTrue(plusA.w > 0.0f && plusB.w < 0.0f)
            for (t in floatArrayOf(0.0f, 0.2f, 0.4f, 0.55f, 0.6f, 0.8f, 1.0f)) {
                fun lerp(p: Vec4f, q: Vec4f) = Vec4f(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t, p.z + (q.z - p.z) * t, p.w + (q.w - p.w) * t)
                val plus = lerp(plusA, plusB)
                val minus = lerp(minusA, minusB)
                val dx = (plus.x - minus.x) / plus.w * screen.x / 2.0f
                val dy = (plus.y - minus.y) / plus.w * screen.y / 2.0f
                assertEquals(plus.w, minus.w, 1.0E-5f)
                assertEquals(4.0f, hypot(dx, dy), 1.0E-2f, "t = $t")
            }
        }
        val code = source
        assertTrue("vec2 screenDir = (delta.xy * start.w - start.xy * delta.w) * uScreenSize;" in code && "/ start.w" !in code && "if (offset.x < 0.0f)" !in code, code)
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
