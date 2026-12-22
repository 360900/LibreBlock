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


package org.libreblock.gui.rendering.entities.model.code

import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.lerp
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rotlerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The shared humanoid animation of rendering/entity-models behaviors 19 to 29. */
object HumanoidAnimation {
    private const val PI_F = PI.toFloat()

    enum class ArmPose(val twoHanded: Boolean = false, val takesOver: Boolean = false) {
        EMPTY,
        ITEM,
        BLOCK,
        BOW_AND_ARROW(true, true),
        THROW_TRIDENT(false, true),
        CROSSBOW_CHARGE(true, true),
        CROSSBOW_HOLD(true, true),
        SPYGLASS,
        TOOT_HORN,
        BRUSH,
        SPEAR,
        ;
    }

    /** Per-frame inputs that are not part of the living state. */
    class Input(
        var rightArm: ArmPose = ArmPose.EMPTY,
        var leftArm: ArmPose = ArmPose.EMPTY,
        /** The arm of the using hand while using an item, otherwise null. */
        var using: Arms? = null,
        var swimAmount: Float = 0.0f,
        /** Fraction of the crossbow charge, clamped use ticks over the maximum charge duration. */
        var crossbowCharge: Float = 0.0f,
    )

    fun ModelPose.arm(arm: Arms) = this[if (arm == Arms.RIGHT) "right_arm" else "left_arm"]

    fun crossbowCharge(entity: LivingEntity): Float {
        val stack = entity.usingItem ?: return 0.0f
        if (PerItemPredictions.useAnimation(stack) != "crossbow") return 0.0f
        return PerItemPredictions.crossbowChargeProgress(stack, entity.usingTicks, entity.random, entity.session.registries)
    }

    /** Behavior 19 to 21 and 24 to 28: reset, head, walk, passenger, crouch and arm poses, without swing, bob and swim. */
    fun setup(pose: ModelPose, state: LivingRenderState, input: Input = Input(), bob: Boolean = true) {
        pose.reset()
        val head = pose["head"]
        head.yaw = rad(state.headYaw)
        head.pitch = if (state.fallFlying) -PI_F / 4.0f else rad(state.headPitch)
        walk(pose, state.walkPosition, state.walkSpeed, state.speedDivisor)
        if (state.passenger) passenger(pose)
        if (state.crouching) crouch(pose)
        armPoses(pose, state, input)
        swing(pose, state)
        if (bob) {
            if (input.rightArm != ArmPose.SPYGLASS) bob(pose, Arms.RIGHT, state.age)
            if (input.leftArm != ArmPose.SPYGLASS) bob(pose, Arms.LEFT, state.age)
        }
        if (input.swimAmount > 0.0f) swim(pose, state, input)
    }

    /** Behavior 20, the standard biped walk. */
    fun walk(pose: ModelPose, position: Float, speed: Float, divisor: Float = 1.0f) {
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        right.pitch = cos(position * 0.6662f + PI_F) * 2.0f * speed * 0.5f / divisor
        left.pitch = cos(position * 0.6662f) * 2.0f * speed * 0.5f / divisor
        right.yaw = 0.0f; right.roll = 0.0f
        left.yaw = 0.0f; left.roll = 0.0f
        val rightLeg = pose["right_leg"]
        val leftLeg = pose["left_leg"]
        rightLeg.pitch = cos(position * 0.6662f) * 1.4f * speed / divisor
        leftLeg.pitch = cos(position * 0.6662f + PI_F) * 1.4f * speed / divisor
        rightLeg.yaw = 0.005f; leftLeg.yaw = -0.005f
        rightLeg.roll = 0.005f; leftLeg.roll = -0.005f
    }

    /** Behavior 20: the fall-flying speed divisor from the squared movement length in blocks per tick. */
    fun fallFlyingDivisor(movementLength2: Float) = (movementLength2 / 0.2f).let { it * it * it }.coerceAtLeast(1.0f)

    /** Behavior 21, riding. */
    fun passenger(pose: ModelPose) {
        pose["right_arm"].pitch += -PI_F / 5.0f
        pose["left_arm"].pitch += -PI_F / 5.0f
        val right = pose["right_leg"]
        val left = pose["left_leg"]
        right.pitch = -1.4137167f; right.yaw = PI_F / 10.0f; right.roll = 0.07853982f
        left.pitch = -1.4137167f; left.yaw = -PI_F / 10.0f; left.roll = -0.07853982f
    }

    /** Behavior 21, crouching. */
    fun crouch(pose: ModelPose) {
        pose["body"].pitch = 0.5f
        pose["right_arm"].pitch += 0.4f
        pose["left_arm"].pitch += 0.4f
        pose["right_leg"].z += 4.0f
        pose["left_leg"].z += 4.0f
        pose["head"].y += 4.2f
        pose["body"].y += 3.2f
        pose["right_arm"].y += 3.2f
        pose["left_arm"].y += 3.2f
    }

    /** Behavior 22. */
    fun bob(pose: ModelPose, arm: Arms, age: Float) {
        val sign = if (arm == Arms.RIGHT) 1.0f else -1.0f
        val part = pose.arm(arm)
        part.roll += sign * (cos(age * 0.09f) * 0.05f + 0.05f)
        part.pitch += sign * sin(age * 0.067f) * 0.05f
    }

    fun easeOutQuart(value: Float) = 1.0f - (1.0f - value).pow(4)

    /** The whack or spear stab swing. */
    fun swing(pose: ModelPose, state: LivingRenderState) {
        val swing = state.swing
        if (swing <= 0.0f || state.swingType == SwingTypes.NONE) return
        val body = pose["body"]
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        var yaw = sin(sqrt(swing) * PI_F * 2.0f) * 0.2f
        if (state.swingLeft) yaw = -yaw
        body.yaw = yaw
        right.z = sin(yaw) * 5.0f * state.ageScale
        right.x = -cos(yaw) * 5.0f * state.ageScale
        left.z = -sin(yaw) * 5.0f * state.ageScale
        left.x = cos(yaw) * 5.0f * state.ageScale
        right.yaw += yaw
        left.yaw += yaw
        left.pitch += yaw
        val arm = pose.arm(state.swingArm)
        if (state.swingType == SwingTypes.STAB) {
            SpearAnimation.stab(pose, arm, swing)
            return
        }
        val ease = sin(easeOutQuart(swing) * PI_F)
        val head = sin(swing * PI_F) * -(pose["head"].pitch - 0.7f) * 0.75f
        arm.pitch -= ease * 1.2f + head
        arm.yaw += yaw * 2.0f
        arm.roll += sin(swing * PI_F) * -0.4f
    }

    /** Behavior 28: the arm order and take-over rule. */
    fun armPoses(pose: ModelPose, state: LivingRenderState, input: Input) {
        val off = if (state.mainArm == Arms.RIGHT) Arms.LEFT else Arms.RIGHT
        val first = input.using ?: if (poseOf(input, off).twoHanded) state.mainArm else off
        apply(pose, state, input, first)
        if (!poseOf(input, first).takesOver) apply(pose, state, input, if (first == Arms.RIGHT) Arms.LEFT else Arms.RIGHT)
    }

    private fun poseOf(input: Input, arm: Arms) = if (arm == Arms.RIGHT) input.rightArm else input.leftArm

    /** Behaviors 24 to 27 for one arm. */
    fun apply(pose: ModelPose, state: LivingRenderState, input: Input, arm: Arms) {
        val head = pose["head"]
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        val part = pose.arm(arm)
        val sign = if (arm == Arms.RIGHT) 1.0f else -1.0f
        when (poseOf(input, arm)) {
            ArmPose.EMPTY -> Unit
            ArmPose.SPEAR -> SpearAnimation.arm(part, sign, head.yaw, head.pitch, state.fallFlying || state.swimAmount > 0.0f, state.spearUse(arm))
            ArmPose.ITEM -> part.pitch = part.pitch * 0.5f - PI_F / 10.0f
            ArmPose.BLOCK -> {
                part.pitch = part.pitch * 0.5f - 0.9424779f + head.pitch.coerceIn(-4.0f * PI_F / 9.0f, 0.43633232f)
                part.yaw = -sign * rad(30.0f) + head.yaw.coerceIn(-PI_F / 6.0f, PI_F / 6.0f)
            }

            ArmPose.BOW_AND_ARROW -> {
                if (arm == Arms.RIGHT) {
                    right.yaw = head.yaw - 0.1f
                    left.yaw = head.yaw + 0.5f
                } else {
                    right.yaw = head.yaw - 0.5f
                    left.yaw = head.yaw + 0.1f
                }
                right.pitch = -PI_F / 2.0f + head.pitch
                left.pitch = -PI_F / 2.0f + head.pitch
            }

            ArmPose.THROW_TRIDENT -> part.pitch = part.pitch * 0.5f - PI_F
            ArmPose.CROSSBOW_CHARGE -> {
                val other = if (arm == Arms.RIGHT) left else right
                part.yaw = -sign * 0.8f
                part.pitch = -0.97079635f
                other.pitch = -0.97079635f
                val fraction = input.crossbowCharge.coerceIn(0.0f, 1.0f)
                other.yaw = sign * lerp(fraction, 0.4f, 0.85f)
                other.pitch = lerp(fraction, other.pitch, -PI_F / 2.0f)
            }

            ArmPose.CROSSBOW_HOLD -> {
                val other = if (arm == Arms.RIGHT) left else right
                part.yaw = head.yaw - sign * 0.3f
                other.yaw = head.yaw + sign * 0.6f
                part.pitch = -PI_F / 2.0f + head.pitch + 0.1f
                other.pitch = -1.5f + head.pitch
            }

            ArmPose.SPYGLASS -> {
                part.pitch = (head.pitch - 1.9198622f - if (state.crouching) PI_F / 12.0f else 0.0f).coerceIn(-2.4f, 3.3f)
                part.yaw = head.yaw - sign * PI_F / 12.0f
            }

            ArmPose.TOOT_HORN -> {
                part.pitch = head.pitch.coerceIn(-1.2f, 1.2f) - 1.4835298f
                part.yaw = head.yaw - sign * PI_F / 6.0f
            }

            ArmPose.BRUSH -> {
                part.pitch = part.pitch * 0.5f - PI_F / 5.0f
                part.yaw = 0.0f
            }
        }
    }

    /** Behavior 29, the swim blend. */
    fun swim(pose: ModelPose, state: LivingRenderState, input: Input) {
        val amount = input.swimAmount
        val head = pose["head"]
        if (!state.fallFlying) head.pitch = rotlerp(amount, head.pitch, -PI_F / 4.0f)
        val position = state.walkPosition % 26.0f
        val left = pose["left_arm"]
        val right = pose["right_arm"]
        val swinging = if (state.swing > 0.0f) state.swingArm else null
        val blendLeft = input.leftArm != ArmPose.SPEAR && swinging != Arms.LEFT
        val blendRight = input.rightArm != ArmPose.SPEAR && swinging != Arms.RIGHT
        if (input.using == null) {
            val target = swimArms(position)
            if (blendLeft) {
                left.pitch = rotlerp(amount, left.pitch, target[0])
                left.yaw = rotlerp(amount, left.yaw, target[1])
                left.roll = rotlerp(amount, left.roll, target[2])
            }
            if (blendRight) {
                right.pitch = lerp(amount, right.pitch, target[3])
                right.yaw = lerp(amount, right.yaw, target[4])
                right.roll = lerp(amount, right.roll, target[5])
            }
        }
        val leftLeg = pose["left_leg"]
        val rightLeg = pose["right_leg"]
        leftLeg.pitch = lerp(amount, leftLeg.pitch, 0.3f * cos(state.walkPosition / 3.0f + PI_F))
        rightLeg.pitch = lerp(amount, rightLeg.pitch, 0.3f * cos(state.walkPosition / 3.0f))
    }

    /** Behavior 29: left pitch, yaw, roll, then right pitch, yaw, roll for a walk position reduced modulo 26. */
    fun swimArms(position: Float): FloatArray {
        val quadratic = { x: Float -> -65.0f * x + x * x }
        return when {
            position < 14.0f -> {
                val roll = 1.8707964f * quadratic(position) / quadratic(14.0f)
                floatArrayOf(0.0f, PI_F, PI_F + roll, 0.0f, PI_F, PI_F - roll)
            }

            position < 22.0f -> {
                val f = (position - 14.0f) / 8.0f
                floatArrayOf(PI_F / 2.0f * f, PI_F, 5.012389f - 1.8707964f * f, PI_F / 2.0f * f, PI_F, 1.2707963f + 1.8707964f * f)
            }

            else -> {
                val f = (position - 22.0f) / 4.0f
                val pitch = PI_F / 2.0f - PI_F / 2.0f * f
                floatArrayOf(pitch, PI_F, PI_F, pitch, PI_F, PI_F)
            }
        }
    }

    /** Behavior 45, the zombie arm animation. */
    fun zombieArms(pose: ModelPose, aggressive: Boolean, raised: Boolean, swing: Float, rightPose: ArmPose = ArmPose.EMPTY, leftPose: ArmPose = ArmPose.EMPTY, aggressiveDrop: Float = -PI_F / 1.5f) {
        val drop = when {
            !raised -> 0.0f
            aggressive -> aggressiveDrop
            else -> -PI_F / 2.25f
        }
        val sign = if (raised) 1.0f else -1.0f
        val yawTerm = sin(swing * PI_F) * sign
        val pitchTerm = sin((1.0f - (1.0f - swing) * (1.0f - swing)) * PI_F)
        val pitch = drop + yawTerm * 1.2f - pitchTerm * 0.4f
        val raw = 0.1f - yawTerm * 0.6f
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        if (rightPose != ArmPose.THROW_TRIDENT) {
            right.pitch = pitch; right.yaw = if (raised) -raw else raw; right.roll = 0.0f
        }
        if (leftPose != ArmPose.THROW_TRIDENT) {
            left.pitch = pitch; left.yaw = if (raised) raw else -raw; left.roll = 0.0f
        }
    }
}
