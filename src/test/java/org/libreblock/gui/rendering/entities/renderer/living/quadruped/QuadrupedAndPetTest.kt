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

import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.entities.animal.Armadillo
import org.libreblock.gui.rendering.entities.model.code.AnimationState
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Spec test vectors for quadrupeds, farm animals, pets, golems, strider, armadillo, goat, panda and polar bear. */
class QuadrupedAndPetTest {

    @Test
    fun farmVariantsAndBabies() {
        val coldCow = FarmMeshes.cow(FarmMeshes.CowType.COLD)
        val coldBody = coldCow.find("body")!!
        assertTrue(coldBody.cubes.any { it.inflate == 0.5f && it.size.x == 12.0f && it.size.y == 18.0f && it.size.z == 10.0f })
        assertEquals(2, coldCow.find("head")!!.children.size)

        val warmCow = FarmMeshes.cow(FarmMeshes.CowType.WARM)
        assertEquals(6, warmCow.find("head")!!.cubes.size)

        val coldPig = FarmMeshes.pig(cold = true)
        assertEquals(2, coldPig.find("body")!!.cubes.size)

        val coldChicken = FarmMeshes.chicken(cold = true)
        assertEquals(2, coldChicken.find("body")!!.cubes.size)
        assertEquals(2, coldChicken.find("head")!!.cubes.size)

        val babyCow = FarmMeshes.babyCow()
        assertEquals(13.569f, babyCow.find("head")!!.pivot.y, 1e-4f)
        assertEquals(3.0f, babyCow.find("body")!!.pivot.x, 1e-4f)

        val babyPig = FarmMeshes.babyPig()
        assertEquals(19.0f, babyPig.find("body")!!.pivot.y, 1e-4f)
        assertEquals(-2.0f, babyPig.find("head")!!.pivot.z, 1e-4f)

        val babySheep = FarmMeshes.babySheep()
        assertEquals(17.0f, babySheep.find("body")!!.pivot.y, 1e-4f)
        assertEquals(15.5f, babySheep.find("head")!!.pivot.y, 1e-4f)

        val babyRabbit = PetMeshes.babyRabbit()
        val bodyGroup = babyRabbit.find("body")!!
        assertEquals(1.6f, bodyGroup.pivot.z, 1e-4f)
        val bodyCube = babyRabbit.find("body_cube")!!
        assertEquals(-2.0f, bodyCube.pivot.y, 1e-4f)
        assertEquals(6.0f, bodyCube.cubes[0].size.z, 1e-4f)
    }

    @Test
    fun sheepJebAndWool() {
        assertEquals(0xE6E6E6, SheepWool.woolTint(DyeColors.WHITE).rgb)
        assertFalse(SheepWool.undercoat(invisible = false, baby = false, jeb = false, dye = DyeColors.WHITE))
        assertTrue(SheepWool.undercoat(invisible = false, baby = false, jeb = true, dye = DyeColors.WHITE))
        assertFalse(SheepWool.wool(invisible = false, sheared = true))

        val jeb = SheepWool.jebTint(37.5f)
        val a = SheepWool.woolTint(DyeColors.VALUES[1])
        val b = SheepWool.woolTint(DyeColors.VALUES[2])
        assertEquals(a.red + floor(0.5f * (b.red - a.red)).toInt(), jeb.red)
        assertEquals(a.green + floor(0.5f * (b.green - a.green)).toInt(), jeb.green)
        assertEquals(a.blue + floor(0.5f * (b.blue - a.blue)).toInt(), jeb.blue)
    }

    @Test
    fun wolfTailShakeAndArmorCrackiness() {
        assertEquals(1.0995574f, PetAnimations.Wolf.tailAngle(angry = false, tame = true, health = 10.0f, maxHealth = 20.0f), 1e-4f)
        assertEquals(-0.4712389f, PetAnimations.Wolf.shakeRoll(0.9f, 0.0f), 1e-4f)
        val pose = ModelPose(PetMeshes.wolf())
        PetAnimations.Wolf.animate(pose, false, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, false, false, 1.0995574f, 0.0f, 0.9f)
        assertEquals(-0.4712389f, pose["real_head"].roll, 1e-4f)
        assertEquals(PetAnimations.Wolf.Crackiness.NONE, PetAnimations.Wolf.armorCrackiness(0, 64))
        assertEquals(PetAnimations.Wolf.Crackiness.LOW, PetAnimations.Wolf.armorCrackiness(5, 64))
        assertEquals(PetAnimations.Wolf.Crackiness.MEDIUM, PetAnimations.Wolf.armorCrackiness(30, 64))
        assertEquals(PetAnimations.Wolf.Crackiness.HIGH, PetAnimations.Wolf.armorCrackiness(50, 64))
        assertEquals(PetAnimations.Wolf.Crackiness.NONE, PetAnimations.Wolf.armorCrackiness(5, 0))
    }

    @Test
    fun catTicksAndLieTransform() {
        val full = PetAnimations.Feline.catLieTransform(1.0f, false)
        assertEquals(0.4f, full[0], 1e-5f)
        assertEquals(0.15f, full[1], 1e-5f)
        assertEquals(0.1f, full[2], 1e-5f)
        assertEquals(90.0f, full[3], 1e-4f)

        val state = PetAnimations.Feline.CatState()
        state.tick(lying = true, relaxed = false)
        state.tick(lying = true, relaxed = false)
        assertEquals(0.225f, state.lieDown(0.5f), 1e-5f)
        assertEquals(0.12f, state.tailLieDown(0.5f), 1e-5f)
        val mid = PetAnimations.Feline.catLieTransform(state.lieDown(0.5f), false)
        assertEquals(0.09f, mid[0], 1e-5f)
        assertEquals(0.03375f, mid[1], 1e-5f)
        assertEquals(0.0225f, mid[2], 1e-5f)
        assertEquals(20.25f, mid[3], 1e-4f)

        repeat(5) { state.tick(lying = true, relaxed = false) }
        assertEquals(1.0f, state.lieDown(1.0f), 1e-5f)
        assertEquals(0.56f, state.tailLieDown(1.0f), 1e-5f)
    }

    @Test
    fun foxFaceplantInterestCrouchAndBabyWalk() {
        val counter = PetAnimations.Fox.FaceplantCounter()
        val pose = ModelPose(PetMeshes.fox())
        PetAnimations.Fox.animate(pose, false, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, false, false, false, false, true, counter)
        assertEquals(0.67f, counter.value, 1e-5f)
        assertEquals(0.0951615f, pose["right_hind_leg"].pitch, 1e-4f)
        assertEquals(0.0951615f, pose["left_front_leg"].pitch, 1e-4f)

        val foxState = PetAnimations.Fox.FoxState()
        foxState.tick(interested = true, crouching = true)
        foxState.tick(interested = true, crouching = true)
        assertEquals(0.64f, foxState.interest(1.0f), 1e-5f)
        assertEquals(0.221168f, foxState.headRoll(1.0f), 1e-4f)
        foxState.tick(interested = false, crouching = true)
        assertEquals(0.6f, foxState.crouch(1.0f), 1e-5f)
        foxState.tick(interested = false, crouching = false)
        assertEquals(0.0f, foxState.crouch(1.0f), 1e-5f)

        val babyPose = ModelPose(PetMeshes.babyFox())
        PetKeyframes.BABY_FOX_WALK.apply(babyPose, 0.25f, 1.0f)
        val deg = (PI / 180.0).toFloat()
        assertEquals(35.0f * deg, babyPose["right_hind_leg"].pitch, 1e-4f)
        assertEquals(-35.0f * deg, babyPose["left_hind_leg"].pitch, 1e-4f)
        assertEquals(-35.0f * deg, babyPose["right_front_leg"].pitch, 1e-4f)
        assertEquals(35.0f * deg, babyPose["left_front_leg"].pitch, 1e-4f)
        assertEquals(1.15f, babyPose["right_hind_leg"].sy, 1e-4f)
        assertEquals(18.125f + 1.025f, babyPose["head"].y, 1e-4f)
    }

    @Test
    fun ironGolemSwayAndAttack() {
        assertEquals(-5.5f, PetAnimations.IronGolem.swayRollDegrees(0.0f, 1.0f), 1e-4f)
        assertEquals(1.0f, PetAnimations.IronGolem.triangleWave(10.0f, 10.0f), 1e-4f)
        val pose = ModelPose(PetMeshes.ironGolem())
        PetAnimations.IronGolem.animate(pose, 0.0f, 0.0f, 0.0f, 0.0f, 10.0f, 0)
        assertEquals(-0.5f, pose["right_arm"].pitch, 1e-4f)
        assertEquals(-0.5f, pose["left_arm"].pitch, 1e-4f)
    }

    @Test
    fun striderAdultRiddenAndBaby() {
        val pose = ModelPose(PetMeshes.strider())
        PetAnimations.strider(pose, false, 20.0f, 10.0f, 0.0f, 0.5f, 0.0f, ridden = false)
        assertEquals(0.174533f, pose["body"].pitch, 1e-4f)
        assertEquals(0.349066f, pose["body"].yaw, 1e-4f)
        assertEquals(0.0f, pose["body"].roll, 1e-4f)
        assertEquals(0.0436332f, pose["left_leg"].roll, 1e-4f)
        assertEquals(-0.0436332f, pose["right_leg"].roll, 1e-4f)
        assertEquals(-1.0226646f, pose["right_top_bristle"].roll, 1e-4f)
        assertEquals(-1.434464f, pose["right_middle_bristle"].roll, 1e-4f)
        assertEquals(-1.5467305f, pose["right_bottom_bristle"].roll, 1e-4f)
        assertEquals(0.7226646f, pose["left_top_bristle"].roll, 1e-4f)
        assertEquals(0.834464f, pose["left_middle_bristle"].roll, 1e-4f)
        assertEquals(0.8967305f, pose["left_bottom_bristle"].roll, 1e-4f)
        assertEquals(1.0f, pose["body"].y, 1e-4f)
        assertEquals(8.0f, pose["left_leg"].y, 1e-4f)

        pose.reset()
        PetAnimations.strider(pose, false, 20.0f, 10.0f, (PI / 3.0).toFloat(), 0.5f, 0.0f, ridden = true)
        assertEquals(0.0f, pose["body"].pitch, 1e-4f)
        assertEquals(0.0f, pose["body"].yaw, 1e-4f)
        assertEquals(0.1f, pose["body"].roll, 1e-4f)
        assertEquals(0.353553f, pose["left_leg"].pitch, 1e-4f)
        assertEquals(-0.353553f, pose["right_leg"].pitch, 1e-4f)
        assertEquals(7.292893f, pose["left_leg"].y, 1e-4f)
        assertEquals(8.707107f, pose["right_leg"].y, 1e-4f)

        val babyPose = ModelPose(PetMeshes.babyStrider())
        PetAnimations.strider(babyPose, true, 0.0f, 0.0f, 0.0f, 0.25f, 0.0f, ridden = false)
        assertEquals(-0.15f, babyPose["front_bristle"].pitch, 1e-4f)
        assertEquals(-0.3f, babyPose["middle_bristle"].pitch, 1e-4f)
        assertEquals(-0.325f, babyPose["back_bristle"].pitch, 1e-4f)
        assertEquals(16.75f, babyPose["body"].y, 1e-4f)
        assertEquals(20.0f, babyPose["left_leg"].y, 1e-4f)
    }

    @Test
    fun armadilloWalkRollOutBabyRollUpAndHeadClamp() {
        val deg = (PI / 180.0).toFloat()
        val pose = ModelPose(PetMeshes.armadillo())
        val none = AnimationState()
        PetAnimations.ArmadilloAnim.animate(pose, false, -50.0f, 40.0f, 0.30304f, 0.4f, 0.0f, false, none, none, none)
        assertEquals(0.436332f, pose["head"].pitch, 1e-4f)
        assertEquals(-0.567232f, pose["head"].yaw, 1e-4f)
        assertEquals(4.6f * deg, pose["body"].roll, 1e-4f)
        assertEquals(21.2f, pose["body"].y, 1e-4f)
        assertEquals(0.0f, pose["right_hind_leg"].pitch, 1e-4f)
        assertEquals(50.0f * deg, pose["left_hind_leg"].pitch, 1e-4f)
        assertEquals(-2.5f * deg, pose["head"].roll, 1e-4f)
        assertFalse(pose["cube"].visible)

        pose.reset()
        val rollOut = AnimationState().apply { start(0.0f) }
        PetAnimations.ArmadilloAnim.animate(pose, false, 0.0f, 0.0f, 0.0f, 0.0f, 11.5f, true, rollOut, none, none)
        assertEquals(-68.90625f * deg, pose["right_front_leg"].pitch, 1e-4f)

        pose.reset()
        PetAnimations.ArmadilloAnim.animate(pose, false, 0.0f, 0.0f, 0.0f, 0.0f, 5.0f, true, rollOut, none, none)
        assertEquals(-3.0f, pose["right_front_leg"].x, 1e-4f)
        assertEquals(19.0f, pose["right_front_leg"].y, 1e-4f)
        assertEquals(-5.0f, pose["right_front_leg"].z, 1e-4f)

        val babyPose = ModelPose(PetMeshes.babyArmadillo())
        val rollUp = AnimationState().apply { start(0.0f) }
        PetAnimations.ArmadilloAnim.animate(babyPose, true, 0.0f, 0.0f, 0.0f, 0.0f, 3.0f, false, none, rollUp, none)
        assertEquals(15.0f, babyPose["body"].y, 1e-4f)
        assertEquals(17.5f * deg, babyPose["head"].pitch, 1e-4f)
        assertEquals(-35.0f * deg, babyPose["right_hind_leg"].pitch, 1e-4f)
        assertEquals(-45.0f * deg, babyPose["left_hind_leg"].pitch, 1e-4f)
        assertEquals(12.7f, babyPose["cube"].y, 1e-4f)

        babyPose.reset()
        assertTrue(PetAnimations.ArmadilloAnim.inShell(Armadillo.States.SCARED, 0))
        PetAnimations.ArmadilloAnim.animate(babyPose, true, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, true, none, none, none)
        assertFalse(babyPose["body_boxes"].visible)
        assertFalse(babyPose["tail"].visible)
        assertFalse(babyPose["right_hind_leg"].visible)
        assertTrue(babyPose["right_front_leg"].visible)
        assertTrue(babyPose["cube"].visible)
    }

    @Test
    fun goatRammingAndBabyRest() {
        val ram = PetAnimations.Goat.RamState()
        ram.onEvent(58)
        repeat(10) { ram.tick() }
        assertEquals(0.2617994f, ram.ramPitch(false), 1e-4f)
        repeat(10) { ram.tick() }
        assertEquals(0.9162979f, ram.ramPitch(true), 1e-4f)
        ram.onEvent(59)
        ram.tick()
        assertEquals(18, ram.counter)
        assertEquals((27.0 * PI / 180.0).toFloat(), ram.ramPitch(false), 1e-4f)

        val babyPose = ModelPose(PetMeshes.babyGoat())
        PetAnimations.Goat.animate(babyPose, true, 0.0f, 0.0f, 0.0f, 0.0f, true, true, 0.0f)
        assertEquals((PI / 8.0).toFloat(), babyPose["head"].pitch, 1e-4f)
    }

    @Test
    fun pandaSneezeRollAndSitDecay() {
        val pose = ModelPose(PetMeshes.panda())
        val deg = (PI / 180.0).toFloat()
        PetAnimations.Panda.animate(pose, false, 0.0f, 0.1f / deg, 0.0f, 0.0f, 0.0f, false, true, 7, 0.0f, false, false, 0.0f, 0.0f)
        assertEquals(-0.392699f, pose["head"].pitch, 1e-4f)
        pose.reset()
        PetAnimations.Panda.animate(pose, false, 0.0f, 0.1f / deg, 0.0f, 0.0f, 0.0f, false, true, 17, 0.0f, false, false, 0.0f, 0.0f)
        assertEquals(-0.785398f, pose["head"].pitch, 1e-4f)
        pose.reset()
        PetAnimations.Panda.animate(pose, false, 0.0f, 0.1f / deg, 0.0f, 0.0f, 0.0f, false, true, 22, 0.0f, false, false, 0.0f, 0.0f)
        assertEquals(0.1f, pose["head"].pitch, 1e-4f)

        val roll = PetAnimations.Panda.rollTransform(1.5f, false)
        assertNotNull(roll)
        assertEquals(19.285714f, roll[1], 1e-4f)
        assertEquals(0.214286f, roll[0], 1e-4f)

        val st = PetAnimations.Panda.PandaState()
        st.sneezing = true
        repeat(20) { st.tick(false, false, false, false) }
        assertTrue(st.sneezing)
        assertEquals(20, st.sneezeCounter)
        st.tick(false, false, false, false)
        assertFalse(st.sneezing)
        assertEquals(0, st.sneezeCounter)

        st.sitting = true
        repeat(7) { st.tick(false, false, false, false) }
        assertEquals(1.0f, st.sit(1.0f), 1e-5f)
        st.sitting = false
        val expected = floatArrayOf(0.81f, 0.62f, 0.43f, 0.24f, 0.05f, 0.0f)
        for (v in expected) {
            st.tick(false, false, false, false)
            assertEquals(v, st.sit(1.0f), 1e-4f)
        }
    }

    @Test
    fun polarBearStandingAndBaby() {
        val adult = PetMeshes.polarBear()
        assertEquals(-4.8032f, adult.find("root")!!.pivot.y, 1e-3f)
        val stand = PetAnimations.PolarBear.StandState()
        repeat(4) { stand.tick(true) }
        val s = stand.amount(0.5f)
        assertEquals(0.583333f, s, 1e-4f)
        val pose = ModelPose(adult)
        PetAnimations.PolarBear.animate(pose, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, s)
        assertEquals(7.194444f, pose["right_front_leg"].y, 1e-4f)
        assertEquals(-6.638889f, pose["right_front_leg"].z, 1e-4f)
        assertEquals(-0.481056f, pose["right_front_leg"].pitch, 1e-4f)
        assertEquals(1.833333f, pose["head"].y, 1e-4f)
        assertEquals(-11.576389f, pose["head"].z, 1e-4f)
        assertEquals(1.196641f, pose["body"].pitch, 1e-4f)
        assertEquals(9.680556f, pose["body"].y, 1e-4f)

        val baby = PetMeshes.babyPolarBear()
        assertEquals(17.5f, baby.find("body")!!.pivot.y, 1e-4f)
        assertEquals(18.625f, baby.find("head")!!.pivot.y, 1e-4f)
        assertEquals(4.5f, baby.find("right_hind_leg")!!.pivot.z, 1e-4f)
    }
}
