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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** rendering/camera rules 54 and 55 with the item/generated firstperson_righthand display of rendering/items. */
class HeldItemPoseTest {
    private fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
    private val generated = ModelDisplay(rotation = Vec3f(0.0f, rad(-90.0f), rad(25.0f)), translation = Vec3f(1.13f / 16, 3.2f / 16, 1.13f / 16), scale = Vec3f(0.68f))

    private fun point(side: Float, swing: Float, x: Float, y: Float, z: Float, equip: Float = 0.0f) = CodeModelEmitter.transform(HeldItemPose.matrix(side, swing, equip, generated), x, y, z)

    private fun assertVector(expected: Vec3f, actual: Vec3f) {
        assertEquals(expected.x, actual.x, 0.0001f, "x of $actual")
        assertEquals(expected.y, actual.y, 0.0001f, "y of $actual")
        assertEquals(expected.z, actual.z, 0.0001f, "z of $actual")
    }

    @Test
    fun `resting item centre is the arm transform plus the display translation`() {
        assertVector(Vec3f(0.56f + 1.13f / 16, -0.52f + 3.2f / 16, -0.72f + 1.13f / 16), point(1.0f, 0.0f, 0.5f, 0.5f, 0.5f))
        assertVector(Vec3f(-0.56f - 1.13f / 16, -0.52f + 3.2f / 16, -0.72f + 1.13f / 16), point(-1.0f, 0.0f, 0.5f, 0.5f, 0.5f))
    }

    @Test
    fun `equip lowers the item`() {
        assertVector(Vec3f(0.56f + 1.13f / 16, -0.52f - 0.6f + 3.2f / 16, -0.72f + 1.13f / 16), point(1.0f, 0.0f, 0.5f, 0.5f, 0.5f, 1.0f))
    }

    @Test
    fun `resting item edge is rotated by the display`() {
        assertVector(Vec3f(0.630625f, -0.32f + 0.34f * 0.42261826f, -0.649375f + 0.34f * 0.90630779f), point(1.0f, 0.0f, 1.0f, 0.5f, 0.5f))
    }

    @Test
    fun `left hand mirrors the right hand`() {
        for (swing in listOf(0.0f, 0.37f, 0.8f)) {
            for ((x, y, z) in listOf(Triple(1.0f, 0.5f, 0.5f), Triple(0.2f, 0.9f, 0.47f))) {
                val right = point(1.0f, swing, 1.0f - x, y, z)
                assertVector(Vec3f(-right.x, right.y, right.z), point(-1.0f, swing, x, y, z))
            }
        }
    }

    @Test
    fun `swing moves the item`() {
        val rest = point(1.0f, 0.0f, 0.5f, 0.5f, 0.5f)
        val swung = point(1.0f, 0.5f, 0.5f, 0.5f, 0.5f)
        assertNotEquals(rest, swung)
    }
}
