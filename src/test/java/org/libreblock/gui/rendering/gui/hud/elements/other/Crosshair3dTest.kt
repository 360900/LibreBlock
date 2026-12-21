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

package org.libreblock.gui.rendering.gui.hud.elements.other

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.camera.CameraDefinition
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineLogic
import org.libreblock.gui.rendering.shader.generic.LineProjection
import org.libreblock.gui.rendering.system.base.DepthFunctions
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The 3D debug crosshair (rendering/shaders-core): solid black lines 4 pixels wide, then the axis colours 2 pixels wide with depth bias, depth tested in the HUD perspective. */
class Crosshair3dTest {
    private val axes = listOf(Vec3f(1.0f, 0.0f, 0.0f), Vec3f(0.0f, 1.0f, 0.0f), Vec3f(0.0f, 0.0f, 1.0f))

    private fun rotation(yaw: Float, pitch: Float): de.bixilon.kmath.mat.mat4.f.Mat4f {
        val front = Vec3f(-sin(yaw) * cos(pitch), -sin(pitch), cos(yaw) * cos(pitch))
        return CameraUtil.lookAt(Vec3f(0.0f, 0.0f, 0.0f), front, Vec3f(0.0f, 1.0f, 0.0f))
    }

    @Test
    fun `camera-space axes scale with the gui and follow the view rotation`() {
        for (scale in 1..4) {
            val size = 0.01f * scale
            val south = CrosshairHUDElement.view(rotation(0.0f, 0.0f), scale)
            assertEquals(Vec3f(0.0f, 0.0f, -1.0f), south * Vec3f.EMPTY)
            assertEquals(-size, south[0, 0], 1.0e-6f)
            assertEquals(size, south[1, 1], 1.0e-6f)
            assertEquals(-size, south[2, 2], 1.0e-6f)
            val west = CrosshairHUDElement.view(rotation((Math.PI / 2).toFloat(), 0.0f), scale)
            assertEquals(size, west[2, 0], 1.0e-6f)
            assertEquals(-size, west[0, 2], 1.0e-6f)
        }
    }

    @Test
    fun `passes are black 4 pixels then depth-biased colours 2 pixels, both depth tested`() {
        assertEquals(listOf(4.0f, 2.0f), CrosshairHUDElement.PASSES.map { it.width })
        assertEquals(listOf(0, 255), CrosshairHUDElement.PASSES.map { it.color.red })
        for (pass in CrosshairHUDElement.PASSES) {
            assertTrue(pass.settings.depthTest && pass.settings.depthMask, "$pass")
            assertEquals(DepthFunctions.GREATER_OR_EQUAL, pass.settings.depth)
            assertFalse(pass.settings.blending)
        }
        val (outline, colours) = CrosshairHUDElement.PASSES
        assertFalse(outline.settings.polygonOffset)
        assertTrue(colours.settings.polygonOffset)
        assertEquals(1.0f, colours.settings.polygonOffsetFactor)
        assertEquals(1.0f, colours.settings.polygonOffsetUnit)
    }

    @Test
    fun `axes keep their framebuffer pixel width and depth at every gui scale`() {
        val gui = Vec2f(480.0f, 270.0f)
        val depths = HashMap<Pair<Float, Float>, Float>()
        for (scale in 1..4) {
            val screen = Vec2f(gui.x * scale, gui.y * scale)
            val projection = CameraUtil.perspective(Math.toRadians(70.0).toFloat(), screen.x / screen.y, CameraDefinition.NEAR_PLANE, 1024.0f, true)
            for ((yaw, pitch) in listOf(0.5f to 0.35f, -0.8f to -0.2f, 2.4f to 0.9f)) {
                val view = CrosshairHUDElement.view(rotation(yaw, pitch), scale)
                for (pass in CrosshairHUDElement.PASSES) for (axis in axes) {
                    val middle = Vec3f(axis.x * CrosshairHUDElement.AXIS_SIZE / 2.0f, axis.y * CrosshairHUDElement.AXIS_SIZE / 2.0f, axis.z * CrosshairHUDElement.AXIS_SIZE / 2.0f)
                    fun vertex(side: Float) = LineProjection.vertex(view, projection, screen, pass.width, BlockOutlineLogic.SHRINK, middle, axis, side, 1.0f, clip = false)!!
                    val plus = vertex(1.0f)
                    val minus = vertex(-1.0f)
                    assertTrue(plus.w > 0.0f)
                    val dx = (plus.x / plus.w - minus.x / minus.w) * screen.x / 2.0f
                    val dy = (plus.y / plus.w - minus.y / minus.w) * screen.y / 2.0f
                    assertEquals(pass.width, hypot(dx, dy), 1.0E-2f, "scale $scale, axis $axis")
                }
                val center = LineProjection.vertex(view, projection, screen, 4.0f, BlockOutlineLogic.SHRINK, Vec3f(0.0f, 0.0f, 0.0f), axes[0], 0.0f, 1.0f, clip = false)!!
                val depth = center.z / center.w
                assertTrue(depth in 0.0f..1.0f, "reversed depth between far 0 and near 1: $depth")
                assertEquals(0.0f, center.x / center.w, 1.0E-5f)
                assertEquals(0.0f, center.y / center.w, 1.0E-5f)
                val previous = depths.getOrPut(yaw to pitch) { depth }
                assertEquals(previous, depth, 1.0E-6f, "the depth does not change with the gui scale")
            }
        }
    }
}
