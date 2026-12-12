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
import org.libreblock.data.entities.entities.animal.Armadillo
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.entities.model.code.AnimationState
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Animations and client state machines for rabbit, wolf, feline, fox, iron golem, snow golem, strider, armadillo, goat, panda and polar bear. */
object PetAnimations {
    private const val PI_F = PI.toFloat()
    private const val HALF_PI = (PI / 2.0).toFloat()
    private const val DEG = (PI / 180.0).toFloat()

    /** Behavior 64: rabbit head look and hop/idle keyframe animations. */
    fun rabbit(pose: ModelPose, baby: Boolean, headYaw: Float, headPitch: Float, age: Float, hop: AnimationState, idleTilt: AnimationState) {
        if (!idleTilt.started) QuadrupedAnimation.head(pose, headYaw, headPitch)
        val hopDef = if (baby) PetKeyframes.BABY_RABBIT_HOP else PetKeyframes.RABBIT_HOP
        val idleDef = if (baby) PetKeyframes.BABY_RABBIT_IDLE else PetKeyframes.RABBIT_IDLE
        hopDef.apply(pose, hop, age)
        idleDef.apply(pose, idleTilt, age)
    }

    /** Behavior 65: wolf wet shade, crackiness, tail angle, shake and sitting/walking animation. */
    object Wolf {
        enum class Crackiness { NONE, LOW, MEDIUM, HIGH }

        fun wetShade(wet: Boolean, shake: Float): Float = if (!wet) 1.0f else min(0.75f + shake / 2.0f * 0.25f, 1.0f)

        fun wetTint(shade: Float): RGBColor {
            if (shade >= 1.0f) return RGBColor(0xFFFFFF)
            val c = (shade * 255.0f).toInt().coerceIn(0, 255)
            return RGBColor(c, c, c)
        }

        fun armorCrackiness(damage: Int, maxDamage: Int): Crackiness {
            if (maxDamage <= 0) return Crackiness.NONE
            val ratio = (maxDamage - damage).toFloat() / maxDamage.toFloat()
            return when {
                ratio < 0.32f -> Crackiness.HIGH
                ratio < 0.69f -> Crackiness.MEDIUM
                ratio < 0.95f -> Crackiness.LOW
                else -> Crackiness.NONE
            }
        }

        fun tailAngle(angry: Boolean, tame: Boolean, health: Float, maxHealth: Float): Float = when {
            angry -> 1.5393804f
            tame -> (0.55f - 0.4f * (maxHealth - health) / maxHealth) * PI_F
            else -> PI_F / 5.0f
        }

        fun shakeRoll(shake: Float, offset: Float): Float {
            val q = ((shake + offset) / 1.8f).coerceIn(0.0f, 1.0f)
            return sin(q * PI_F) * sin(11.0f * q * PI_F) * 0.15f * PI_F
        }

        fun animate(
            pose: ModelPose,
            baby: Boolean,
            headYaw: Float,
            headPitch: Float,
            position: Float,
            speed: Float,
            ageScale: Float,
            angry: Boolean,
            sitting: Boolean,
            tailAngle: Float,
            interest: Float,
            shake: Float,
        ) {
            pose["tail"].yaw = if (angry) 0.0f else cos(position * QuadrupedAnimation.RATE) * QuadrupedAnimation.AMPLITUDE * speed
            if (sitting) {
                pose["body"].apply { y += 4.0f * ageScale; z -= 2.0f * ageScale; pitch = PI_F / 4.0f }
                pose["tail"].apply { y += 9.0f * ageScale; z -= 2.0f * ageScale }
                pose["right_hind_leg"].apply { y += 6.7f * ageScale; z -= 5.0f * ageScale; pitch = 3.0f * HALF_PI }
                pose["left_hind_leg"].apply { y += 6.7f * ageScale; z -= 5.0f * ageScale; pitch = 3.0f * HALF_PI }
                pose["right_front_leg"].apply { pitch = 5.811947f; y += ageScale; x += 0.01f * ageScale }
                pose["left_front_leg"].apply { pitch = 5.811947f; y += ageScale; x -= 0.01f * ageScale }
                if (baby) {
                    pose["body"].pitch -= HALF_PI
                } else {
                    pose["upper_body"].apply { y += 2.0f; pitch = 2.0f * PI_F / 5.0f; yaw = 0.0f }
                }
            } else {
                QuadrupedAnimation.legs(pose, position, speed)
            }
            val headRollAngle = interest * 0.15f * PI_F
            pose["body"].roll = shakeRoll(shake, -0.16f)
            if (baby) {
                pose["head"].roll = headRollAngle + shakeRoll(shake, 0.0f)
                pose["tail"].roll = shakeRoll(shake, -0.2f)
            } else {
                pose["real_head"].roll = headRollAngle + shakeRoll(shake, 0.0f)
                pose["upper_body"].roll = shakeRoll(shake, -0.08f)
                pose["real_tail"].roll = shakeRoll(shake, -0.2f)
            }
            QuadrupedAnimation.head(pose, headYaw, headPitch)
            pose["tail"].pitch = tailAngle
        }
    }

    /** Behaviors 91 and 137: feline animation and per-cat tick state. */
    object Feline {
        class CatState {
            var prevLieDown = 0.0f; private set
            var lieDown = 0.0f; private set
            var prevTailLieDown = 0.0f; private set
            var tailLieDown = 0.0f; private set
            var prevRelax = 0.0f; private set
            var relax = 0.0f; private set

            fun tick(lying: Boolean, relaxed: Boolean) {
                prevLieDown = lieDown
                prevTailLieDown = tailLieDown
                prevRelax = relax
                if (lying) {
                    lieDown = min(1.0f, lieDown + 0.15f)
                    tailLieDown = min(1.0f, tailLieDown + 0.08f)
                } else {
                    lieDown = max(0.0f, lieDown - 0.22f)
                    tailLieDown = max(0.0f, tailLieDown - 0.13f)
                }
                relax = if (relaxed) min(1.0f, relax + 0.1f) else max(0.0f, relax - 0.13f)
            }

            fun lieDown(partial: Float) = prevLieDown + partial * (lieDown - prevLieDown)
            fun tailLieDown(partial: Float) = prevTailLieDown + partial * (tailLieDown - prevTailLieDown)
            fun relax(partial: Float) = prevRelax + partial * (relax - prevRelax)
        }

        fun blend(x: Float, t: Float, y: Float): Float = x + t * EntityRenderLogic.wrapDegrees(y - x)

        fun catLieTransform(lieDown: Float, onSleepingPlayer: Boolean): FloatArray {
            val x = 0.4f * lieDown + if (onSleepingPlayer) 0.15f * lieDown else 0.0f
            val y = 0.15f * lieDown
            val z = 0.1f * lieDown
            val rollDeg = blend(0.0f, lieDown, 90.0f)
            return floatArrayOf(x, y, z, rollDeg)
        }

        fun animate(
            pose: ModelPose,
            baby: Boolean,
            headYaw: Float,
            headPitch: Float,
            position: Float,
            speed: Float,
            ageScale: Float,
            crouching: Boolean,
            sprinting: Boolean,
            sitting: Boolean,
            lieDown: Float = 0.0f,
            tailLieDown: Float = 0.0f,
            relax: Float = 0.0f,
        ) {
            if (crouching) {
                pose["body"].y += ageScale
                pose["head"].y += 2.0f * ageScale
                pose["tail1"].y += ageScale
                pose["tail2"].apply { y -= 4.0f * ageScale; z += 2.0f * ageScale }
                pose["tail1"].pitch = HALF_PI
                pose["tail2"].pitch = HALF_PI
            } else if (sprinting) {
                pose["tail2"].y = pose["tail1"].y
                pose["tail2"].z += 2.0f * ageScale
                pose["tail1"].pitch = HALF_PI
                pose["tail2"].pitch = HALF_PI
            }
            QuadrupedAnimation.head(pose, headYaw, headPitch)
            if (!sitting) {
                if (!baby) pose["body"].pitch = HALF_PI
                if (sprinting) {
                    pose["left_hind_leg"].pitch = cos(position * QuadrupedAnimation.RATE) * speed
                    pose["right_hind_leg"].pitch = cos(position * QuadrupedAnimation.RATE + 0.3f) * speed
                    pose["left_front_leg"].pitch = cos(position * QuadrupedAnimation.RATE + PI_F + 0.3f) * speed
                    pose["right_front_leg"].pitch = cos(position * QuadrupedAnimation.RATE + PI_F) * speed
                    pose["tail2"].pitch = 1.7278761f + (PI_F / 10.0f) * cos(position) * speed
                } else {
                    pose["left_hind_leg"].pitch = cos(position * QuadrupedAnimation.RATE) * speed
                    pose["right_front_leg"].pitch = cos(position * QuadrupedAnimation.RATE) * speed
                    pose["right_hind_leg"].pitch = cos(position * QuadrupedAnimation.RATE + PI_F) * speed
                    pose["left_front_leg"].pitch = cos(position * QuadrupedAnimation.RATE + PI_F) * speed
                    val tailAmp = if (crouching) 0.47123894f else PI_F / 4.0f
                    pose["tail2"].pitch = 1.7278761f + tailAmp * cos(position) * speed
                }
            } else if (baby) {
                pose["body"].apply { pitch -= 0.43633232f; y += 1.25f }
                pose["head"].z += 0.75f
                pose["tail1"].apply { pitch += 0.5454154f; y += 4.0f; z -= 0.9f }
                pose["right_hind_leg"].z -= 0.9f
                pose["left_hind_leg"].z -= 0.9f
            } else {
                pose["body"].apply { pitch = PI_F / 4.0f; y -= 4.0f * ageScale; z += 5.0f * ageScale }
                pose["head"].apply { y -= 3.3f * ageScale; z += ageScale }
                pose["tail1"].apply { y += 8.0f * ageScale; z -= 2.0f * ageScale; pitch = 1.7278761f }
                pose["tail2"].apply { y += 2.0f * ageScale; z -= 0.8f * ageScale; pitch = 2.670354f }
                pose["right_front_leg"].apply { pitch = -PI_F / 20.0f; y += 2.0f * ageScale; z -= 2.0f * ageScale }
                pose["left_front_leg"].apply { pitch = -PI_F / 20.0f; y += 2.0f * ageScale; z -= 2.0f * ageScale }
                pose["right_hind_leg"].apply { pitch = -HALF_PI; y += 3.0f * ageScale; z -= 4.0f * ageScale }
                pose["left_hind_leg"].apply { pitch = -HALF_PI; y += 3.0f * ageScale; z -= 4.0f * ageScale }
            }
            if (lieDown > 0.0f) {
                pose["head"].roll = blend(pose["head"].roll, lieDown, -1.2707963f)
                pose["head"].yaw = blend(pose["head"].yaw, lieDown, 1.2707963f)
                pose["left_front_leg"].pitch = -1.2707963f
                pose["right_front_leg"].apply { pitch = -0.47079635f; roll = -0.2f; x += ageScale }
                pose["left_hind_leg"].pitch = -0.4f
                pose["right_hind_leg"].apply { pitch = 0.5f; roll = -0.5f; x += 0.8f * ageScale; y += 2.0f * ageScale }
                pose["tail1"].pitch = blend(pose["tail1"].pitch, tailLieDown, 0.8f)
                pose["tail2"].pitch = blend(pose["tail2"].pitch, tailLieDown, -0.4f)
            }
            if (relax > 0.0f) {
                pose["head"].pitch = blend(pose["head"].pitch, relax, -0.58177644f)
            }
        }
    }

    /** Behaviors 92 and 136: fox animation and per-fox tick state. */
    object Fox {
        class FoxState {
            var prevInterest = 0.0f; private set
            var interest = 0.0f; private set
            var prevCrouch = 0.0f; private set
            var crouch = 0.0f; private set

            fun tick(interested: Boolean, crouching: Boolean) {
                prevInterest = interest
                prevCrouch = crouch
                val target = if (interested) 1.0f else 0.0f
                interest += (target - interest) * 0.4f
                crouch = if (crouching) min(5.0f, crouch + 0.2f) else 0.0f
            }

            fun interest(partial: Float) = prevInterest + partial * (interest - prevInterest)
            fun crouch(partial: Float) = prevCrouch + partial * (crouch - prevCrouch)
            fun headRoll(partial: Float) = interest(partial) * 0.11f * PI_F
        }

        class FaceplantCounter {
            var value = 0.0f
            fun advance(): Float {
                value += 0.67f
                return value
            }
        }

        fun animate(
            pose: ModelPose,
            baby: Boolean,
            headYaw: Float,
            headPitch: Float,
            position: Float,
            speed: Float,
            age: Float,
            ageScale: Float,
            headRollAngle: Float,
            crouchAmount: Float,
            crouching: Boolean,
            sleeping: Boolean,
            sitting: Boolean,
            pouncing: Boolean,
            faceplanted: Boolean,
            faceplant: FaceplantCounter = FaceplantCounter(),
        ) {
            pose["head"].roll = headRollAngle
            pose["right_hind_leg"].visible = true
            pose["left_hind_leg"].visible = true
            pose["right_front_leg"].visible = true
            pose["left_front_leg"].visible = true
            if (baby) {
                PetKeyframes.BABY_FOX_WALK.walk(pose, position, speed, 1.0f, 2.5f)
            } else {
                QuadrupedAnimation.legs(pose, position, speed)
            }
            when {
                crouching -> {
                    pose["body"].pitch += 0.10471976f
                    pose["head"].y += crouchAmount * ageScale
                    val w = cos(age) * 0.05f
                    pose["body"].yaw = w
                    pose["right_hind_leg"].roll = w
                    pose["left_hind_leg"].roll = w
                    pose["right_front_leg"].roll = w / 2.0f
                    pose["left_front_leg"].roll = w / 2.0f
                    pose["body"].y += crouchAmount
                }
                sleeping -> {
                    pose["right_hind_leg"].visible = false
                    pose["left_hind_leg"].visible = false
                    pose["right_front_leg"].visible = false
                    pose["left_front_leg"].visible = false
                    pose["body"].apply { roll = -HALF_PI; y += 5.0f }
                    pose["tail"].pitch = -5.0f * PI_F / 6.0f
                    pose["head"].apply { x += 2.0f; y += 2.99f; yaw = -2.0f * PI_F / 3.0f; roll = 0.0f }
                }
                sitting -> {
                    pose["head"].apply { pitch = 0.0f; yaw = 0.0f; y -= 6.5f; z += 2.75f }
                    pose["body"].apply { pitch = PI_F / 6.0f; y -= 7.0f; z += 3.0f }
                    pose["tail"].apply { pitch = PI_F / 4.0f; z -= 1.0f }
                    pose["right_front_leg"].pitch = -PI_F / 12.0f
                    pose["left_front_leg"].pitch = -PI_F / 12.0f
                    pose["right_hind_leg"].apply { pitch = -5.0f * PI_F / 12.0f; y += 4.0f; z -= 0.25f }
                    pose["left_hind_leg"].apply { pitch = -5.0f * PI_F / 12.0f; y += 4.0f; z -= 0.25f }
                }
            }
            if (pouncing) {
                pose["body"].y -= crouchAmount * 0.5f
                pose["head"].y -= crouchAmount * 0.5f
            }
            if (!sleeping && !faceplanted && !crouching) {
                QuadrupedAnimation.head(pose, headYaw, headPitch)
            }
            if (sleeping) {
                pose["head"].apply { pitch = 0.0f; yaw = -2.0f * PI_F / 3.0f; roll = cos(0.027f * age) / 22.0f }
            }
            if (faceplanted) {
                val m = faceplant.advance()
                val a = cos(0.4662f * m) * 0.1f
                val b = cos(0.4662f * m + PI_F) * 0.1f
                pose["right_hind_leg"].pitch = a
                pose["left_front_leg"].pitch = a
                pose["left_hind_leg"].pitch = b
                pose["right_front_leg"].pitch = b
            }
        }
    }

    /** Behavior 94: iron golem animation, body sway and crackiness. */
    object IronGolem {
        enum class Crackiness { NONE, LOW, MEDIUM, HIGH }

        fun triangleWave(x: Float, period: Float): Float = (abs(x % period - period * 0.5f) - period * 0.25f) / (period * 0.25f)

        fun swayRollDegrees(walkPosition: Float, walkSpeed: Float): Float {
            if (walkSpeed < 0.01f) return 0.0f
            return 6.5f * (abs((walkPosition + 6.0f) % 13.0f - 6.5f) - 3.25f) / 3.25f
        }

        fun crackiness(health: Float, maxHealth: Float): Crackiness {
            if (maxHealth <= 0.0f) return Crackiness.NONE
            val ratio = health / maxHealth
            return when {
                ratio < 0.25f -> Crackiness.HIGH
                ratio < 0.5f -> Crackiness.MEDIUM
                ratio < 0.75f -> Crackiness.LOW
                else -> Crackiness.NONE
            }
        }

        /** The attack animation counter minus the partial tick while the counter is above 0, else 0. */
        fun attackTicks(counter: Int, partial: Float) = if (counter > 0) counter - partial else 0.0f

        /** The flower layer, after the right arm transform: the poppy block model spanning 0 to 1. */
        fun flowerTransform(matrix: MMat4f): MMat4f = matrix.apply {
            translateAssign(Vec3f(-1.1875f, 1.0625f, -0.9375f))
            translateAssign(Vec3f(0.5f, 0.5f, 0.5f))
            scaleAssign(Vec3f(0.5f))
            rotateXAssign(-PI_F / 2.0f)
            translateAssign(Vec3f(-0.5f, -0.5f, -0.5f))
        }

        fun animate(pose: ModelPose, headYaw: Float, headPitch: Float, position: Float, speed: Float, attackTicks: Float, flowerTicks: Int) {
            when {
                attackTicks > 0.0f -> {
                    val p = -2.0f + 1.5f * triangleWave(attackTicks, 10.0f)
                    pose["right_arm"].pitch = p
                    pose["left_arm"].pitch = p
                }
                flowerTicks > 0 -> {
                    pose["right_arm"].pitch = -0.8f + 0.025f * triangleWave(flowerTicks.toFloat(), 70.0f)
                    pose["left_arm"].pitch = 0.0f
                }
                else -> {
                    val w = triangleWave(position, 13.0f)
                    pose["right_arm"].pitch = (-0.2f + 1.5f * w) * speed
                    pose["left_arm"].pitch = (-0.2f - 1.5f * w) * speed
                }
            }
            QuadrupedAnimation.head(pose, headYaw, headPitch)
            val w = triangleWave(position, 13.0f)
            pose["right_leg"].apply { pitch = -1.5f * w * speed; yaw = 0.0f }
            pose["left_leg"].apply { pitch = 1.5f * w * speed; yaw = 0.0f }
        }
    }

    /** Behavior 95: snow golem animation. */
    fun snowGolem(pose: ModelPose, headYaw: Float, headPitch: Float) {
        QuadrupedAnimation.head(pose, headYaw, headPitch)
        val upperYaw = pose["head"].yaw * 0.25f
        pose["upper_body"].yaw = upperYaw
        pose["left_arm"].apply { yaw = upperYaw; x = cos(upperYaw) * 5.0f; z = -sin(upperYaw) * 5.0f }
        pose["right_arm"].apply { yaw = upperYaw + PI_F; x = -cos(upperYaw) * 5.0f; z = sin(upperYaw) * 5.0f }
    }

    /** Behaviors 96 and 138: adult and baby strider animation. */
    fun strider(pose: ModelPose, baby: Boolean, headYaw: Float, headPitch: Float, position: Float, speed: Float, age: Float, ridden: Boolean) {
        val v = min(speed, 0.25f)
        if (ridden) {
            pose["body"].pitch = 0.0f
            pose["body"].yaw = 0.0f
        } else {
            pose["body"].pitch = headPitch * DEG
            pose["body"].yaw = headYaw * DEG
        }
        pose["body"].roll = 0.4f * sin(1.5f * position) * v
        pose["left_leg"].pitch = 2.0f * sin(0.75f * position) * v
        pose["right_leg"].pitch = 2.0f * sin(0.75f * position + PI_F) * v
        pose["left_leg"].roll = (PI_F / 18.0f) * cos(0.75f * position) * v
        pose["right_leg"].roll = (PI_F / 18.0f) * cos(0.75f * position + PI_F) * v
        val flow = cos(1.5f * position + PI_F) * v
        val t0 = 0.6f * flow + 0.1f * sin(0.4f * age)
        val t1 = 1.2f * flow + 0.1f * sin(0.2f * age)
        val t2 = 1.3f * flow + 0.05f * sin(-0.4f * age)
        if (baby) {
            pose["body"].y = 17.25f - cos(1.5f * position) * 2.0f * v
            pose["left_leg"].y = 20.0f + 2.0f * sin(0.75f * position + PI_F) * 2.0f * v
            pose["right_leg"].y = 20.0f + 2.0f * sin(0.75f * position) * 2.0f * v
            pose["front_bristle"].pitch += t0
            pose["middle_bristle"].pitch += t1
            pose["back_bristle"].pitch += t2
        } else {
            pose["body"].y = 2.0f - 2.0f * cos(1.5f * position) * 2.0f * v
            pose["left_leg"].y = 8.0f + 2.0f * sin(0.75f * position + PI_F) * 2.0f * v
            pose["right_leg"].y = 8.0f + 2.0f * sin(0.75f * position) * 2.0f * v
            pose["right_top_bristle"].roll = -0.87266463f + t0
            pose["right_middle_bristle"].roll = -1.134464f + t1
            pose["right_bottom_bristle"].roll = -1.2217305f + t2
            pose["left_top_bristle"].roll = 0.87266463f + t0
            pose["left_middle_bristle"].roll = 1.134464f + t1
            pose["left_bottom_bristle"].roll = 1.2217305f + t2
        }
    }

    /** Behaviors 97, 146 and 147: armadillo shell rule, head clamp and keyframe animations. */
    object ArmadilloAnim {
        fun inShell(state: Armadillo.States, ticksInState: Int): Boolean = when (state) {
            Armadillo.States.ROLLING -> ticksInState > 5
            Armadillo.States.SCARED -> true
            Armadillo.States.UNROLLING -> ticksInState < 26
            Armadillo.States.IDLE -> false
        }

        fun animate(
            pose: ModelPose,
            baby: Boolean,
            headYaw: Float,
            headPitch: Float,
            position: Float,
            speed: Float,
            age: Float,
            inShell: Boolean,
            rollOut: AnimationState,
            rollUp: AnimationState,
            peek: AnimationState,
        ) {
            pose["body_boxes"].visible = !inShell
            pose["tail"].visible = !inShell
            pose["right_hind_leg"].visible = !inShell
            pose["left_hind_leg"].visible = !inShell
            pose["right_front_leg"].visible = true
            pose["left_front_leg"].visible = true
            pose["cube"].visible = inShell
            if (!inShell) {
                pose["head"].pitch = headPitch.coerceIn(-22.5f, 25.0f) * DEG
                pose["head"].yaw = headYaw.coerceIn(-32.5f, 32.5f) * DEG
                val walk = if (baby) PetKeyframes.BABY_ARMADILLO_WALK else PetKeyframes.ARMADILLO_WALK
                walk.walk(pose, position, speed, 16.5f, 2.5f)
            }
            val outDef = if (baby) PetKeyframes.BABY_ARMADILLO_ROLL_OUT else PetKeyframes.ARMADILLO_ROLL_OUT
            val upDef = if (baby) PetKeyframes.BABY_ARMADILLO_ROLL_UP else PetKeyframes.ARMADILLO_ROLL_UP
            val peekDef = if (baby) PetKeyframes.BABY_ARMADILLO_PEEK else PetKeyframes.ARMADILLO_PEEK
            outDef.apply(pose, rollOut, age)
            upDef.apply(pose, rollUp, age)
            peekDef.apply(pose, peek, age)
        }
    }

    /** Behavior 97: goat ramming counter and animation. */
    object Goat {
        class RamState {
            var lowering = false
            var counter = 0
                private set

            fun onEvent(status: Int) {
                if (status == 58) lowering = true
                else if (status == 59) lowering = false
            }

            fun tick() {
                counter = (counter + if (lowering) 1 else -2).coerceIn(0, 20)
            }

            fun ramPitch(baby: Boolean): Float = (counter / 20.0f) * (if (baby) 52.5f else 30.0f) * DEG
        }

        fun animate(pose: ModelPose, baby: Boolean, headYaw: Float, headPitch: Float, position: Float, speed: Float, leftHorn: Boolean, rightHorn: Boolean, ramPitch: Float) {
            QuadrupedAnimation.animate(pose, headYaw, headPitch, position, speed)
            pose["left_horn"].visible = leftHorn
            pose["right_horn"].visible = rightHorn
            if (ramPitch != 0.0f) pose["head"].pitch = ramPitch
            else if (baby) pose["head"].pitch = PI_F / 8.0f
        }
    }

    /** Behavior 97: panda client tick machine, roll/sit/lie transforms and animation. */
    object Panda {
        class PandaState {
            var sitting = false
            var onBack = false
            var rolling = false
            var sneezing = false
            var unhappyCounter = 0
            var sneezeCounter = 0
            var eatCounter = 0
            var rollCounter = 0
            var prevSit = 0.0f; private set
            var sit = 0.0f; private set
            var prevOnBack = 0.0f; private set
            var onBackAmount = 0.0f; private set
            var prevRoll = 0.0f; private set
            var rollAmount = 0.0f; private set

            fun tick(worried: Boolean, thundering: Boolean, inWater: Boolean, hasMainHand: Boolean, eatDraw: () -> Int = { 0 }) {
                if (worried) {
                    if (thundering && !inWater) {
                        sitting = true
                        eatCounter = 0
                    } else if (eatCounter <= 0) {
                        sitting = false
                    }
                }
                if (unhappyCounter > 0) unhappyCounter--
                if (sneezing) {
                    sneezeCounter++
                    if (sneezeCounter > 20) {
                        sneezing = false
                        sneezeCounter = 0
                    }
                }
                if (rolling) {
                    rollCounter++
                    if (rollCounter > 32) rolling = false
                } else {
                    rollCounter = 0
                }
                prevSit = sit
                sit = if (sitting) min(1.0f, sit + 0.15f) else max(0.0f, sit - 0.19f)
                val scared = worried && thundering
                if (eatCounter <= 0 && sitting && !scared && hasMainHand) {
                    if (eatDraw() == 1) eatCounter = 1
                } else if (!hasMainHand || !sitting) {
                    eatCounter = 0
                }
                if (eatCounter > 0) eatCounter++
                prevOnBack = onBackAmount
                onBackAmount = if (onBack) min(1.0f, onBackAmount + 0.15f) else max(0.0f, onBackAmount - 0.19f)
                prevRoll = rollAmount
                rollAmount = if (rolling) min(1.0f, rollAmount + 0.15f) else max(0.0f, rollAmount - 0.19f)
            }

            fun sit(partial: Float) = prevSit + partial * (sit - prevSit)
            fun onBack(partial: Float) = prevOnBack + partial * (onBackAmount - prevOnBack)
            fun roll(baby: Boolean, partial: Float) = if (baby) 0.0f else prevRoll + partial * (rollAmount - prevRoll)
            fun rollTime(partial: Float) = if (rollCounter > 0) rollCounter + partial else 0.0f
        }

        /** Returns (liftY, angleDeg) for the roll transform, or null when inactive (n >= 32 or T <= 0). */
        fun rollTransform(rollTime: Float, baby: Boolean): FloatArray? {
            if (rollTime <= 0.0f) return null
            val n = floor(rollTime).toInt()
            if (n >= 32) return null
            val f = rollTime - n
            val q = n / 8
            fun a(k: Int) = 90.0f * q + 90.0f * (k - 8 * q) / 7.0f
            val a0 = a(n)
            val angle = if (n + 1 >= (q + 1) * 8) a0 else a0 + f * (a(n + 1) - a0)
            val y = if (baby) 0.3f else 0.8f
            val lift = when (q) {
                0 -> (y + 0.2f) * angle / 90.0f
                1 -> y + 0.2f + (y - 0.2f) * (angle - 90.0f) / 90.0f
                2 -> y + y * (270.0f - angle) / 90.0f
                else -> y * (360.0f - angle) / 90.0f
            }
            return floatArrayOf(lift, angle)
        }

        fun lerp(t: Float, a: Float, b: Float): Float = a + t * (b - a)

        fun animate(
            pose: ModelPose,
            baby: Boolean,
            headYaw: Float,
            headPitch: Float,
            position: Float,
            speed: Float,
            age: Float,
            unhappy: Boolean,
            sneezing: Boolean,
            sneezeCounter: Int,
            sitAmount: Float,
            eating: Boolean,
            scared: Boolean,
            onBackAmount: Float,
            rollAmount: Float,
        ) {
            QuadrupedAnimation.animate(pose, headYaw, headPitch, position, speed)
            if (unhappy) {
                pose["head"].yaw = 0.35f * sin(0.6f * age)
                pose["head"].roll = 0.35f * sin(0.6f * age)
                pose["right_front_leg"].pitch = -0.75f * sin(0.3f * age)
                pose["left_front_leg"].pitch = 0.75f * sin(0.3f * age)
            } else {
                pose["head"].roll = 0.0f
            }
            if (sneezing) {
                if (sneezeCounter < 15) pose["head"].pitch = -(PI_F / 4.0f) * sneezeCounter / 14.0f
                else if (sneezeCounter < 20) pose["head"].pitch = -(PI_F / 4.0f)
            }
            if (sitAmount > 0.0f) {
                if (baby) {
                    pose["body"].pitch = lerp(sitAmount, pose["body"].pitch, PI_F / 18.0f)
                    pose["body"].z = lerp(sitAmount, pose["body"].z, -1.5f)
                    pose["head"].z = lerp(sitAmount, pose["head"].z, -11.5f)
                    pose["head"].y = lerp(sitAmount, pose["head"].y, 17.5f)
                    pose["right_front_leg"].z = lerp(sitAmount, pose["right_front_leg"].z, -5.0f)
                    pose["left_front_leg"].z = lerp(sitAmount, pose["left_front_leg"].z, -5.0f)
                    pose["right_hind_leg"].z = lerp(sitAmount, pose["right_hind_leg"].z, 3.0f)
                    pose["left_hind_leg"].z = lerp(sitAmount, pose["left_hind_leg"].z, 3.0f)
                } else {
                    pose["body"].pitch = lerp(sitAmount, pose["body"].pitch, 1.7407963f)
                    pose["head"].pitch = lerp(sitAmount, pose["head"].pitch, HALF_PI)
                    pose["right_front_leg"].roll = -0.27079642f
                    pose["left_front_leg"].roll = 0.27079642f
                    pose["right_hind_leg"].roll = 0.5707964f
                    pose["left_hind_leg"].roll = -0.5707964f
                }
                if (eating) {
                    pose["head"].pitch = HALF_PI + 0.2f * sin(0.6f * age)
                    pose["right_front_leg"].pitch = -0.4f - 0.2f * sin(0.6f * age)
                    pose["left_front_leg"].pitch = -0.4f - 0.2f * sin(0.6f * age)
                }
                if (scared) {
                    pose["head"].pitch = 2.1707964f
                    pose["right_front_leg"].pitch = -0.9f
                    pose["left_front_leg"].pitch = -0.9f
                }
            } else if (!baby) {
                pose["right_front_leg"].roll = 0.0f
                pose["left_front_leg"].roll = 0.0f
                pose["right_hind_leg"].roll = 0.0f
                pose["left_hind_leg"].roll = 0.0f
            }
            if (onBackAmount > 0.0f) {
                pose["right_hind_leg"].pitch = -0.6f * sin(0.15f * age)
                pose["left_hind_leg"].pitch = 0.6f * sin(0.15f * age)
                pose["right_front_leg"].pitch = 0.3f * sin(0.25f * age)
                pose["left_front_leg"].pitch = -0.3f * sin(0.25f * age)
                pose["head"].pitch = lerp(onBackAmount, pose["head"].pitch, HALF_PI)
            }
            if (rollAmount > 0.0f) {
                pose["right_hind_leg"].pitch = -0.5f * sin(0.5f * age)
                pose["left_front_leg"].pitch = -0.5f * sin(0.5f * age)
                pose["left_hind_leg"].pitch = 0.5f * sin(0.5f * age)
                pose["right_front_leg"].pitch = 0.5f * sin(0.5f * age)
                pose["head"].pitch = lerp(rollAmount, pose["head"].pitch, 2.0561945f)
            }
        }
    }

    /** Behavior 97: polar bear stand counter and rearing animation. */
    object PolarBear {
        class StandState {
            var prev = 0; private set
            var current = 0; private set

            fun tick(standing: Boolean) {
                prev = current
                current = (current + if (standing) 1 else -1).coerceIn(0, 6)
            }

            fun amount(partial: Float): Float = (prev + partial * (current - prev)) / 6.0f
        }

        fun animate(pose: ModelPose, headYaw: Float, headPitch: Float, position: Float, speed: Float, ageScale: Float, standAmount: Float) {
            QuadrupedAnimation.animate(pose, headYaw, headPitch, position, speed)
            val s2 = standAmount * standAmount
            if (s2 == 0.0f) return
            pose["body"].pitch -= s2 * PI_F * 0.35f
            pose["body"].y += s2 * ageScale * 2.0f
            pose["right_front_leg"].apply { y -= s2 * ageScale * 20.0f; z += s2 * ageScale * 4.0f; pitch -= s2 * PI_F * 0.45f }
            pose["left_front_leg"].apply { y -= s2 * ageScale * 20.0f; z += s2 * ageScale * 4.0f; pitch -= s2 * PI_F * 0.45f }
            pose["head"].apply { y -= s2 * 24.0f; z += s2 * 13.0f; pitch += s2 * PI_F * 0.15f }
        }
    }
}
