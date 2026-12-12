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

package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** rendering/skins-capes behaviors 31 and 39: the cape pose on the avatar mesh. */
class CapePoseTest {

    private fun x(a: Double) = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, cos(a), -sin(a)), doubleArrayOf(0.0, sin(a), cos(a)))
    private fun y(a: Double) = arrayOf(doubleArrayOf(cos(a), 0.0, sin(a)), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(-sin(a), 0.0, cos(a)))
    private fun z(a: Double) = arrayOf(doubleArrayOf(cos(a), -sin(a), 0.0), doubleArrayOf(sin(a), cos(a), 0.0), doubleArrayOf(0.0, 0.0, 1.0))
    private operator fun Array<DoubleArray>.times(o: Array<DoubleArray>) = Array(3) { r -> DoubleArray(3) { c -> (0 until 3).sumOf { this[r][it] * o[it][c] } } }
    private fun Array<DoubleArray>.apply(v: Vec3f) = DoubleArray(3) { this[it][0] * v.x + this[it][1] * v.y + this[it][2] * v.z }
    private fun rad(degrees: Float) = degrees * PI / 180.0

    private fun assertMatrix(expected: Array<DoubleArray>, actual: Array<DoubleArray>) {
        for (r in 0 until 3) for (c in 0 until 3) assertEquals(expected[r][c], actual[r][c], 1.0E-5, "[$r][$c]")
    }

    @Test
    fun `cape rotation equals x then z then y`() {
        for ((pitch, roll, yaw) in listOf(Triple(6.0f, 0.0f, 180.0f), Triple(81.0f, 10.0f, 170.0f), Triple(116.2f, -10.0f, 190.0f), Triple(-3.2f, 7.5f, 172.5f))) {
            val euler = PlayerMeshes.capeRotation(pitch, roll, yaw)
            val expected = x(rad(pitch)) * z(rad(roll)) * y(rad(yaw))
            assertMatrix(expected, z(euler.z.toDouble()) * y(euler.y.toDouble()) * x(euler.x.toDouble()))
        }
    }

    @Test
    fun `cape at rest hangs behind the body`() {
        val euler = PlayerMeshes.capeRotation(6.0f, 0.0f, 180.0f) // no movement: pitch 6, lean2 0
        assertMatrix(x(rad(6.0f)) * y(PI), z(euler.z.toDouble()) * y(euler.y.toDouble()) * x(euler.x.toDouble()))
    }

    @Test
    fun `armor offset in the body frame`() {
        val offset = PlayerMeshes.CAPE_ARMOR_OFFSET
        assertEquals(-0.85f, offset.y, 1.0E-6f)
        assertEquals(1.1f, offset.z, 1.0E-6f)
        val (pitch, yaw, roll) = Triple(0.5f, -0.3f, 0.1f)
        val local = PlayerMeshes.unrotate(offset, pitch, yaw, roll)
        val back = (z(roll.toDouble()) * y(yaw.toDouble()) * x(pitch.toDouble())).apply(local)
        assertEquals(offset.x.toDouble(), back[0], 1.0E-5)
        assertEquals(offset.y.toDouble(), back[1], 1.0E-5)
        assertEquals(offset.z.toDouble(), back[2], 1.0E-5)
        assertEquals(offset, PlayerMeshes.unrotate(offset, 0.0f, 0.0f, 0.0f))
    }

    @Test
    fun `avatar mesh carries the cape and ears`() {
        val mesh = PlayerMeshes.avatar(slim = false)
        val pose = ModelPose(mesh)
        assertTrue(listOf("head", "hat", "body", "jacket", "cape", "left_ear", "right_ear").all { it in pose })
        assertEquals("root.body.cape", pose["cape"].path)
        assertEquals("root.head.left_ear", pose["left_ear"].path)
        val cape = mesh.find("cape")!!
        assertEquals(Vec3f(0.0f, 0.0f, 2.0f), cape.pivot)
        assertEquals(PI.toFloat(), cape.rotation.y, 1.0E-6f)
        assertEquals(PlayerMeshes.EARS.find("right_ear"), mesh.find("right_ear"))
        assertEquals("root.left_wing", pose["left_wing"].path)
        assertEquals(ModelPose(PlayerMeshes.SLIM).names + setOf("cape", "left_ear", "right_ear", "left_wing", "right_wing"), ModelPose(PlayerMeshes.avatar(slim = true)).names)
    }
}
