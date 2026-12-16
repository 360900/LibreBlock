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

import org.libreblock.data.entities.entities.animation.AnimationState as TrackerState
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.QuadrupedAnimation
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Model animations of the creature families (behaviors 109 to 111, 114 to 117, 120, 121, 143 and 152). */
object CreatureAnimation {
    private const val PI_F = PI.toFloat()
    private const val QUARTER_PI = PI_F / 4.0f
    const val ROLL_TARGET = 3.0915928f

    val BAT_RESTING = KeyframeAnimation.parse(0.5f, true, CreatureAnimations.BAT_RESTING)
    val BAT_FLYING = KeyframeAnimation.parse(0.5f, true, CreatureAnimations.BAT_FLYING)

    val FROG_CROAK = KeyframeAnimation.parse(3.0f, false, CreatureAnimations.FROG_CROAK)
    val FROG_WALK = KeyframeAnimation.parse(1.25f, true, CreatureAnimations.FROG_WALK)
    val FROG_JUMP = KeyframeAnimation.parse(0.5f, false, CreatureAnimations.FROG_JUMP)
    val FROG_TONGUE = KeyframeAnimation.parse(0.5f, false, CreatureAnimations.FROG_TONGUE)
    val FROG_SWIM = KeyframeAnimation.parse(1.04167f, true, CreatureAnimations.FROG_SWIM)
    val FROG_IDLE_WATER = KeyframeAnimation.parse(3.0f, true, CreatureAnimations.FROG_IDLE_WATER)

    val BABY_AXOLOTL_IDLE_FLOOR = KeyframeAnimation.parse(2.88f, true, CreatureAnimations.BABY_AXOLOTL_IDLE_FLOOR)
    val BABY_AXOLOTL_IDLE_FLOOR_WATER = KeyframeAnimation.parse(5.12f, true, CreatureAnimations.BABY_AXOLOTL_IDLE_FLOOR_WATER)
    val BABY_AXOLOTL_IDLE_WATER = KeyframeAnimation.parse(5.2f, true, CreatureAnimations.BABY_AXOLOTL_IDLE_WATER)
    val BABY_AXOLOTL_SWIM = KeyframeAnimation.parse(1.0f, true, CreatureAnimations.BABY_AXOLOTL_SWIM)
    val BABY_AXOLOTL_DASH = KeyframeAnimation.parse(1.04f, true, CreatureAnimations.BABY_AXOLOTL_DASH)
    val BABY_AXOLOTL_WALK_FLOOR = KeyframeAnimation.parse(2.72f, true, CreatureAnimations.BABY_AXOLOTL_WALK_FLOOR)
    val BABY_AXOLOTL_WALK_WATER = KeyframeAnimation.parse(2.04f, true, CreatureAnimations.BABY_AXOLOTL_WALK_WATER)
    val BABY_AXOLOTL_PLAY_DEAD = KeyframeAnimation.parse(0.04f, false, CreatureAnimations.BABY_AXOLOTL_PLAY_DEAD)

    /** Behavior 109: head yaw only while resting, then the flying and resting tables. */
    fun bat(pose: ModelPose, headYaw: Float, age: Float, flying: TrackerState, resting: TrackerState) {
        if (resting.started) {
            pose["head"].yaw = rad(headYaw)
        }
        BAT_FLYING.apply(pose, flying, age)
        BAT_RESTING.apply(pose, resting, age)
    }

    /** Behavior 110, adult and baby alike. [roll] is the bee's roll amount. */
    fun bee(pose: ModelPose, baby: Boolean, age: Float, onGround: Boolean, angry: Boolean, stung: Boolean, roll: Float) {
        pose["stinger"].visible = !stung
        val bone = pose["bone"]
        val front = pose["front_legs"]
        val middle = pose["middle_legs"]
        val back = pose["back_legs"]
        if (!onGround) {
            val right = pose["right_wing"]
            val left = pose["left_wing"]
            right.yaw = 0.0f
            right.roll = cos(rad(age * 120.32113f)) * PI_F * 0.15f
            left.pitch = right.pitch
            left.yaw = right.yaw
            left.roll = -right.roll
            front.pitch = QUARTER_PI
            middle.pitch = QUARTER_PI
            back.pitch = QUARTER_PI
        }
        if (!angry && !onGround) {
            val c = cos(age * 0.18f)
            bone.pitch = 0.1f + c * PI_F * 0.025f
            bone.y -= c * 0.9f
            front.pitch = -c * PI_F * 0.1f + PI_F / 8.0f
            back.pitch = -c * PI_F * 0.05f + QUARTER_PI
            if (!baby) {
                pose["left_antenna"].pitch = c * PI_F * 0.03f
                pose["right_antenna"].pitch = c * PI_F * 0.03f
            }
        }
        if (roll > 0.0f) bone.pitch = EntityRenderLogic.rotlerp(roll, bone.pitch, ROLL_TARGET)
    }

    /** Behavior 111: allay with walk speed [w], walk position [p], spin progress [spin] and holding progress [holding]. */
    fun allay(pose: ModelPose, headYaw: Float, headPitch: Float, w: Float, p: Float, age: Float, dancing: Boolean, spinning: Boolean, spin: Float, holding: Float) {
        val root = pose["allay_root"]
        val head = pose["head"]
        val flap = cos(rad(age * 20.0f) + p) * PI_F * 0.15f + w
        val flying = min(w / 0.3f, 1.0f)
        val idle = 1.0f - flying
        val phase = rad(age * 9.0f)
        if (dancing) {
            val c = cos(rad(age * 8.0f) + w)
            if (spinning) root.yaw = 4.0f * PI_F * spin
            root.roll = c * rad(16.0f) * (1.0f - spin)
            head.yaw = c * rad(30.0f) * (1.0f - spin)
            head.roll = c * rad(14.0f) * (1.0f - spin)
        } else {
            head.pitch = rad(headPitch)
            head.yaw = rad(headYaw)
        }
        val right = pose["right_wing"]
        val left = pose["left_wing"]
        right.pitch = 0.43633232f * idle
        left.pitch = 0.43633232f * idle
        right.yaw = -QUARTER_PI + flap
        left.yaw = QUARTER_PI - flap
        pose["body"].pitch = flying * QUARTER_PI
        val armPitch = holding * (-PI_F / 3.0f + flying * (-1.134464f + PI_F / 3.0f))
        val rightArm = pose["right_arm"]
        val leftArm = pose["left_arm"]
        rightArm.pitch = armPitch
        leftArm.pitch = armPitch
        root.y = 23.5f + cos(phase) * 0.25f * idle
        val b = idle * (1.0f - holding)
        val r = 0.43633232f - cos(phase + 3.0f * PI_F / 2.0f) * PI_F * 0.075f * b
        rightArm.roll = r
        leftArm.roll = -r
        rightArm.yaw = 0.27925268f * holding
        leftArm.yaw = -0.27925268f * holding
    }

    enum class ParrotPose { PARTY, SITTING, FLYING, STANDING, ON_SHOULDER }

    /** Behavior 114, read literally: the spec summarizes the parrot poses without full formulas. */
    fun parrot(pose: ModelPose, state: ParrotPose, headYaw: Float, headPitch: Float, p: Float, v: Float, age: Float, flap: Float) {
        val head = pose["head"]
        val body = pose["body"]
        val tail = pose["tail"]
        val leftWing = pose["left_wing"]
        val rightWing = pose["right_wing"]
        val leftLeg = pose["left_leg"]
        val rightLeg = pose["right_leg"]
        if (state != ParrotPose.PARTY) {
            head.pitch = rad(headPitch)
            head.yaw = rad(headYaw)
        }
        when (state) {
            ParrotPose.STANDING -> {
                leftLeg.pitch += cos(p * QuadrupedAnimation.RATE) * 1.4f * v
                rightLeg.pitch += cos(p * QuadrupedAnimation.RATE + PI_F) * 1.4f * v
            }

            ParrotPose.FLYING, ParrotPose.ON_SHOULDER -> {
                val bob = flap * 0.3f
                for (part in arrayOf(head, body, tail, leftWing, rightWing, leftLeg, rightLeg)) part.y += bob
                tail.pitch += cos(p * QuadrupedAnimation.RATE) * 0.3f * v
                leftWing.roll = -0.0873f - flap
                rightWing.roll = 0.0873f + flap
            }

            ParrotPose.SITTING -> {
                for (part in arrayOf(head, body, tail, leftWing, rightWing, leftLeg, rightLeg)) part.y += 1.9f
                tail.pitch += PI_F / 6.0f
                leftLeg.pitch += PI_F / 2.0f
                rightLeg.pitch += PI_F / 2.0f
            }

            ParrotPose.PARTY -> {
                val c = cos(age)
                val s = sin(age)
                head.x += c
                head.y += s
                body.x += c
                body.y += s
                head.roll = s * 0.4f
                leftWing.roll = -0.0873f - flap
                rightWing.roll = 0.0873f + flap
                leftLeg.roll = -PI_F / 9.0f
                rightLeg.roll = PI_F / 9.0f
            }
        }
    }

    /** Behavior 115: the glow level of a glow squid with [dark] dark ticks remaining. */
    fun glowLevel(dark: Int): Int {
        val f = 1.0f - dark / 10.0f
        return (if (f < 0.0f) 0.0f else if (f > 1.0f) 15.0f else 15.0f * f).toInt()
    }

    /** Behavior 115: the glow squid block light from its glow level and the normal block light. */
    fun glowBlockLight(dark: Int, normal: Int): Int {
        val glow = glowLevel(dark)
        return if (glow == 15) 15 else max(glow, normal)
    }

    /** Behavior 115: every tentacle pitch is the interpolated tentacle angle. */
    fun squid(pose: ModelPose, tentacleAngle: Float) {
        for (i in 0 until CreatureMeshes.TENTACLES) pose["tentacle$i"].pitch = tentacleAngle
    }

    /** Behavior 116, adult and baby alike. */
    fun dolphin(pose: ModelPose, headYaw: Float, headPitch: Float, age: Float, moving: Boolean) {
        val body = pose["body"]
        body.pitch = rad(headPitch)
        body.yaw = rad(headYaw)
        if (!moving) return
        val c = cos(age * 0.3f)
        body.pitch += -0.05f - 0.05f * c
        pose["tail"].pitch = -0.1f * c
        pose["tail_fin"].pitch = -0.2f * c
    }

    /** Behavior 117, adult and baby alike; [egg] only for the adult. */
    fun turtle(pose: ModelPose, headYaw: Float, headPitch: Float, p: Float, v: Float, onLand: Boolean, laying: Boolean, egg: Boolean?) {
        QuadrupedAnimation.animate(pose, headYaw, headPitch, p, v)
        if (onLand) {
            val k = if (laying) 4.0f else 1.0f
            val m = if (laying) 2.0f else 1.0f
            val q = 5.0f * p
            val front = cos(k * q) * 8.0f * v * m
            val hind = cos(q) * 3.0f * v
            pose["right_front_leg"].yaw = -front
            pose["left_front_leg"].yaw = front
            pose["right_hind_leg"].yaw = -hind
            pose["left_hind_leg"].yaw = hind
        } else {
            val w = cos(p * QuadrupedAnimation.RATE * 0.6f) * 0.5f * v
            pose["right_hind_leg"].pitch = w
            pose["left_hind_leg"].pitch = -w
            pose["right_front_leg"].roll = -w
            pose["left_front_leg"].roll = w
        }
        if (egg == null) return
        pose["egg_belly"].visible = egg
        if (egg) pose["root"].y -= 1.0f
    }

    /** Behavior 143: tail yaw from the age, amplitude 1 in water and 1.5 otherwise. */
    fun tadpole(pose: ModelPose, age: Float, inWater: Boolean) {
        val amplitude = if (inWater) 1.0f else 1.5f
        pose["tail"].yaw = -amplitude * 0.25f * sin(0.3f * age)
    }

    /** The state-driven animations of a frog, referencing the entity's trackers. */
    class FrogStates(
        val jump: TrackerState,
        val croak: TrackerState,
        val tongue: TrackerState,
        val idleWater: TrackerState,
    )

    /** Behavior 121: jump, croak and tongue by state; swim (in water, maximum 1) or walk (maximum 1.5), scale factor 2.5; idle water by state. */
    fun frog(pose: ModelPose, states: FrogStates, age: Float, p: Float, v: Float, inWater: Boolean) {
        FROG_JUMP.apply(pose, states.jump, age)
        FROG_CROAK.apply(pose, states.croak, age)
        FROG_TONGUE.apply(pose, states.tongue, age)
        if (inWater) FROG_SWIM.walk(pose, p, v, 1.0f, 2.5f) else FROG_WALK.walk(pose, p, v, 1.5f, 2.5f)
        FROG_IDLE_WATER.apply(pose, states.idleWater, age)
        pose["croaking_body"].visible = states.croak.started
    }

    /** The state-driven animations of a baby axolotl, referencing the entity's trackers. */
    class AxolotlStates(
        val walk: TrackerState,
        val swim: TrackerState,
        val idleFloor: TrackerState,
        val idleWater: TrackerState,
        val idleFloorWater: TrackerState,
        val playDead: TrackerState,
        val walkUnderwater: TrackerState,
    )

    /** The baby axolotl; the walk state drives the floor walk on land and the underwater walk state drives underwater. */
    fun babyAxolotl(pose: ModelPose, states: AxolotlStates, age: Float, p: Float, v: Float, inWater: Boolean) {
        if (states.walk.started && !inWater) BABY_AXOLOTL_WALK_FLOOR.walk(pose, p, v, 15.0f, 30.0f)
        BABY_AXOLOTL_SWIM.apply(pose, states.swim, age)
        BABY_AXOLOTL_WALK_WATER.apply(pose, states.walkUnderwater, age)
        BABY_AXOLOTL_IDLE_FLOOR.apply(pose, states.idleFloor, age)
        BABY_AXOLOTL_IDLE_WATER.apply(pose, states.idleWater, age)
        BABY_AXOLOTL_IDLE_FLOOR_WATER.apply(pose, states.idleFloorWater, age)
        BABY_AXOLOTL_PLAY_DEAD.apply(pose, states.playDead, age)
    }

    enum class AxolotlMode { PLAY_DEAD, SWIM, HOVER, CRAWL, LAY_STILL }

    /**
     * Behavior 120, adult: the spec only summarizes the blends, so each mode is applied at full weight with the stated values.
     * Right legs mirror the left (yaw and roll negated).
     */
    fun axolotl(pose: ModelPose, mode: AxolotlMode, headPitch: Float, age: Float) {
        val body = pose["body"]
        val leftHind = pose["left_hind_leg"]
        val leftFront = pose["left_front_leg"]
        when (mode) {
            AxolotlMode.PLAY_DEAD -> {
                leftHind.pitch += 1.4137167f; leftHind.yaw += 1.0995574f; leftHind.roll += QUARTER_PI
                leftFront.pitch += QUARTER_PI; leftFront.yaw += 2.042035f
                body.pitch += -0.15f
                body.roll += 0.35f
            }

            AxolotlMode.SWIM -> {
                body.pitch = rad(headPitch) + 0.13f * sin(0.33f * age)
                body.y += -0.45f * cos(0.33f * age)
            }

            AxolotlMode.HOVER -> {
                body.pitch = -0.15f + 0.075f * cos(0.075f * age)
                body.y += 0.15f * sin(0.075f * age)
            }

            AxolotlMode.CRAWL -> {
                leftHind.pitch = 1.0995574f; leftHind.yaw = PI_F / 2.0f
                leftFront.pitch = 0.9424779f; leftFront.yaw = 1.5f
            }

            AxolotlMode.LAY_STILL -> Unit
        }
        mirror(pose["right_hind_leg"], leftHind)
        mirror(pose["right_front_leg"], leftFront)
    }

    private fun mirror(right: ModelPose.Part, left: ModelPose.Part) {
        right.pitch = left.pitch
        right.yaw = -left.yaw
        right.roll = -left.roll
    }
}
