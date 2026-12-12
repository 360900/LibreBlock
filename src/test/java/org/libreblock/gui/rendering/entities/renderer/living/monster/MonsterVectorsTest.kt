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

package org.libreblock.gui.rendering.entities.renderer.living.monster

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

/** rendering/entity-models test vectors for monsters that the other monster tests leave out. */
class MonsterVectorsTest {
    private val pi = PI.toFloat()

    @Test
    fun creeperAtRest() {
        val mesh = MonsterMeshes.creeper()
        val head = mesh.find("head")!!
        assertEquals(Vec3f(0.0f, 6.0f, 0.0f), head.pivot)
        assertEquals(Vec3f(-4.0f, -8.0f, -4.0f), head.cubes.single().from)
        assertEquals(Vec3f(8.0f, 8.0f, 8.0f), head.cubes.single().size)
        assertEquals(Vec2i(0, 0), head.cubes.single().textureOffset)
        val body = mesh.find("body")!!
        assertEquals(Vec3f(0.0f, 6.0f, 0.0f), body.pivot)
        assertEquals(Vec3f(-4.0f, 0.0f, -2.0f), body.cubes.single().from)
        for (leg in listOf("right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg")) {
            val part = mesh.find(leg)!!
            assertEquals(18.0f, part.pivot.y, leg)
            assertEquals(Vec3f(-2.0f, 0.0f, -2.0f), part.cubes.single().from, leg)
        }
    }

    @Test
    fun creeperSwellingHalf() {
        val swell = MonsterAnimation.creeperSwell(0.5f)
        val wobble = 1.0f + sin(50.0f) * 0.5f * 0.01f
        assertEquals((1.0f + 0.0625f * 0.4f) * wobble, swell.z, 1e-5f)
        assertEquals(swell.x, swell.z)
        assertEquals(0.5f, MonsterAnimation.creeperWhite(0.5f), 1e-6f)
    }

    @Test
    fun spiderWalkAndDeathFlip() {
        val pose = ModelPose(MonsterMeshes.spider())
        MonsterAnimation.spider(pose, 0.0f, 0.0f, 0.0f, 1.0f)
        fun added(part: String) = pose[part].yaw - pose[part].rest.rotation.y
        assertEquals(-0.4f, added("right_hind_leg"), 1e-5f)
        assertEquals(0.4f, added("left_hind_leg"), 1e-5f)
        assertEquals(0.4f, added("right_middle_hind_leg"), 1e-5f)
        assertEquals(-0.4f, added("left_middle_hind_leg"), 1e-5f)
        assertEquals(180.0f, SpiderRenderer.FLIP)
        assertEquals(180.0f, EntityRenderLogic.deathFall(100.0f, SpiderRenderer.FLIP))
    }

    @Test
    fun slimeOfSizeTwo() {
        val scale = MonsterAnimation.slimeScale(2.0f, 0.0f)
        assertEquals(Vec3f(2.0f, 2.0f, 2.0f), scale)
        val outer = MonsterMeshes.slimeOuter().find("cube")!!.cubes.single()
        assertEquals(16.0f, outer.size.x * scale.x)
        assertEquals(16.0f, outer.size.y * scale.y)
        assertEquals(0.5f, EntityRenderLogic.cubeShadowRadius(2))
    }

    @Test
    fun blazeRodZero() {
        val rod = MonsterMeshes.blaze().find("rod0")!!
        assertEquals(Vec3f(9.0f, -1.0f, 0.0f), rod.pivot)
        assertEquals(Vec3f(0.0f, 0.0f, 0.0f), rod.cubes.single().from)
        assertEquals(Vec3f(2.0f, 8.0f, 2.0f), rod.cubes.single().size)
    }

    @Test
    fun wardenCubes() {
        val mesh = MonsterMeshes.warden()
        val body = mesh.find("body")!!
        assertEquals(Vec3f(0.0f, -21.0f, 0.0f), body.pivot)
        assertEquals(Vec3f(-9.0f, -13.0f, -4.0f), body.cubes[0].from)
        assertEquals(Vec3f(18.0f, 21.0f, 11.0f), body.cubes[0].size)
        val leg = mesh.find("right_leg")!!
        assertEquals(Vec3f(-5.9f, -13.0f, 0.0f), leg.pivot)
        assertEquals(Vec3f(-3.1f, 0.0f, -3.0f), leg.cubes[0].from)
    }

    @Test
    fun guardianBeamAtCounter80() {
        val beam = GuardianBeam.compute(80, 0.0f, 80)
        assertEquals(80.0f, beam.t)
        assertEquals(1.0f, beam.scale)
        assertEquals(-1.0f + 2.5f * 3.0f, beam.v1(3.0f), 1e-6f)
    }

    @Test
    fun enderDragonWithAUniformHistory() {
        val flight = EnderDragonModel.Flight()
        repeat(64) { flight.record(70.0, 30.0f) }
        val pose = ModelPose(EnderDragonModel.MESH)
        EnderDragonModel.animate(pose, 0.0f, flight, 0.0f, 0, 0.0)
        for (i in 0 until 5) {
            val neck = pose["neck_$i"]
            assertEquals(0.0f, neck.yaw, 1e-6f)
            assertEquals(0.0f, neck.roll, 1e-6f)
            assertEquals(0.15f * cos(0.45f * i), neck.pitch, 1e-6f)
            if (i == 0) continue
            val previous = pose["neck_${i - 1}"]
            assertEquals(previous.y + sin(previous.pitch) * 10.0f, neck.y, 1e-4f)
            assertEquals(previous.z - cos(previous.pitch) * 10.0f, neck.z, 1e-4f)
            assertEquals(0.0f, neck.x, 1e-6f)
        }
        for (i in 0 until 12) assertEquals(pi, pose["tail_$i"].yaw, 1e-5f, "tail_$i")
        assertEquals(0.0f, pose["body"].roll, 1e-6f)
    }
}
