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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonModel
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonRenderer
import org.libreblock.gui.rendering.entities.renderer.boss.WitherModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec test vectors for monsters and bosses (behaviors 66-75, 80, 84, 103-107, 112-113, 140-145, 151). */
class MonsterAndBossTest {

    @Test
    fun creeperWalkSwellAndWhiteFlash() {
        val pose = ModelPose(MonsterMeshes.creeper())
        MonsterAnimation.creeper(pose, 0.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(-1.4f, pose["right_hind_leg"].pitch, 1e-4f)
        assertEquals(-1.4f, pose["left_front_leg"].pitch, 1e-4f)
        assertEquals(1.4f, pose["left_hind_leg"].pitch, 1e-4f)
        assertEquals(1.4f, pose["right_front_leg"].pitch, 1e-4f)

        val swell = MonsterAnimation.creeperSwell(0.5f)
        val wobble = 1.0f + sin(50.0f) * 0.005f
        assertEquals((1.0f + 0.0625f * 0.4f) * wobble, swell.x, 1e-5f)
        assertEquals((1.0f + 0.0625f * 0.1f) / wobble, swell.y, 1e-5f)

        assertEquals(0.0f, MonsterAnimation.creeperWhite(0.2f), 1e-5f)
        assertEquals(0.5f, MonsterAnimation.creeperWhite(0.1f), 1e-5f)
    }

    @Test
    fun slimeMagmaCubeAndRavager() {
        assertEquals(1.0f, EntityRenderLogic.cubeShadowRadius(4), 1e-5f)
        val s2 = MonsterAnimation.slimeScale(2.0f, 0.0f)
        assertEquals(2.0f, s2.x, 1e-5f)

        val magma = ModelPose(MonsterMeshes.magmaCube())
        MonsterAnimation.magmaCube(magma, 1.0f)
        assertEquals(-6.8f, magma["cube0"].y, 1e-4f)
        assertEquals(5.1f, magma["cube7"].y, 1e-4f)

        val ravager = ModelPose(MonsterMeshes.ravager())
        MonsterAnimation.ravager(ravager, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.5f)
        assertEquals(0.0f, ravager["neck"].x, 1e-4f)
        assertEquals(-7.0f, ravager["neck"].y, 1e-4f)
        assertEquals(5.5f, ravager["neck"].z, 1e-4f)
        assertEquals((PI / 2.0 * sin(0.5 * PI / 4.0)).toFloat(), ravager["mouth"].pitch, 1e-4f)
    }

    @Test
    fun wardenLayersAndKeyframes() {
        val deg = (PI / 180.0).toFloat()
        val mesh = MonsterMeshes.warden()
        val body = mesh.find("body")!!
        assertEquals(-21.0f, body.pivot.y, 1e-4f)
        assertEquals(-9.0f, body.cubes[0].from.x, 1e-4f)
        val rLeg = mesh.find("right_leg")!!
        assertEquals(-5.9f, rLeg.pivot.x, 1e-4f)
        assertEquals(-3.1f, rLeg.cubes[0].from.x, 1e-4f)

        val layers = MonsterAnimation.wardenLayers(0.0f, 0.5f, 0.8f)
        assertEquals(listOf(
            MonsterAnimation.WardenLayer.BIOLUMINESCENT,
            MonsterAnimation.WardenLayer.PULSATING_SPOTS_1,
            MonsterAnimation.WardenLayer.PULSATING_SPOTS_2,
            MonsterAnimation.WardenLayer.TENDRILS,
            MonsterAnimation.WardenLayer.HEART,
        ), layers.map { it.first })
        assertEquals(0.25f, layers[1].second, 1e-4f)
        assertEquals(0.0f, layers[2].second, 1e-4f)

        val pose = ModelPose(mesh)
        MonsterKeyframes.WARDEN_EMERGE.apply(pose, 0.52f)
        assertEquals(-22.5f * deg, pose["body"].roll, 1e-4f)
        assertEquals(-21.0f + 56.0f, pose["body"].y, 1e-4f)
        assertEquals(-8.0f, pose["head"].x, 1e-4f)
        assertEquals(-13.0f + 11.0f, pose["head"].y, 1e-4f)

        pose.reset()
        MonsterKeyframes.WARDEN_ATTACK.apply(pose, 0.1667f)
        assertEquals(-90.0f * deg, pose["right_arm"].pitch, 1e-3f)
        assertEquals(-45.0f * deg, pose["right_arm"].yaw, 1e-3f)
        assertEquals(-61.1632f * deg, pose["left_arm"].pitch, 1e-3f)
        assertEquals(42.85882f * deg, pose["left_arm"].yaw, 1e-3f)
        assertEquals(11.52421f * deg, pose["left_arm"].roll, 1e-3f)

        pose.reset()
        MonsterKeyframes.WARDEN_ATTACK.apply(pose, 0.25f)
        assertEquals(-30.17493f * deg, pose["head"].pitch, 1e-3f)
        assertEquals(-13.0f + 2.0f, pose["head"].y, 1e-3f)
        assertEquals(-2.0f, pose["head"].z, 1e-3f)

        pose.reset()
        MonsterKeyframes.WARDEN_SONIC_BOOM.apply(pose, 1.875f)
        assertEquals(125.0f * deg, pose["right_ribcage"].yaw, 1e-3f)
        assertEquals(-125.0f * deg, pose["left_ribcage"].yaw, 1e-3f)

        pose.reset()
        MonsterKeyframes.WARDEN_SONIC_BOOM.apply(pose, 1.9167f)
        assertEquals(-45.0f * deg, pose["head"].pitch, 1e-3f)
        assertEquals(-3.0f, pose["head"].z, 1e-3f)
    }

    @Test
    fun blazeGhastSilverfishEndermiteBreezeCreaking() {
        val r0 = MonsterMeshes.blazeRod(0, 0.0f)
        assertEquals(9.0f, r0[0], 1e-4f)
        assertEquals(-1.0f, r0[1], 1e-4f)
        assertEquals(0.0f, r0[2], 1e-4f)
        val r4 = MonsterMeshes.blazeRod(4, 0.0f)
        assertEquals(4.949747f, r4[0], 1e-4f)
        assertEquals(1.583853f, r4[1], 1e-4f)
        assertEquals(4.949747f, r4[2], 1e-4f)
        val r5 = MonsterMeshes.blazeRod(5, 0.0f)
        assertEquals(-4.949747f, r5[0], 1e-4f)
        assertEquals(1.198856f, r5[1], 1e-4f)
        assertEquals(4.949747f, r5[2], 1e-4f)
        val r8 = MonsterMeshes.blazeRod(8, 0.0f)
        assertEquals(4.455033f, r8[0], 1e-4f)
        assertEquals(11.960170f, r8[1], 1e-4f)
        assertEquals(2.269952f, r8[2], 1e-4f)

        // Ghast LCG seed 1660 draw 0
        val lcg = EntityRenderLogic.Lcg48(1660L)
        assertEquals(25214902289L, lcg.state)
        assertEquals(0, lcg.nextInt(7))
        assertEquals(164699275963720L, lcg.state)
        val ghast = MonsterMeshes.ghast()
        assertEquals(-3.75f, ghast.find("tentacle0")!!.pivot.x, 1e-4f)
        assertEquals(24.6f, ghast.find("tentacle0")!!.pivot.y, 1e-4f)
        assertEquals(-5.0f, ghast.find("tentacle0")!!.pivot.z, 1e-4f)
        assertEquals(-1.25f, ghast.find("tentacle4")!!.pivot.x, 1e-4f)
        assertEquals(0.0f, ghast.find("tentacle4")!!.pivot.z, 1e-4f)

        // Silverfish & Endermite pivots
        val sf = MonsterMeshes.silverfish()
        assertEquals(20.0f, sf.find("segment2")!!.pivot.y, 1e-4f)
        assertEquals(1.0f, sf.find("segment2")!!.pivot.z, 1e-4f)
        val em = MonsterMeshes.endermite()
        assertEquals(21.0f, em.find("segment2")!!.pivot.y, 1e-4f)
        assertEquals(3.0f, em.find("segment2")!!.pivot.z, 1e-4f)

        // Breeze wind U scroll
        assertEquals(0.5f, MonsterAnimation.breezeWindOffset(75.0f), 1e-5f)

        // Creaking eyes glow
        assertTrue(CreakingRenderer.eyesGlow(active = true, tearingDown = false, glowingEyesFlag = false))
        assertFalse(CreakingRenderer.eyesGlow(active = false, tearingDown = false, glowingEyesFlag = true))
        assertTrue(CreakingRenderer.eyesGlow(active = false, tearingDown = true, glowingEyesFlag = true))
    }

    @Test
    fun guardianSpikesEyePlatesAndBeam() {
        val mesh = MonsterMeshes.guardian()
        val head = mesh.find("head")!!
        assertFalse(head.cubes[1].mirror)
        assertTrue(head.cubes[2].mirror)

        val pose = ModelPose(mesh)
        MonsterAnimation.guardian(pose, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f)
        assertEquals(7.92f, pose["spike0"].y, 1e-3f)
        assertEquals(8.08f, pose["spike0"].z, 1e-3f)
        assertEquals(-7.947709f, pose["spike4"].x, 1e-4f)
        assertEquals(16.0f, pose["spike4"].y, 1e-4f)

        pose.reset()
        MonsterAnimation.guardian(pose, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
        assertEquals(12.32f, pose["spike0"].y, 1e-3f)
        assertEquals(3.68f, pose["spike0"].z, 1e-3f)

        assertEquals(-2.0f, MonsterAnimation.guardianEyeX(0.0f, -1.0f, -5.0f, 0.0f), 1e-4f)
        assertEquals(2.0f, MonsterAnimation.guardianEyeX(0.0f, -1.0f, 5.0f, 0.0f), 1e-4f)
        assertEquals(0.0f, MonsterAnimation.guardianEyeX(0.0f, -1.0f, 0.0f, 5.0f), 1e-4f)

        val b80 = GuardianBeam.compute(80, 0.0f, 80)
        assertEquals(255, b80.red)
        assertEquals(223, b80.green)
        assertEquals(64, b80.blue)
        assertEquals(-1.0f, b80.v0, 1e-5f)
        assertEquals(0.5f, b80.capV, 1e-5f)
        assertEquals(-6.0f, b80.spin, 1e-5f)

        val b3 = GuardianBeam.compute(3, 0.5f, 80)
        assertEquals(64, b3.red)
        assertEquals(32, b3.green)
        assertEquals(128, b3.blue)
        assertEquals(-0.25f, b3.v0, 1e-5f)
        assertEquals(0.0f, b3.capV, 1e-5f)
        assertEquals(-0.2625f, b3.spin, 1e-5f)
    }

    @Test
    fun enderDragonAnimationHistoryDeathAndTick() {
        val flight = EnderDragonModel.Flight()
        flight.record(70.0, 30.0f)
        val pose = ModelPose(EnderDragonModel.MESH)
        EnderDragonModel.animate(pose, 0.0f, flight, 0.0f, 0, 0.0)
        assertEquals(0.2f, pose["jaw"].pitch, 1e-5f)
        assertEquals(-31.726248f, pose["root"].y, 1e-3f)
        assertEquals(-48.0f, pose["root"].z, 1e-4f)
        assertEquals(0.000597f, pose["root"].pitch, 1e-4f)
        assertEquals(1.001711f, pose["left_hind_leg"].pitch, 1e-4f)
        assertEquals(0.0f, pose["body"].roll, 1e-5f)
        assertEquals(PI.toFloat(), pose["tail_0"].yaw, 1e-4f)

        pose.reset()
        EnderDragonModel.animate(pose, 0.25f, flight, 0.0f, 0, 0.0)
        assertEquals(0.4f, pose["jaw"].pitch, 1e-5f)
        assertEquals(0.125f, pose["left_wing"].pitch, 1e-4f)
        assertEquals(-0.9f, pose["left_wing"].roll, 1e-4f)
        assertEquals(0.9f, pose["right_wing"].roll, 1e-4f)
        assertEquals(0.25f, pose["right_wing"].yaw, 1e-4f)

        assertEquals(0.5f, EnderDragonRenderer.dissolveAlpha(100.0f), 1e-5f)
        val d100 = EnderDragonRenderer.deathRays(100.0f)
        assertEquals(0.5f, d100.d, 1e-5f)
        assertEquals(0.0f, d100.overdrive, 1e-5f)
        assertEquals(22, d100.count)
        assertEquals(1.0f, d100.originAlpha, 1e-5f)

        val d180 = EnderDragonRenderer.deathRays(180.0f)
        assertEquals(0.9f, d180.d, 1e-5f)
        assertEquals(0.5f, d180.overdrive, 1e-5f)
        assertEquals(51, d180.count)
        assertEquals(0.5f, d180.originAlpha, 1e-5f)
        assertEquals(10.0f, d180.length(0.0f), 1e-5f)
        assertEquals(2.0f, d180.width(0.0f), 1e-5f)

        val t1 = EnderDragonModel.Flight()
        t1.tickFlap(dying = false, sitting = false, ai = true, horizontal = 0.0, vertical = 0.0)
        assertEquals(0.2f, t1.flap, 1e-5f)

        val t2 = EnderDragonModel.Flight()
        t2.tickFlap(dying = false, sitting = false, ai = true, horizontal = 0.4, vertical = -1.0)
        assertEquals(0.02f, t2.flap, 1e-5f)

        val t3 = EnderDragonModel.Flight()
        t3.tickFlap(dying = false, sitting = false, ai = false, horizontal = 0.0, vertical = 0.0)
        assertEquals(0.5f, t3.flap, 1e-5f)
    }

    @Test
    fun hoglinVexAndWither() {
        val hAdult = ModelPose(HoglinModel.adult())
        HoglinModel.animate(hAdult, false, 0.0f, 0.0f, 0.5f, 0.0f)
        assertEquals(0.6f, hAdult["right_front_leg"].pitch, 1e-4f)
        assertEquals(-0.6f, hAdult["left_front_leg"].pitch, 1e-4f)
        assertEquals(-0.6f, hAdult["right_hind_leg"].pitch, 1e-4f)
        assertEquals(0.6f, hAdult["left_hind_leg"].pitch, 1e-4f)
        assertEquals(-0.698132f, hAdult["right_ear"].roll, 1e-4f)
        assertEquals(0.698132f, hAdult["left_ear"].roll, 1e-4f)
        assertEquals(0.872665f, hAdult["head"].pitch, 1e-4f)

        val hBaby = ModelPose(HoglinModel.baby())
        HoglinModel.animate(hBaby, true, 0.0f, 0.0f, 0.0f, 0.0f)
        assertEquals(-0.698132f, hBaby["right_ear"].roll, 1e-4f)
        assertEquals(0.698132f, hBaby["left_ear"].roll, 1e-4f)

        hBaby.reset()
        HoglinModel.animate(hBaby, true, 0.0f, (PI / 2.0).toFloat(), 0.5f, 0.0f)
        assertEquals(-1.198132f, hBaby["right_ear"].roll, 1e-4f)
        assertEquals(1.198132f, hBaby["left_ear"].roll, 1e-4f)

        val vex = ModelPose(MonsterMeshes.vex())
        MonsterAnimation.vex(vex, 0.0f, 0.0f, 0.0f, charging = false, right = false, left = false)
        assertEquals(0.728319f, vex["right_arm"].roll, 1e-4f)
        assertEquals(-0.728319f, vex["left_arm"].roll, 1e-4f)
        assertEquals(0.157080f, vex["body"].pitch, 1e-4f)
        assertEquals(1.382300f, vex["left_wing"].yaw, 1e-4f)
        assertEquals(-1.382300f, vex["right_wing"].yaw, 1e-4f)
        assertEquals(-0.471239f, vex["left_wing"].roll, 1e-4f)
        assertEquals(0.471239f, vex["right_wing"].roll, 1e-4f)

        vex.reset()
        MonsterAnimation.vex(vex, 0.0f, 0.0f, 0.0f, charging = true, right = true, left = false)
        assertEquals(0.0f, vex["body"].pitch, 1e-4f)
        assertEquals(3.665191f, vex["right_arm"].pitch, 1e-4f)
        assertEquals(0.261799f, vex["right_arm"].yaw, 1e-4f)
        assertEquals(-0.571239f, vex["right_arm"].roll, 1e-4f)
        assertEquals(0.0f, vex["left_arm"].pitch, 1e-4f)
        assertEquals(-0.728319f, vex["left_arm"].roll, 1e-4f)

        assertEquals(2.0f, WitherModel.extraScale(0.0f), 1e-5f)
        assertEquals(1.5f, WitherModel.extraScale(220.0f), 1e-5f)
        assertTrue(WitherModel.isInvulnerableTexture(100.0f))
        assertFalse(WitherModel.isInvulnerableTexture(0.0f))
        assertFalse(WitherModel.isInvulnerableTexture(5.0f))
        assertTrue(WitherModel.isInvulnerableTexture(10.0f))
    }

    @Test
    fun guardianEyeHeightAndRest() {
        val mesh = MonsterMeshes.guardian()
        val pose = ModelPose(mesh)
        assertEquals(0.0f, pose["eye"].x); assertEquals(0.0f, pose["eye"].y); assertEquals(-8.25f, pose["eye"].z)
        MonsterAnimation.guardianEye(pose, MonsterAnimation.guardianEyeX(0.0f, -1.0f, -5.0f, 0.0f), above = false)
        assertEquals(-2.0f, pose["eye"].x, 1e-4f)
        assertEquals(1.0f, pose["eye"].y)
        MonsterAnimation.guardianEye(pose, MonsterAnimation.guardianEyeX(0.0f, -1.0f, 5.0f, 0.0f), above = true)
        assertEquals(2.0f, pose["eye"].x, 1e-4f)
        assertEquals(0.0f, pose["eye"].y)

        val spikes = ModelPose(mesh)
        MonsterAnimation.guardian(spikes, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f)
        assertEquals(-7.947709f, spikes["spike4"].z, 1e-4f)
        assertEquals(2.35f, GuardianRenderer.ELDER_MODEL.mesh.parts["root"]!!.scale.x, 1e-6f)
    }

    @Test
    fun ghastTentacleLengths() {
        val mesh = MonsterMeshes.ghast()
        val lengths = (0 until 9).map { mesh.find("tentacle$it")!!.cubes.single().size.y.toInt() }
        assertEquals(listOf(8, 13, 9, 11, 11, 10, 12, 9, 12), lengths)
        assertEquals(24.6f, mesh.find("tentacle4")!!.pivot.y, 1e-4f)
    }

    @Test
    fun guardianBeamGeometry() {
        val b80 = GuardianBeam.compute(80, 0.0f, 80)
        assertEquals(0xFFFFDF40.toInt(), GuardianBeam.color(b80))
        val matrix = MMat4f()
        val length = GuardianBeam.transform(matrix, 0.5f, 3.0f, 4.0f, 0.0f)
        assertEquals(6.0f, length, 1e-5f)
        val far = matrix.unsafe * Vec3f(0.0f, 5.0f, 0.0f)
        assertEquals(3.0f, far.x, 2e-3f); assertEquals(4.5f, far.y, 2e-3f); assertEquals(0.0f, far.z, 2e-3f)

        val quads = GuardianBeam.quads(b80, length)
        assertEquals(12, quads.size)
        val first = quads[0]
        assertEquals(cos(-6.0f + PI.toFloat()) * 0.2f, first.x, 1e-5f)
        assertEquals(sin(-6.0f + PI.toFloat()) * 0.2f, first.z, 1e-5f)
        assertEquals(length, first.y); assertEquals(0.4999f, first.u); assertEquals(-1.0f + 2.5f * length, first.v, 1e-5f)
        assertEquals(0.0f, quads[2].y); assertEquals(0.0f, quads[2].u); assertEquals(-1.0f, quads[2].v, 1e-5f)
        assertEquals(cos(-6.0f + PI.toFloat() / 2) * 0.2f, quads[4].x, 1e-5f)
        for (cap in quads.subList(8, 12)) {
            assertEquals(length, cap.y)
            assertEquals(0.282f, sqrt(cap.x * cap.x + cap.z * cap.z), 1e-5f)
        }
        assertEquals(1.0f, quads[8].v, 1e-5f); assertEquals(0.5f, quads[10].v, 1e-5f); assertEquals(1.0f, quads[9].u)

        val b3 = GuardianBeam.compute(3, 0.5f, 80)
        assertEquals(0xFF402080.toInt(), GuardianBeam.color(b3))
        val cap3 = GuardianBeam.quads(b3, 2.0f)
        assertEquals(0.5f, cap3[8].v, 1e-5f); assertEquals(0.0f, cap3[10].v, 1e-5f)
    }

    @Test
    fun enderDragonDeathRays() {
        val d100 = EnderDragonRenderer.rayVertices(MMat4f().unsafe, 100.0f)
        assertEquals(22 * 9, d100.size)
        val random = EntityRenderLogic.Lcg48(432L)
        val expected = MMat4f()
        val tau = (2.0 * PI).toFloat()
        for (ray in 0 until 2) {
            expected.rotateXAssign(random.nextFloat() * tau); expected.rotateYAssign(random.nextFloat() * tau); expected.rotateZAssign(random.nextFloat() * tau)
            expected.rotateXAssign(random.nextFloat() * tau); expected.rotateYAssign(random.nextFloat() * tau); expected.rotateZAssign(random.nextFloat() * tau + 0.5f * PI.toFloat() / 2)
            val length = 20.0f * random.nextFloat() + 5.0f
            val width = 2.0f * random.nextFloat() + 1.0f
            val triangles = d100.subList(ray * 9, ray * 9 + 9)
            for (index in 0 until 9 step 3) {
                assertEquals(-1, triangles[index].color)
                assertEquals(0.0f, triangles[index].position.x, 1e-6f)
            }
            assertEquals(0x00FF00FF, triangles[1].color)
            val b = expected.unsafe * Vec3f(0.0f, length, width)
            val actual = triangles[5].position
            assertEquals(b.x, actual.x, 1e-4f); assertEquals(b.y, actual.y, 1e-4f); assertEquals(b.z, actual.z, 1e-4f)
            val l = triangles[1].position
            assertEquals(sqrt(length * length + width * width), sqrt(l.x * l.x + l.y * l.y + l.z * l.z), 1e-4f)
        }

        val d180 = EnderDragonRenderer.rayVertices(MMat4f().unsafe, 180.0f)
        assertEquals(51 * 9, d180.size)
        assertEquals(0x7FFFFFFF, d180[0].color)
        assertTrue(EnderDragonRenderer.rayVertices(MMat4f().unsafe, 0.0f).isEmpty())
    }

    @Test
    fun energySwirlOffsets() {
        // Behavior 66: U and V offset (age × 0.01) remainder 1, keeping the sign of the dividend
        assertEquals(0.5f, MonsterAnimation.creeperSwirlOffset(50.0f), 1e-5f)
        assertEquals(0.5025f, MonsterAnimation.creeperSwirlOffset(150.25f), 1e-5f)
        assertEquals(-0.3f, MonsterAnimation.creeperSwirlOffset(-30.0f), 1e-5f)
        // Behavior 104: U offset (cos(0.02 × age) × 3) remainder 1, V offset (0.01 × age) remainder 1
        val half = WitherModel.armorUvOffset(50.0f)
        assertEquals(cos(1.0f) * 3.0f - 1.0f, half[0], 1e-5f)
        assertEquals(0.5f, half[1], 1e-5f)
        val negative = WitherModel.armorUvOffset(150.0f)
        assertEquals(cos(3.0f) * 3.0f + 2.0f, negative[0], 1e-5f)
        assertTrue(negative[0] < 0.0f)
        assertEquals(0.5f, negative[1], 1e-5f)
    }
}
