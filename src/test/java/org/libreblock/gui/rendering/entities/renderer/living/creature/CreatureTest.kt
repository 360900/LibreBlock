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

package org.libreblock.gui.rendering.entities.renderer.living.creature

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Spec test vectors for bat, bee, allay, parrot, squid, glow squid, dolphin, turtle, tadpole, frog and axolotl (behaviors 109 to 121, 139, 143 and 152). */
class CreatureTest {
    private val pi = PI.toFloat()
    private val deg = (PI / 180.0).toFloat()

    private fun started(age: Int = 0) = AnimationState().apply { start(age) }

    private fun KeyframeAnimation.channel(part: String, target: KeyframeAnimation.Target = KeyframeAnimation.Target.ROTATION) = channels.first { it.part == part && it.target == target }

    @Test
    fun batMeshAndRestingHead() {
        val mesh = CreatureMeshes.bat()
        val tip = assertNotNull(mesh.find("right_wing_tip"))
        assertEquals(-2.0f, tip.pivot.x)
        assertNotNull(mesh.find("body")!!.children["feet"])
        assertNotNull(mesh.find("head")!!.children["left_ear"])

        val pose = ModelPose(mesh)
        CreatureAnimation.bat(pose, 30.0f, 0.0f, AnimationState(), AnimationState())
        assertEquals(0.0f, pose["head"].yaw)

        CreatureAnimation.bat(pose, 30.0f, 0.0f, AnimationState(), started())
        assertEquals(0.523599f, pose["head"].yaw, 1e-5f)
        assertEquals(pi, pose["head"].pitch, 1e-5f) // only the resting table's 180 degrees, no render pitch
        assertEquals(-120.0f * deg, pose["right_wing_tip"].yaw, 1e-5f)

        pose.reset()
        CreatureAnimation.bat(pose, 30.0f, 0.0f, started(), AnimationState())
        assertEquals(0.0f, pose["head"].yaw)
        assertEquals(40.0f * deg, pose["body"].pitch, 1e-5f)
        assertEquals(85.0f * deg, pose["right_wing"].yaw, 1e-5f)
    }

    @Test
    fun adultBeeInTheAir() {
        val pose = ModelPose(CreatureMeshes.bee())
        CreatureAnimation.bee(pose, false, 0.0f, false, false, false, 0.0f)
        assertEquals(0.0f, pose["right_wing"].yaw)
        assertEquals(0.471239f, pose["right_wing"].roll, 1e-5f)
        assertEquals(0.0f, pose["left_wing"].yaw)
        assertEquals(-0.471239f, pose["left_wing"].roll, 1e-5f)
        assertEquals(0.178540f, pose["bone"].pitch, 1e-5f)
        assertEquals(18.1f, pose["bone"].y, 1e-5f)
        assertEquals(0.0785398f, pose["front_legs"].pitch, 1e-5f)
        assertEquals(0.785398f, pose["middle_legs"].pitch, 1e-5f)
        assertEquals(0.628319f, pose["back_legs"].pitch, 1e-5f)
        assertEquals(0.0942478f, pose["left_antenna"].pitch, 1e-5f)
        assertEquals(0.0942478f, pose["right_antenna"].pitch, 1e-5f)
        assertTrue(pose["stinger"].visible)
    }

    @Test
    fun beeRollAmount() {
        val pose = ModelPose(CreatureMeshes.bee())
        CreatureAnimation.bee(pose, false, 0.0f, false, false, false, 0.5f)
        assertEquals(1.635066f, pose["bone"].pitch, 1e-5f)
        pose.reset()
        CreatureAnimation.bee(pose, false, 0.0f, false, false, true, 1.0f)
        assertEquals(3.0915928f, pose["bone"].pitch, 1e-5f)
        assertFalse(pose["stinger"].visible)
    }

    @Test
    fun babyBeeInTheAir() {
        val mesh = CreatureMeshes.babyBee()
        assertEquals(2, mesh.find("bone")!!.cubes.size)
        val pose = ModelPose(mesh)
        CreatureAnimation.bee(pose, true, 0.0f, false, false, false, 0.0f)
        assertEquals(0.2182f, pose["right_wing"].pitch, 1e-5f)
        assertEquals(0.2182f, pose["left_wing"].pitch, 1e-5f)
        assertEquals(0.0f, pose["right_wing"].yaw)
        assertEquals(0.0f, pose["left_wing"].yaw)
        assertEquals(0.471239f, pose["right_wing"].roll, 1e-5f)
        assertEquals(-0.471239f, pose["left_wing"].roll, 1e-5f)
        assertEquals(18.7667f, pose["bone"].y, 1e-4f)
        assertFalse("left_antenna" in pose)
    }

    @Test
    fun angryAdultBeeInTheAir() {
        val pose = ModelPose(CreatureMeshes.bee())
        CreatureAnimation.bee(pose, false, 0.0f, false, true, false, 0.0f)
        assertEquals(0.0f, pose["bone"].pitch)
        assertEquals(19.0f, pose["bone"].y)
        assertEquals(0.785398f, pose["front_legs"].pitch, 1e-5f)
        assertEquals(0.785398f, pose["middle_legs"].pitch, 1e-5f)
        assertEquals(0.785398f, pose["back_legs"].pitch, 1e-5f)
        assertEquals(0.471239f, pose["right_wing"].roll, 1e-5f)
        assertEquals(-0.471239f, pose["left_wing"].roll, 1e-5f)
    }

    @Test
    fun allayIdleAndFlyingHolding() {
        val pose = ModelPose(CreatureMeshes.allay())
        CreatureAnimation.allay(pose, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, false, false, 0.0f, 0.0f)
        assertEquals(23.75f, pose["allay_root"].y, 1e-5f)
        assertEquals(0.436332f, pose["right_wing"].pitch, 1e-5f)
        assertEquals(0.436332f, pose["left_wing"].pitch, 1e-5f)
        assertEquals(-0.314159f, pose["right_wing"].yaw, 1e-5f)
        assertEquals(0.314159f, pose["left_wing"].yaw, 1e-5f)
        assertEquals(0.0f, pose["right_arm"].pitch, 1e-6f)
        assertEquals(0.0f, pose["left_arm"].pitch, 1e-6f)
        assertEquals(0.436332f, pose["right_arm"].roll, 1e-5f)
        assertEquals(-0.436332f, pose["left_arm"].roll, 1e-5f)

        pose.reset()
        CreatureAnimation.allay(pose, 0.0f, 0.0f, 0.3f, 0.0f, 0.0f, false, false, 0.0f, 1.0f)
        assertEquals(23.5f, pose["allay_root"].y, 1e-5f)
        assertEquals(pi / 4.0f, pose["body"].pitch, 1e-5f)
        assertEquals(-1.134464f, pose["right_arm"].pitch, 1e-5f)
        assertEquals(-1.134464f, pose["left_arm"].pitch, 1e-5f)
        assertEquals(0.279253f, pose["right_arm"].yaw, 1e-5f)
        assertEquals(-0.279253f, pose["left_arm"].yaw, 1e-5f)
        assertEquals(0.436332f, pose["right_arm"].roll, 1e-5f)
        assertEquals(-0.436332f, pose["left_arm"].roll, 1e-5f)
    }

    @Test
    fun parrotMeshAndPoses() {
        val mesh = CreatureMeshes.parrot()
        assertEquals(-pi, mesh.find("right_wing")!!.rotation.y, 1e-6f)
        assertNotNull(mesh.find("head")!!.children["feather"])
        val pose = ModelPose(mesh)
        CreatureAnimation.parrot(pose, CreatureAnimation.ParrotPose.SITTING, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
        assertEquals(15.69f + 1.9f, pose["head"].y, 1e-4f)
        assertEquals(1.015f + pi / 6.0f, pose["tail"].pitch, 1e-5f)
        assertEquals(-0.0299f + pi / 2.0f, pose["left_leg"].pitch, 1e-5f)
    }

    @Test
    fun squidTentacles() {
        val adult = CreatureMeshes.squid(false)
        val t1 = adult.find("tentacle1")!!
        assertEquals(3.535534f, t1.pivot.x, 1e-5f)
        assertEquals(15.0f, t1.pivot.y)
        assertEquals(3.535534f, t1.pivot.z, 1e-5f)
        assertEquals(pi / 4.0f, t1.rotation.y, 1e-6f)
        val t4 = adult.find("tentacle4")!!
        assertEquals(-5.0f, t4.pivot.x, 1e-5f)
        assertEquals(15.0f, t4.pivot.y)
        assertEquals(0.0f, t4.pivot.z, 1e-5f)
        assertEquals(-pi / 2.0f, t4.rotation.y, 1e-6f)
        assertEquals(0.02f, adult.find("body")!!.cubes[0].inflate)

        val baby = CreatureMeshes.squid(true)
        val b2 = baby.find("tentacle2")!!
        assertEquals(0.0f, b2.pivot.x, 1e-5f)
        assertEquals(18.5f, b2.pivot.y)
        assertEquals(3.0f, b2.pivot.z, 1e-5f)
        val pose = ModelPose(baby)
        CreatureAnimation.squid(pose, 0.3f)
        assertEquals(0.3f, pose["tentacle7"].pitch)
    }

    @Test
    fun glowSquidLight() {
        assertEquals(15, CreatureAnimation.glowLevel(0))
        assertEquals(15, CreatureAnimation.glowBlockLight(0, 4))
        assertEquals(7, CreatureAnimation.glowLevel(5))
        assertEquals(10, CreatureAnimation.glowBlockLight(5, 10))
        assertEquals(7, CreatureAnimation.glowBlockLight(5, 3))
        assertEquals(10, CreatureAnimation.glowLevel(3))
        assertEquals(10, CreatureAnimation.glowBlockLight(3, 0))
        assertEquals(0, CreatureAnimation.glowLevel(10))
        assertEquals(0, CreatureAnimation.glowLevel(25))
        assertEquals(6, CreatureAnimation.glowBlockLight(12, 6))
    }

    @Test
    fun dolphinMovingAndStill() {
        val pose = ModelPose(CreatureMeshes.dolphin())
        CreatureAnimation.dolphin(pose, 0.0f, 10.0f, 0.0f, true)
        assertEquals(0.074533f, pose["body"].pitch, 1e-5f)
        assertEquals(-0.1f, pose["tail"].pitch, 1e-6f)
        assertEquals(-0.2f, pose["tail_fin"].pitch, 1e-6f)
        assertEquals(0.0f, pose["head"].pitch)

        pose.reset()
        CreatureAnimation.dolphin(pose, 0.0f, 10.0f, 0.0f, false)
        assertEquals(0.174533f, pose["body"].pitch, 1e-5f)
        assertEquals(-0.104720f, pose["tail"].pitch, 1e-5f)
        assertEquals(0.0f, pose["tail_fin"].pitch)

        val baby = ModelPose(CreatureMeshes.babyDolphin())
        CreatureAnimation.dolphin(baby, 0.0f, 10.0f, 0.0f, false)
        assertEquals(0.0f, baby["tail"].pitch)

        assertTrue(DolphinRenderer.isMoving(0.001, 0.0))
        assertFalse(DolphinRenderer.isMoving(0.0001, 0.0))
    }

    @Test
    fun turtleLegsOnLandAndInWater() {
        val pose = ModelPose(CreatureMeshes.turtle())
        CreatureAnimation.turtle(pose, 0.0f, 0.0f, 0.0f, 0.5f, true, false, false)
        assertEquals(-4.0f, pose["right_front_leg"].yaw, 1e-5f)
        assertEquals(4.0f, pose["left_front_leg"].yaw, 1e-5f)
        assertEquals(-1.5f, pose["right_hind_leg"].yaw, 1e-5f)
        assertEquals(1.5f, pose["left_hind_leg"].yaw, 1e-5f)
        assertEquals(0.7f, pose["right_hind_leg"].pitch, 1e-5f)
        assertEquals(-0.7f, pose["left_hind_leg"].pitch, 1e-5f)
        assertEquals(-0.7f, pose["right_front_leg"].pitch, 1e-5f)
        assertEquals(0.7f, pose["left_front_leg"].pitch, 1e-5f)
        assertFalse(pose["egg_belly"].visible)

        pose.reset()
        CreatureAnimation.turtle(pose, 0.0f, 0.0f, 0.1f, 0.5f, true, true, false)
        assertEquals(3.3291747f, pose["right_front_leg"].yaw, 1e-5f)
        assertEquals(-3.3291747f, pose["left_front_leg"].yaw, 1e-5f)
        assertEquals(-1.3163738f, pose["right_hind_leg"].yaw, 1e-5f)
        assertEquals(1.3163738f, pose["left_hind_leg"].yaw, 1e-5f)

        pose.reset()
        CreatureAnimation.turtle(pose, 0.0f, 0.0f, 0.0f, 0.5f, false, false, false)
        assertEquals(0.25f, pose["right_hind_leg"].pitch, 1e-5f)
        assertEquals(-0.25f, pose["left_hind_leg"].pitch, 1e-5f)
        assertEquals(-0.25f, pose["right_front_leg"].roll, 1e-5f)
        assertEquals(0.25f, pose["left_front_leg"].roll, 1e-5f)
        assertEquals(-0.7f, pose["right_front_leg"].pitch, 1e-5f)
        assertEquals(0.7f, pose["left_front_leg"].pitch, 1e-5f)
    }

    @Test
    fun turtleEggAndBabyShadow() {
        val pose = ModelPose(CreatureMeshes.turtle())
        CreatureAnimation.turtle(pose, 0.0f, 0.0f, 0.0f, 0.0f, true, false, true)
        assertTrue(pose["egg_belly"].visible)
        assertEquals(-1.0f, pose["root"].y)

        val baby = ModelPose(CreatureMeshes.babyTurtle())
        CreatureAnimation.turtle(baby, 0.0f, 0.0f, 0.0f, 0.0f, true, false, null)
        assertEquals(0.0f, baby["root"].y)
        assertEquals(0.7f * 0.5f * 0.83f, TurtleRenderer.shadowRadius(1.0f, 0.5f, true), 1e-6f)
        assertEquals(0.7f, TurtleRenderer.shadowRadius(1.0f, 1.0f, false), 1e-6f)
    }

    @Test
    fun tadpoleTail() {
        val pose = ModelPose(CreatureMeshes.tadpole())
        CreatureAnimation.tadpole(pose, 5.0f, true)
        assertEquals(-0.25f * kotlin.math.sin(1.5f), pose["tail"].yaw, 1e-6f)
        CreatureAnimation.tadpole(pose, 5.0f, false)
        assertEquals(-1.5f * 0.25f * kotlin.math.sin(1.5f), pose["tail"].yaw, 1e-6f)
    }

    @Test
    fun frogMeshAndAnimations() {
        val mesh = CreatureMeshes.frog()
        assertEquals(24.0f, mesh.find("frog_root")!!.pivot.y)
        assertEquals(-0.1f, mesh.find("croaking_body")!!.cubes[0].inflate)
        assertNotNull(mesh.find("head")!!.children["eyes"]!!.children["left_eye"])
        val pose = ModelPose(mesh)
        val states = CreatureAnimation.FrogStates(AnimationState(), AnimationState(), AnimationState(), AnimationState())
        CreatureAnimation.frog(pose, states, 0.0f, 0.0f, 0.0f, false)
        assertFalse(pose["croaking_body"].visible)

        pose.reset()
        states.croak.start(0)
        CreatureAnimation.frog(pose, states, 12.0f, 0.0f, 0.0f, false)
        assertTrue(pose["croaking_body"].visible)
        assertEquals(1.3f, pose["croaking_body"].sx, 1e-5f)

        pose.reset()
        states.croak.stop()
        CreatureAnimation.frog(pose, states, 0.0f, 0.0f, 1.0f, false)
        assertEquals(5.0f * deg, pose["body"].yaw, 1e-5f)
        assertEquals(0.0f, pose["right_arm"].pitch, 1e-6f)
    }

    @Test
    fun babyAxolotlSwimmingAtOneSecond() {
        val swim = CreatureAnimation.BABY_AXOLOTL_SWIM
        // The vector samples the table at 1.0 s itself; the looping wrap of 1.0 % 1.0 would give time 0 (tail yaw 15).
        assertEquals(8.0f, swim.channel("body").sample(1.0f)[0], 1e-5f)
        val leg = swim.channel("right_front_leg").sample(1.0f)
        assertEquals(310.0f, leg[0], 1e-5f)
        assertEquals(70.0f, leg[1], 1e-5f)
        assertEquals(400.0f, leg[2], 1e-5f)
        assertEquals(13.36f, swim.channel("tail").sample(1.0f)[1], 1e-5f)
    }

    @Test
    fun babyAxolotlIdleOnFloor() {
        val pose = ModelPose(CreatureMeshes.babyAxolotl())
        CreatureAnimation.BABY_AXOLOTL_IDLE_FLOOR.apply(pose, 1.32f)
        assertEquals(-6.45f * deg, pose["head"].pitch, 1e-5f)
        assertEquals(-1.45f * deg, pose["head"].yaw, 1e-5f)
        assertEquals(-6.5f * deg, pose["head"].roll, 1e-5f)
        assertEquals(-59.0f * deg, pose["right_gills"].yaw, 1e-5f)
        // Catmull-Rom between the equal 1.28 s and 1.64 s keyframes overshoots slightly (≈45.87 degrees).
        assertEquals(45.5f * deg, pose["left_gills"].yaw, 0.5f * deg)

        val states = CreatureAnimation.AxolotlStates(AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState())
        states.idleFloor.start(0)
        val driven = ModelPose(CreatureMeshes.babyAxolotl())
        CreatureAnimation.babyAxolotl(driven, states, 28.0f, 0.0f, 0.0f)
        assertEquals(-25.0f * deg, driven["tail"].yaw, 1e-5f)
    }

    /** Walking under water on the ground runs none of the drawn animations. */
    @Test
    fun babyAxolotlWalkingUnderWater() {
        val states = CreatureAnimation.AxolotlStates(AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState())
        val pose = ModelPose(CreatureMeshes.babyAxolotl())
        val rest = ModelPose(CreatureMeshes.babyAxolotl())
        CreatureAnimation.babyAxolotl(pose, states, 28.0f, 3.0f, 1.0f)
        for (part in listOf("body", "head", "tail", "left_gills", "right_gills", "left_hind_leg", "right_hind_leg", "left_front_leg", "right_front_leg")) {
            pose.assert(part, rest[part].pitch, rest[part].yaw, rest[part].roll, 0.0f)
            assertEquals(rest[part].y, pose[part].y, part)
        }
    }

    @Test
    fun axolotlMeshes() {
        val adult = CreatureMeshes.axolotl()
        val body = adult.find("body")!!
        val fin = body.cubes[1]
        assertEquals(Vec3f(0.0f, 19.5f, 5.0f), body.pivot)
        assertEquals(Vec3f.EMPTY, body.rotation)
        assertEquals(Vec2i(2, 17), fin.textureOffset)
        assertEquals(Vec3f(0.0f, 16.5f, -3.0f), body.pivot + fin.from)
        assertEquals(Vec3f(0.0f, 21.5f, 6.0f), body.pivot + fin.from + fin.size)
        assertEquals(0.0f, fin.inflate)
        assertEquals(-4.0f, adult.find("left_gills")!!.pivot.x)
        assertEquals(0.001f, adult.find("head")!!.cubes[0].inflate)
        assertEquals(0.0f, adult.find("tail")!!.cubes[0].inflate)
        val baby = CreatureMeshes.babyAxolotl()
        val hind = baby.find("right_hind_leg")!!
        assertEquals(1.5708f, hind.rotation.y)
        assertEquals(1, hind.children["right_hind_leg_plane"]!!.cubes.size)

        val pose = ModelPose(adult)
        CreatureAnimation.axolotl(pose, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
        assertEquals(1.4137167f, pose["right_hind_leg"].pitch, 1e-6f)
        assertEquals(-1.0995574f, pose["right_hind_leg"].yaw, 1e-6f)
        assertEquals(-0.15f, pose["body"].pitch, 1e-6f)
        assertEquals(0.35f, pose["body"].roll, 1e-6f)
    }

    @Test
    fun axolotlBlends() {
        fun pose(playingDead: Float = 0.0f, inWater: Float = 0.0f, onGround: Float = 0.0f, moving: Float = 0.0f, headYaw: Float = 0.0f, headPitch: Float = 0.0f, age: Float = 0.0f) =
            ModelPose(CreatureMeshes.axolotl()).also { CreatureAnimation.axolotl(it, playingDead, inWater, onGround, moving, headYaw, headPitch, age) }

        val swim = pose(inWater = 1.0f, moving = 1.0f)["body"]
        assertEquals(19.05f, swim.y, 1e-5f)
        assertEquals(0.0f, swim.pitch, 1e-6f)
        val hover = pose(inWater = 1.0f)["body"]
        assertEquals(19.5f, hover.y, 1e-5f)
        assertEquals(-0.075f, hover.pitch, 1e-6f)
        val up = pose(inWater = 1.0f, age = pi / 0.15f)["body"]
        assertEquals(19.35f, up.y, 1e-5f)
        assertEquals(-0.15f, up.pitch, 1e-5f)

        val mixed = pose(inWater = 0.75f, moving = 0.5f, headPitch = 30.0f)["body"]
        assertEquals(30.0f * deg * 0.5f - 0.075f * 0.5f, mixed.pitch, 1e-6f)
        assertEquals(19.5f - 0.45f * 0.5f, mixed.y, 1e-5f)

        val crawl = pose(onGround = 1.0f, moving = 1.0f, headYaw = 1.0f, headPitch = 30.0f)
        assertEquals(0.0f, crawl["body"].pitch, 1e-6f)
        assertEquals(0.09f, crawl["head"].yaw, 1e-6f)
        assertEquals(deg, crawl["body"].yaw, 1e-6f)
        assertEquals(1.4137167f * 0.25f, pose(playingDead = 0.25f)["left_hind_leg"].pitch, 1e-6f)

        val belowThreshold = pose(playingDead = 0.00001f, inWater = 0.00001f, moving = 0.5f, headYaw = 30.0f, headPitch = 30.0f)["body"]
        assertEquals(19.5f, belowThreshold.y)
        assertEquals(0.0f, belowThreshold.pitch)
        assertEquals(0.0f, belowThreshold.roll)
        assertEquals(30.0f * deg, belowThreshold.yaw, 1e-6f)
    }

    private fun axolotl(playingDead: Float = 0.0f, inWater: Float = 0.0f, onGround: Float = 0.0f, moving: Float = 0.0f, age: Float = 0.0f) =
        ModelPose(CreatureMeshes.axolotl()).also { CreatureAnimation.axolotl(it, playingDead, inWater, onGround, moving, 0.0f, 0.0f, age) }

    private fun ModelPose.assert(part: String, pitch: Float, yaw: Float, roll: Float, delta: Float = 1e-5f) {
        assertEquals(pitch, this[part].pitch, delta, "$part pitch")
        assertEquals(yaw, this[part].yaw, delta, "$part yaw")
        assertEquals(roll, this[part].roll, delta, "$part roll")
    }

    @Test
    fun axolotlSwim() {
        val pose = axolotl(inWater = 1.0f, moving = 1.0f)
        pose.assert("left_hind_leg", 1.8849558f, 0.0f, 1.5707964f)
        pose.assert("right_hind_leg", 1.8849558f, 0.0f, -1.5707964f)
        pose.assert("left_front_leg", 1.8849558f, -0.3f, 1.5707964f)
        pose.assert("right_front_leg", 1.8849558f, 0.3f, -1.5707964f)
        pose.assert("tail", 0.0f, 0.3f, 0.0f)
        pose.assert("top_gills", -0.8f, 0.0f, 0.0f)
        pose.assert("left_gills", 0.0f, 0.9f, 0.0f)
        pose.assert("right_gills", 0.0f, -0.9f, 0.0f)
        pose.assert("head", 0.0f, 0.0f, 0.0f)

        val later = axolotl(inWater = 1.0f, moving = 1.0f, age = 10.0f)
        assertEquals(-0.0205f, later["body"].pitch, 1e-4f)
        assertEquals(19.9444f, later["body"].y, 1e-4f)
        later.assert("head", 0.0369f, 0.0f, 0.0f, 1e-4f)
        later.assert("top_gills", -0.7211f, 0.0f, 0.0f, 1e-4f)
        later.assert("left_gills", 0.0f, 0.8527f, 0.0f, 1e-4f)
        later.assert("tail", 0.0f, -0.2956f, 0.0f, 1e-4f)
        assertEquals(0.0631f, later["left_hind_leg"].yaw, 1e-4f)
        assertEquals(0.0975f, later["left_front_leg"].yaw, 1e-4f)
    }

    @Test
    fun axolotlHover() {
        val pose = axolotl(inWater = 1.0f)
        pose.assert("head", 0.075f, 0.0f, 0.0f)
        pose.assert("top_gills", 0.2f, 0.0f, 0.0f)
        pose.assert("left_gills", 0.0f, -0.49f, 0.0f)
        pose.assert("tail", 0.0f, 0.5f, 0.0f)
        pose.assert("left_hind_leg", 2.2461945f, 0.4712389f, 1.7278761f)
        pose.assert("right_hind_leg", 2.2461945f, -0.4712389f, -1.7278761f)
        pose.assert("left_front_leg", 0.5853982f, 2.042035f, 0.0f)
    }

    @Test
    fun axolotlCrawl() {
        val pose = axolotl(onGround = 1.0f, moving = 1.0f)
        pose.assert("head", 0.0f, 0.09f, 0.0f)
        pose.assert("tail", 0.0f, 0.09f, 0.0f)
        pose.assert("top_gills", 0.52f, 0.0f, 0.0f)
        pose.assert("left_gills", 0.0f, -0.52f, 0.0f)
        pose.assert("right_gills", 0.0f, 0.52f, 0.0f)
        pose.assert("left_hind_leg", 0.9424779f, 1.7f, -0.1f)
        pose.assert("right_hind_leg", 0.9424779f, -0.8f, 0.0f)
        pose.assert("left_front_leg", 1.0995574f, 0.8707963f, 0.0f)
        pose.assert("right_front_leg", 1.0995574f, -2.2707963f, 0.0f)
    }

    @Test
    fun axolotlLyingStill() {
        val pose = axolotl(onGround = 1.0f)
        pose.assert("head", 0.0f, 0.0f, -0.2f)
        pose.assert("tail", 0.0f, -0.1f, 0.0f)
        pose.assert("top_gills", 0.65f, 0.0f, 0.0f)
        pose.assert("left_gills", 0.0f, -0.65f, 0.0f)
        pose.assert("right_gills", 0.0f, 0.65f, 0.0f)
        pose.assert("left_hind_leg", 1.1f, 1.0f, 0.0f)
        pose.assert("right_hind_leg", 1.1f, -1.0f, 0.0f)
        pose.assert("left_front_leg", 0.8f, 2.3f, -0.5f)
        pose.assert("right_front_leg", 0.8f, -2.3f, 0.5f)
    }

    @Test
    fun axolotlPlayingDead() {
        val pose = axolotl(playingDead = 1.0f)
        pose.assert("left_hind_leg", 1.4137167f, 1.0995574f, 0.7853982f)
        pose.assert("right_hind_leg", 1.4137167f, -1.0995574f, -0.7853982f)
        pose.assert("left_front_leg", 0.7853982f, 2.042035f, 0.0f)
        for (part in listOf("head", "tail", "top_gills", "left_gills", "right_gills")) pose.assert(part, 0.0f, 0.0f, 0.0f)
    }

    @Test
    fun axolotlMixedStates() {
        val water = axolotl(inWater = 1.0f, moving = 0.5f)
        assertEquals(-0.0375f, water["body"].pitch, 1e-5f)
        water.assert("tail", 0.0f, 0.4f, 0.0f)
        water.assert("top_gills", -0.3f, 0.0f, 0.0f)
        water.assert("left_gills", 0.0f, 0.205f, 0.0f)
        assertEquals(2.0655752f, water["left_hind_leg"].pitch, 1e-5f)

        val ground = axolotl(onGround = 1.0f, moving = 0.5f)
        assertEquals(1.0212390f, ground["left_hind_leg"].pitch, 1e-5f)
        assertEquals(0.9818584f, ground["right_hind_leg"].pitch, 1e-5f)
    }
}
