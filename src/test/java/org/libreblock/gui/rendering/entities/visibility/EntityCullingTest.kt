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

package org.libreblock.gui.rendering.entities.visibility

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.config.options.OptionsSpec
import org.libreblock.data.entities.entities.EntityDistanceGates
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.MatrixHandler
import org.libreblock.gui.rendering.camera.frustum.Frustum1
import org.libreblock.gui.rendering.camera.frustum.FrustumResults
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of spec other/gaps-8 Part 4 (camera at (0, 64, 0), yaw 0, pitch 0, field of view 70, window 1920 by 1080). */
class EntityCullingTest {
    private val camera = Vec3d(0.0, 64.0, 0.0)
    private val frustum = Frustum1.calculate(MatrixHandler.cullingProjection(70.0f, Vec2f(1920, 1080), 768.0f) * CameraUtil.lookAt(Vec3f.EMPTY, Vec3f(0.0f, 0.0f, 1.0f), Vec3f(0.0f, 1.0f, 0.0f)))

    private fun d2(distance: Double) = distance * distance

    private fun zombie(x: Double, y: Double, z: Double) = AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.95, z + 0.3)

    private fun visible(box: AABB): Boolean {
        val grown = VisibilityManager.cullingBox(box, box.min)
        val min = grown.min - camera
        val max = grown.max - camera
        return frustum.containsAABB(min.x.toFloat(), min.y.toFloat(), min.z.toFloat(), max.x.toFloat(), max.y.toFloat(), max.z.toFloat()) != FrustumResults.OUTSIDE
    }

    @Test
    fun `culling box from coordinates matches the box form`() {
        val position = Vec3d(3.0, 70.0, -5.0)
        val zombie = zombie(1.0, 64.0, 2.0)
        assertEquals(VisibilityManager.cullingBox(zombie, position), VisibilityManager.cullingBox(zombie.min.x, zombie.min.y, zombie.min.z, zombie.max.x, zombie.max.y, zombie.max.z, position, ::AABB))
        val fallback = AABB(1.0, 68.0, -7.0, 5.0, 72.0, -3.0)
        assertEquals(fallback, VisibilityManager.cullingBox(null, position))
        for (box in listOf(doubleArrayOf(1.0, 2.0, 3.0, 1.0, 2.0, 3.0), doubleArrayOf(Double.NaN, 0.0, 0.0, 1.0, 1.0, 1.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0, 1.0, Double.NaN), doubleArrayOf(0.0, 0.0, 0.0, 2.0, -1.0, -1.0))) {
            assertEquals(fallback, VisibilityManager.cullingBox(box[0], box[1], box[2], box[3], box[4], box[5], position, ::AABB))
        }
    }

    @Test
    fun `view scale`() {
        assertEquals(1.5, OptionsSpec.entityViewScale(12, 1.0))
    }

    @Test
    fun `zombie limit 100_8`() {
        val size = VisibilityManager.averageEdge(zombie(0.0, 0.0, 0.0))
        assertEquals(1.05, size, 1.0E-9)
        assertTrue(EntityDistanceGates.default(d2(100.0), size, 1.5))
        assertFalse(EntityDistanceGates.default(d2(101.0), size, 1.5))
    }

    @Test
    fun `other players reach 640`() {
        assertTrue(EntityDistanceGates.far(d2(639.0), 1.0, 1.0))
        assertFalse(EntityDistanceGates.far(d2(641.0), 1.0, 1.0))
        assertTrue(EntityDistanceGates.far(d2(63.0), Double.NaN, 1.0))
        assertFalse(EntityDistanceGates.far(d2(65.0), Double.NaN, 1.0))
    }

    @Test
    fun `item frame reaches 1280 at k 1_25`() {
        assertTrue(EntityDistanceGates.itemFrame(d2(1279.0), 1.25))
        assertFalse(EntityDistanceGates.itemFrame(d2(1281.0), 1.25))
    }

    @Test
    fun `snowball near rule`() {
        assertTrue(EntityDistanceGates.near(1, d2(3.0)))
        assertFalse(EntityDistanceGates.near(2, d2(3.0)))
        assertTrue(EntityDistanceGates.projectile(d2(3.0), 0.25))
    }

    @Test
    fun `marker armor stand`() {
        assertTrue(EntityDistanceGates.armorStand(d2(255.0), 0.0))
        assertFalse(EntityDistanceGates.armorStand(d2(257.0), 0.0))
    }

    @Test
    fun `fireball limits ignore k`() {
        assertTrue(EntityDistanceGates.projectile(d2(255.9), 1.0))
        assertFalse(EntityDistanceGates.projectile(d2(256.0), 1.0))
        assertTrue(EntityDistanceGates.projectile(d2(79.9), 0.3125))
        assertFalse(EntityDistanceGates.projectile(d2(80.0), 0.3125))
    }

    @Test
    fun `frustum ahead and behind`() {
        assertTrue(visible(zombie(0.0, 64.0, 10.0)))
        assertFalse(visible(zombie(0.0, 64.0, -10.0)))
    }

    @Test
    fun `frustum side limit`() {
        assertFalse(visible(zombie(20.0, 64.0, 10.0)))
        assertTrue(visible(zombie(13.0, 64.0, 10.0)))
    }

    @Test
    fun `missing boxes become the 4 block box`() {
        val position = Vec3d(1.0, 2.0, 3.0)
        val expected = AABB(-1.0, 0.0, 1.0, 3.0, 4.0, 5.0)
        assertEquals(expected, VisibilityManager.cullingBox(null, position))
        assertEquals(AABB(-0.5, -0.5, -0.5, 1.5, 1.5, 1.5), VisibilityManager.cullingBox(AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0), position))
    }

    @Test
    fun `uncompiled section hides the entity`() {
        assertFalse(VisibilityManager.sectionGate(false, false, 1.0f))
        assertFalse(VisibilityManager.sectionGate(false, true, 0.29f))
        assertTrue(VisibilityManager.sectionGate(false, true, 0.3f))
        assertTrue(VisibilityManager.sectionGate(true, false, 0.0f))
    }

    @Test
    fun `local player hidden while spectating another entity`() {
        assertFalse(VisibilityManager.cameraVisible(camera = false, detached = false, sleeping = false, localPlayer = true))
        assertTrue(VisibilityManager.cameraVisible(camera = false, detached = false, sleeping = false, localPlayer = false))
        assertFalse(VisibilityManager.cameraVisible(camera = true, detached = false, sleeping = false, localPlayer = false))
        assertTrue(VisibilityManager.cameraVisible(camera = true, detached = true, sleeping = false, localPlayer = false))
    }
}
