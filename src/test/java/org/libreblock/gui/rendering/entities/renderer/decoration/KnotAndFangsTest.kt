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


package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

/** Leash knot and evoker fangs of rendering/entity-models behavior 84. */
class KnotAndFangsTest {

    @Test
    fun leashKnot() {
        val cube = LeashKnotRenderer.MESH.find("knot")!!.cubes.single()
        assertEquals(Vec3f(-3.0f, -8.0f, -3.0f), cube.from)
        assertEquals(Vec3f(6.0f, 8.0f, 6.0f), cube.size)
        assertEquals("lead_knot/lead_knot", LeashKnotRenderer.MODEL.texture)
    }

    @Test
    fun fangsMesh() {
        val base = EvokerFangsRenderer.MESH.find("base")!!
        assertEquals(Vec3f(-5.0f, 24.0f, -5.0f), base.pivot)
        assertEquals(Vec3f(6.5f, 0.0f, 1.0f), base.children["upper_jaw"]!!.pivot)
        val lower = base.children["lower_jaw"]!!
        assertEquals(Vec3f(3.5f, 0.0f, 9.0f), lower.pivot)
        assertEquals(PI.toFloat(), lower.rotation.y)
        assertEquals(40, lower.cubes.single().textureOffset.x)
    }

    @Test
    fun fangsBite() {
        val pose = ModelPose(EvokerFangsRenderer.MESH)
        EvokerFangsRenderer.animate(pose, 0.25f)
        val m = 1.0f - 0.125f
        assertEquals((PI - m * 0.35 * PI).toFloat(), pose["upper_jaw"].roll, 1e-5f)
        assertEquals((PI + m * 0.35 * PI).toFloat(), pose["lower_jaw"].roll, 1e-5f)
        assertEquals(24.0f - (0.25f + sin(0.675f)) * 7.2f, pose["base"].y, 1e-5f)
        assertEquals(4.0f, pose[EntityMesh.ROOT].y)
        assertEquals(1.0f, pose[EntityMesh.ROOT].sx)

        pose.reset()
        EvokerFangsRenderer.animate(pose, 0.95f)
        assertEquals((PI).toFloat(), pose["upper_jaw"].roll, 1e-5f)
        assertEquals(0.5f, pose[EntityMesh.ROOT].sy, 1e-5f)
        assertEquals(14.0f, pose[EntityMesh.ROOT].y, 1e-4f)

        val matrix = MMat4f().apply { EvokerFangsRenderer.transform(this, 90.0f) }.unsafe
        assertEquals(1.501f, (matrix * Vec3f(0.0f)).y, 1e-6f)
    }
}
