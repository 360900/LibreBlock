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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** rendering/entity-models test vectors for farm animals, pets, golems and the strider that the other quadruped tests leave out. */
class QuadrupedVectorsTest {
    private val pi = PI.toFloat()
    private val deg = pi / 180.0f
    private val legs = listOf("right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg")

    @Test
    fun cowWalk() {
        val pose = ModelPose(FarmMeshes.cow())
        QuadrupedAnimation.animate(pose, 0.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(1.4f, pose["right_hind_leg"].pitch, 1e-5f)
        assertEquals(1.4f, pose["left_front_leg"].pitch, 1e-5f)
        assertEquals(-1.4f, pose["left_hind_leg"].pitch, 1e-5f)
        assertEquals(-1.4f, pose["right_front_leg"].pitch, 1e-5f)
    }

    @Test
    fun adultSheepMirrorsOnlyItsRightLegs() {
        val sheep = FarmMeshes.sheep()
        for (leg in legs) {
            val cube = sheep.find(leg)!!.cubes.single()
            assertEquals(Vec2i(64, 32), cube.textureSize)
            assertEquals(leg.startsWith("right"), cube.mirror, leg)
        }
    }

    @Test
    fun sheepLayers() {
        assertEquals("sheep/sheep", SheepRenderer.SHEEP.adult.texture)
        assertEquals("sheep/sheep_wool", SheepRenderer.WOOL.adult.texture)
        assertEquals("sheep/sheep_wool_undercoat", SheepRenderer.UNDERCOAT.texture)
        assertTrue(SheepRenderer.WOOL.adult.mesh.find("body")!!.cubes.single().inflate == 1.75f)
        assertTrue(SheepRenderer.UNDERCOAT.mesh === SheepRenderer.SHEEP.adult.mesh)
        assertTrue(SheepWool.wool(sheared = false))
        assertFalse(SheepWool.undercoat(baby = false, jeb = false, dye = DyeColors.WHITE))
        assertTrue(SheepWool.undercoat(baby = false, jeb = false, dye = DyeColors.RED))
        assertFalse(SheepWool.wool(sheared = true))
        assertFalse(SheepWool.undercoat(baby = true, jeb = true, dye = DyeColors.RED))
    }

    @Test
    fun jebTintAdvancesOneDyePer25Ticks() {
        assertEquals(SheepWool.woolTint(DyeColors.VALUES[0]).rgb, SheepWool.jebTint(0.0f).rgb)
        assertEquals(SheepWool.woolTint(DyeColors.VALUES[1]).rgb, SheepWool.jebTint(25.0f).rgb)
    }

    @Test
    fun catAtRestAndSitting() {
        val mesh = PetMeshes.feline()
        val head = mesh.find("head")!!
        assertEquals(Vec3f(0.0f, 15.0f, -9.0f), head.pivot)
        assertEquals(Vec3f(5.0f, 4.0f, 5.0f), head.cubes[0].size)
        val rest = ModelPose(mesh)
        PetAnimations.Feline.animate(rest, false, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, crouching = false, sprinting = false, sitting = false)
        assertEquals(1.7278761f, rest["tail2"].pitch, 1e-6f)

        val sitting = ModelPose(mesh)
        PetAnimations.Feline.animate(sitting, false, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, crouching = false, sprinting = false, sitting = true)
        val body = sitting["body"]
        assertEquals(pi / 4.0f, body.pitch, 1e-6f)
        assertEquals(body.rest.pivot.y - 4.0f, body.y, 1e-5f)
        assertEquals(body.rest.pivot.z + 5.0f, body.z, 1e-5f)
    }

    @Test
    fun sittingWolfUpperBody() {
        val pose = ModelPose(PetMeshes.wolf())
        PetAnimations.Wolf.animate(pose, false, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, false, true, pi / 5.0f, 0.0f, 0.0f)
        val upper = pose["upper_body"]
        assertEquals(upper.rest.pivot.y + 2.0f, upper.y, 1e-5f)
        assertEquals(2.0f * pi / 5.0f, upper.pitch, 1e-6f)
        assertEquals(0.0f, upper.yaw)
    }

    @Test
    fun ironGolemWalk() {
        assertEquals(1.0f, PetAnimations.IronGolem.triangleWave(0.0f, 13.0f), 1e-6f)
        val pose = ModelPose(PetMeshes.ironGolem())
        PetAnimations.IronGolem.animate(pose, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0)
        assertEquals(1.3f, pose["right_arm"].pitch, 1e-5f)
        assertEquals(-1.7f, pose["left_arm"].pitch, 1e-5f)
        assertEquals(-1.5f, pose["right_leg"].pitch, 1e-5f)
        assertEquals(1.5f, pose["left_leg"].pitch, 1e-5f)
    }

    @Test
    fun striderAtRest() {
        for (age in listOf(0.0f, 3.0f, 17.25f)) {
            val pose = ModelPose(PetMeshes.strider())
            PetAnimations.strider(pose, false, 0.0f, 0.0f, 0.0f, 0.0f, age, ridden = false)
            assertEquals(2.0f, pose["body"].y, 1e-5f)
            assertEquals(8.0f, pose["left_leg"].y, 1e-5f)
            assertEquals(8.0f, pose["right_leg"].y, 1e-5f)
            val top = 0.1f * sin(0.4f * age)
            val middle = 0.1f * sin(0.2f * age)
            val bottom = -0.05f * sin(0.4f * age)
            assertEquals(-0.87266463f + top, pose["right_top_bristle"].roll, 1e-5f)
            assertEquals(-1.134464f + middle, pose["right_middle_bristle"].roll, 1e-5f)
            assertEquals(-1.2217305f + bottom, pose["right_bottom_bristle"].roll, 1e-5f)
            assertEquals(0.87266463f + top, pose["left_top_bristle"].roll, 1e-5f)
            assertEquals(1.134464f + middle, pose["left_middle_bristle"].roll, 1e-5f)
            assertEquals(1.2217305f + bottom, pose["left_bottom_bristle"].roll, 1e-5f)
        }
    }

    @Test
    fun striderFlowLegsAndBaby() {
        val pose = ModelPose(PetMeshes.strider())
        PetAnimations.strider(pose, false, 20.0f, 10.0f, 0.0f, 0.5f, 0.0f, ridden = false)
        assertEquals(0.0f, pose["left_leg"].pitch, 1e-6f)
        assertEquals(0.0f, pose["right_leg"].pitch, 1e-6f)
        assertEquals(8.0f, pose["right_leg"].y, 1e-5f)
        assertEquals(-0.87266463f + 0.6f * -0.25f, pose["right_top_bristle"].roll, 1e-5f)

        val baby = ModelPose(PetMeshes.babyStrider())
        PetAnimations.strider(baby, true, 0.0f, 0.0f, 0.0f, 0.25f, 0.0f, ridden = false)
        assertEquals(20.0f, baby["right_leg"].y, 1e-5f)
        assertEquals(baby["front_bristle"].rest.rotation.x + 0.6f * -0.25f, baby["front_bristle"].pitch, 1e-5f)
    }

    @Test
    fun rabbitHopKeepsTheRenderHeadAngles() {
        val hop = AnimationState().apply { start(0) }
        val idle = AnimationState()
        val pose = ModelPose(PetMeshes.rabbit())
        PetAnimations.rabbit(pose, false, 30.0f, 20.0f, 5.0f, hop, idle)
        assertEquals(30.0f * deg, pose["head"].yaw, 1e-5f)
        assertEquals(20.0f * deg + (-4.0f - 32.17f) / 2.0f * deg, pose["head"].pitch, 1e-3f)
        assertEquals(pose["body"].rest.rotation.x + (4.0f + 32.5f) / 2.0f * deg, pose["body"].pitch, 1e-3f)
    }

    @Test
    fun rabbitIdleTiltDrivesTheHead() {
        val hop = AnimationState()
        val idle = AnimationState().apply { start(0) }
        val pose = ModelPose(PetMeshes.rabbit())
        PetAnimations.rabbit(pose, false, 30.0f, 20.0f, 0.0f, hop, idle)
        assertEquals(pose["head"].rest.rotation.x, pose["head"].pitch, 1e-6f)
        assertEquals(0.0f, pose["head"].yaw, 1e-6f)
    }

    @Test
    fun idleArmadilloAppliesNoStateAnimation() {
        val none = AnimationState()
        val pose = ModelPose(PetMeshes.armadillo())
        PetAnimations.ArmadilloAnim.animate(pose, false, 0.0f, 0.0f, 0.0f, 0.0f, 40.0f, false, none, none, none)
        for (part in legs + "cube") {
            val p = pose[part]
            assertEquals(p.rest.pivot, Vec3f(p.x, p.y, p.z), part)
            assertEquals(p.rest.rotation, Vec3f(p.pitch, p.yaw, p.roll), part)
        }
    }

    @Test
    fun scaredBabyArmadillo() {
        val mesh = PetMeshes.babyArmadillo()
        assertEquals(Vec3f(0.0f, 20.7f, 0.5f), mesh.find("cube")!!.pivot)
        assertEquals(Vec3f(6.0f, 6.0f, 6.0f), mesh.find("cube")!!.cubes.single().size)
        val none = AnimationState()
        val pose = ModelPose(mesh)
        PetAnimations.ArmadilloAnim.animate(pose, true, 30.0f, 20.0f, 1.0f, 1.0f, 0.0f, true, none, none, none)
        assertTrue(pose["head"].visible)
        assertTrue(pose["left_front_leg"].visible)
        assertFalse(pose["left_hind_leg"].visible)
        assertEquals(pose["head"].rest.rotation, Vec3f(pose["head"].pitch, pose["head"].yaw, pose["head"].roll))
        assertEquals(pose["right_front_leg"].rest.rotation.x, pose["right_front_leg"].pitch, 1e-6f)

        val peeking = ModelPose(mesh)
        PetAnimations.ArmadilloAnim.animate(peeking, true, 30.0f, 20.0f, 1.0f, 1.0f, 0.0f, true, none, none, AnimationState().apply { start(0) })
        assertEquals(peeking["head"].rest.rotation.x - 70.0f * deg, peeking["head"].pitch, 1e-5f)
    }

    @Test
    fun coldAndWarmCows() {
        val cold = FarmMeshes.cow(FarmMeshes.CowType.COLD)
        val outer = cold.find("body")!!.cubes[0]
        assertEquals(Vec2i(20, 32), outer.textureOffset)
        assertEquals(Vec3f(12.0f, 18.0f, 10.0f), outer.size)
        assertEquals(0.5f, outer.inflate)
        assertEquals(Vec3f(-4.5f, -2.5f, -3.5f), cold.find("right_horn")!!.pivot)
        assertEquals(Vec3f(5.5f, -2.5f, -5.0f), cold.find("left_horn")!!.pivot)

        val warm = FarmMeshes.cow(FarmMeshes.CowType.WARM).find("head")!!.cubes
        val ears = warm.drop(2)
        assertEquals(listOf(Vec2i(27, 0), Vec2i(39, 0), Vec2i(27, 0), Vec2i(39, 0)), ears.map { it.textureOffset })
        assertEquals(listOf(Vec3f(4.0f, 2.0f, 2.0f), Vec3f(2.0f, 2.0f, 2.0f), Vec3f(4.0f, 2.0f, 2.0f), Vec3f(2.0f, 2.0f, 2.0f)), ears.map { it.size })
    }

    @Test
    fun coldPigAndChicken() {
        val pig = FarmMeshes.pig(cold = true).find("body")!!
        assertEquals(Vec3f(0.0f, 11.0f, 2.0f), pig.pivot)
        assertEquals(pi / 2.0f, pig.rotation.x, 1e-6f)
        assertEquals(listOf(Vec2i(28, 8), Vec2i(28, 32)), pig.cubes.map { it.textureOffset })
        assertEquals(listOf(0.0f, 0.5f), pig.cubes.map { it.inflate })
        for (cube in pig.cubes) assertEquals(Vec3f(10.0f, 16.0f, 8.0f), cube.size)

        val chicken = FarmMeshes.chicken(cold = true)
        val body = chicken.find("body")!!
        assertEquals(Vec3f(0.0f, 16.0f, 0.0f), body.pivot)
        assertEquals(pi / 2.0f, body.rotation.x, 1e-6f)
        assertEquals(listOf(Vec2i(0, 9), Vec2i(38, 9)), body.cubes.map { it.textureOffset })
        assertEquals(listOf(Vec3f(6.0f, 8.0f, 6.0f), Vec3f(0.0f, 3.0f, 5.0f)), body.cubes.map { it.size })
        val head = chicken.find("head")!!
        assertEquals(listOf(Vec2i(0, 0), Vec2i(44, 0)), head.cubes.map { it.textureOffset })
        assertEquals(listOf(Vec3f(4.0f, 6.0f, 3.0f), Vec3f(6.0f, 3.0f, 4.0f)), head.cubes.map { it.size })
        assertTrue("beak" in head.children && "wattle" in head.children)
    }

    @Test
    fun adultPolarBearRoot() {
        val mesh = PetMeshes.polarBear()
        val root = mesh.find("root")!!
        assertEquals(1.2f, root.scale.x, 1e-6f)
        val head = mesh.find("head")!!.pivot
        assertEquals(7.1968f, root.pivot.y + root.scale.y * head.y, 1e-3f)
        assertEquals(-19.2f, root.scale.z * head.z, 1e-4f)
    }

    @Test
    fun foxBabyLegScales() {
        val baby = ModelPose(PetMeshes.babyFox())
        PetKeyframes.BABY_FOX_WALK.apply(baby, 0.25f, 1.0f)
        for (leg in legs) assertEquals(Vec3f(1.0f, 1.15f, 1.0f), Vec3f(baby[leg].sx, baby[leg].sy, baby[leg].sz), leg)
    }

    @Test
    fun babyFoxCrouchUsesPupOffsetsEvenWhenPouncing() {
        val baby = ModelPose(PetMeshes.babyFox())
        PetAnimations.Fox.animate(baby, true, 45.0f, 30.0f, 0.0f, 0.0f, 0.0f, 0.5f, 0.1f, 5.0f, crouching = true, sleeping = false, sitting = true, pouncing = true, faceplanted = false)
        assertEquals(20.625f, baby["head"].y)
        assertEquals(0.0f, baby["head"].yaw)
        assertEquals(0.0f, baby["head"].pitch)
        assertEquals(0.1f, baby["head"].roll)
        assertEquals(20.8333f, baby["body"].y, 1e-4f)
        assertEquals(0.05f, baby["body"].yaw)
        for (leg in legs) assertEquals(if ("hind" in leg) 0.05f else 0.025f, baby[leg].roll, leg)
    }

    @Test
    fun babyFoxSleepingHeadAndPosePrecedence() {
        val baby = ModelPose(PetMeshes.babyFox())
        PetAnimations.Fox.animate(baby, true, 45.0f, 30.0f, 0.0f, 0.0f, 0.0f, 0.5f, 0.1f, 5.0f, crouching = false, sleeping = true, sitting = true, pouncing = false, faceplanted = false)
        assertEquals(0.0f, baby["head"].pitch)
        assertEquals(-2.0943951f, baby["head"].yaw, 1e-6f)
        assertEquals(0.0454545f, baby["head"].roll, 1e-6f)
        assertEquals(Vec3f(-2.0f, 20.925f, -3.875f), baby["head"].let { Vec3f(it.x, it.y, it.z) })
        assertEquals(Vec3f(-1.5f, 21.5f, 0.5f), baby["body"].let { Vec3f(it.x, it.y, it.z) })
        assertEquals(-2.1816616f, baby["tail"].pitch)
        assertTrue(legs.none { baby[it].visible })

        baby.reset()
        PetAnimations.Fox.animate(baby, true, 45.0f, 30.0f, 0.0f, 0.0f, 0.0f, 0.5f, 0.1f, 5.0f, crouching = true, sleeping = true, sitting = true, pouncing = false, faceplanted = false)
        assertEquals(20.625f, baby["head"].y)
        assertEquals(-2.0943951f, baby["head"].yaw, 1e-6f)
        assertEquals(0.0454545f, baby["head"].roll, 1e-6f)
        assertTrue(legs.all { baby[it].visible })
    }

    @Test
    fun babyFoxSittingKeepsWalkPitchOnHindLegs() {
        val baby = ModelPose(PetMeshes.babyFox())
        PetAnimations.Fox.animate(baby, true, 45.0f, 30.0f, 5.0f, 0.5f, 0.0f, 0.5f, 0.0f, 0.0f, crouching = false, sleeping = false, sitting = true, pouncing = false, faceplanted = false)
        assertEquals(-0.959931f, baby["body"].pitch)
        assertEquals(Vec3f(0.0f, 21.5f, -0.25f), baby["body"].let { Vec3f(it.x, it.y, it.z) })
        assertEquals(0.95993114f, baby["tail"].pitch)
        assertEquals(45.0f * deg, baby["head"].yaw, 1e-5f)
        assertEquals(30.0f * deg, baby["head"].pitch, 1e-5f)
        assertEquals(35.0f * deg, baby["right_hind_leg"].pitch, 1e-5f)
        assertEquals(-35.0f * deg, baby["left_hind_leg"].pitch, 1e-5f)
        assertEquals(-pi / 12.0f, baby["right_front_leg"].pitch)
    }
}
