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
package org.libreblock.gui.rendering.entities.renderer.living.quadruped

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals

/** Cow and pig rest meshes, the snow golem pumpkin and the mooshroom mushroom transforms (rendering/entity-models 60, 61 and 95). */
class FarmLayersTest {

    private fun assertPoint(expected: Vec3f, matrix: MMat4f, point: Vec4f = Vec4f(0.0f, 0.0f, 0.0f, 1.0f)) {
        val result = matrix * point
        assertEquals(expected.x, result.x, 1e-4f); assertEquals(expected.y, result.y, 1e-4f); assertEquals(expected.z, result.z, 1e-4f)
    }

    @Test
    fun cowAtRest() {
        val mesh = FarmMeshes.cow()
        val head = mesh.find("head")!!
        assertEquals(Vec3f(0.0f, 4.0f, -8.0f), head.pivot)
        assertEquals(Vec3f(8.0f, 8.0f, 6.0f), head.cubes.first().size)
        val body = mesh.find("body")!!
        assertEquals(Vec3f(0.0f, 5.0f, 2.0f), body.pivot)
        assertEquals((PI / 2).toFloat(), body.rotation.x)
        for (leg in listOf("right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg")) {
            val part = mesh.find(leg)!!
            assertEquals(4.0f, kotlin.math.abs(part.pivot.x)); assertEquals(12.0f, part.pivot.y)
        }
    }

    @Test
    fun pigAtRest() {
        val mesh = FarmMeshes.pig()
        val head = mesh.find("head")!!
        assertEquals(Vec3f(0.0f, 12.0f, -6.0f), head.pivot)
        assertEquals(Vec3f(8.0f, 8.0f, 8.0f), head.cubes[0].size)
        assertEquals(Vec3f(4.0f, 3.0f, 1.0f), head.cubes[1].size)
        assertEquals(Vec3f(-2.0f, 0.0f, -9.0f), head.cubes[1].from)
        assertEquals(6.0f, mesh.find("right_front_leg")!!.cubes.single().size.y)
        assertEquals(18.0f, mesh.find("right_front_leg")!!.pivot.y)
    }

    @Test
    fun snowGolemPumpkin() {
        val matrix = SnowGolemRenderer.pumpkinTransform()
        assertPoint(Vec3f(0.3125f, -0.34375f + 0.3125f, -0.3125f), matrix)
        assertPoint(Vec3f(-0.3125f, -0.34375f - 0.3125f, 0.3125f), matrix, Vec4f(1.0f, 1.0f, 1.0f, 1.0f))
    }

    @Test
    fun mooshroomMushrooms() {
        val first = MooshroomTransforms.first()
        val expected = MMat4f().apply {
            translateAssign(Vec3f(0.2f, -0.35f, 0.5f)); rotateYAssign((-48.0 * PI / 180.0).toFloat()); scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f)); translateAssign(Vec3f(-0.5f))
        }
        val origin = expected * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        assertPoint(Vec3f(origin.x, origin.y, origin.z), first)
        val centre = Vec4f(0.5f, 0.5f, 0.5f, 1.0f)
        assertPoint(Vec3f(0.2f, -0.35f, 0.5f), first, centre)
        assertPoint(Vec3f(0.0f, -0.7f, -0.2f), MooshroomTransforms.third(), centre)
        val angle = (42.0 * PI / 180.0)
        assertPoint(Vec3f((0.2 + 0.1 * kotlin.math.cos(angle) - 0.6 * kotlin.math.sin(angle)).toFloat(), -0.35f, (0.5 - 0.1 * kotlin.math.sin(angle) - 0.6 * kotlin.math.cos(angle)).toFloat()), MooshroomTransforms.second(), centre)
    }
}
