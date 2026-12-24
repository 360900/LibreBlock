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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.cos
import org.libreblock.gui.rendering.entities.model.code.sin
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/** Pure monster animations of rendering/entity-models; head angles are in degrees, everything else as the spec states. */
object MonsterAnimation {
    private const val PI_F = PI.toFloat()

    fun head(pose: ModelPose, headYaw: Float, headPitch: Float, part: String = "head") {
        pose[part].yaw = rad(headYaw)
        pose[part].pitch = rad(headPitch)
    }

    /** Behavior 66: head and phase-swapped quadruped legs. */
    fun creeper(pose: ModelPose, headYaw: Float, headPitch: Float, p: Float, v: Float) {
        head(pose, headYaw, headPitch)
        val a = cos(0.6662f * p + PI_F) * 1.4f * v
        val b = cos(0.6662f * p) * 1.4f * v
        pose["right_hind_leg"].pitch = a
        pose["left_front_leg"].pitch = a
        pose["left_hind_leg"].pitch = b
        pose["right_front_leg"].pitch = b
    }

    /** Behavior 66: X/Z and Y scale of the swell for swelling [s]. */
    fun creeperSwell(s: Float): Vec3f {
        val wobble = 1.0f + sin(s * 100.0f) * s * 0.01f
        val c = s.coerceIn(0.0f, 1.0f).let { it * it }.let { it * it }
        val xz = (1.0f + c * 0.4f) * wobble
        return Vec3f(xz, (1.0f + c * 0.1f) / wobble, xz)
    }

    /** Behavior 66: the white overlay progress for swelling [s]. */
    fun creeperWhite(s: Float) = if (floor(s * 10.0f).toInt() % 2 == 0) 0.0f else s.coerceIn(0.5f, 1.0f)

    /** Behavior 67: head and leg swing and step on top of the default leg angles. */
    fun spider(pose: ModelPose, headYaw: Float, headPitch: Float, walkPosition: Float, v: Float) {
        head(pose, headYaw, headPitch)
        val p = 0.6662f * walkPosition
        for (leg in MonsterMeshes.SPIDER_LEGS) {
            val swing = -cos(2 * p + leg.phase) * 0.4f * v
            val step = abs(sin(p + leg.phase) * 0.4f) * v
            pose["right_${leg.name}"].yaw += swing
            pose["left_${leg.name}"].yaw -= swing
            pose["right_${leg.name}"].roll += step
            pose["left_${leg.name}"].roll -= step
        }
    }

    /** Behaviors 144 and 145: segment yaw and pivot X; silverfish layers copy segments 2, 4 and 1. */
    fun segments(pose: ModelPose, count: Int, age: Float, yawFactor: Float, xFactor: Float) {
        for (i in 0 until count) {
            val angle = age * 0.9f + i * 0.15f * PI_F
            val distance = abs(i - 2)
            pose["segment$i"].yaw = cos(angle) * yawFactor * PI_F * (1 + distance)
            pose["segment$i"].x = sin(angle) * xFactor * PI_F * distance
        }
        if ("layer0" !in pose) return
        pose["layer0"].yaw = pose["segment2"].yaw
        pose["layer1"].yaw = pose["segment4"].yaw
        pose["layer1"].x = pose["segment4"].x
        pose["layer2"].yaw = pose["segment1"].yaw
        pose["layer2"].x = pose["segment1"].x
    }

    fun silverfish(pose: ModelPose, age: Float) = segments(pose, 7, age, 0.05f, 0.2f)
    fun endermite(pose: ModelPose, age: Float) = segments(pose, 4, age, 0.01f, 0.1f)

    /** Behavior 74: the slime size and squish scale (X and Z, Y) for size [size] and squish [q]; [contained] forces d to 0. */
    fun slimeScale(size: Float, q: Float, contained: Boolean = false): Vec3f {
        val d = if (contained) 0.0f else q / (size * 0.5f + 1.0f)
        val w = 1.0f / (d + 1.0f)
        return Vec3f(w * size, size / w, w * size)
    }

    /** Behavior 74: magma slice pivots. */
    fun magmaCube(pose: ModelPose, q: Float) {
        val squish = max(q, 0.0f)
        for (i in 0 until 8) pose["cube$i"].y = -(4 - i) * squish * 1.7f
    }

    /** Section 84: lid and head of a shulker with peek [p]; [headYaw] is current head yaw − 180 − current body yaw in degrees. */
    fun shulker(pose: ModelPose, p: Float, age: Float, headYaw: Float, headPitch: Float) {
        val b = (0.5f + p) * PI_F
        val q = -1.0f + sin(b)
        val lid = pose["lid"]
        lid.y = 16.0f + sin(b) * 8.0f + if (b > PI_F) sin(age * 0.1f) * 0.7f else 0.0f
        lid.yaw = if (p > 0.3f) q * q * q * q * PI_F / 8.0f else 0.0f
        head(pose, headYaw, headPitch)
    }

    /** Behaviors 140 and 141: tentacle pitches. */
    fun tentacles(pose: ModelPose, age: Float) {
        for (i in 0 until 9) pose["tentacle$i"].pitch = 0.2f * sin(age * 0.3f + i) + 0.4f
    }

    /** Behavior 141: tentacles and the body squeeze while wearing a body item. */
    fun happyGhast(pose: ModelPose, age: Float, equipped: Boolean) {
        tentacles(pose, age)
        if (!equipped) return
        val body = pose["body"]
        body.sx = 0.9375f; body.sy = 0.9375f; body.sz = 0.9375f
    }

    /** Behavior 142: head, body and tendril idle motion and the walk; [tendril] is the tendril amount. */
    fun warden(pose: ModelPose, headYaw: Float, headPitch: Float, age: Float, p: Float, s: Float, tendril: Float) {
        val head = pose["head"]
        val body = pose["body"]
        head(pose, headYaw, headPitch)
        head.roll += 0.06f * cos(0.1f * age)
        head.pitch += 0.06f * sin(0.1f * age)
        body.roll += 0.025f * sin(0.1f * age)
        body.pitch += 0.025f * cos(0.1f * age)
        val m = min(0.5f, 3.0f * s)
        val m2 = min(0.35f, m)
        val cos = cos(0.8662f * p)
        val sin = sin(0.8662f * p)
        head.roll += 0.3f * sin * m
        head.pitch += 1.2f * cos(0.8662f * p + PI_F / 2) * m2
        body.roll += 0.1f * sin * m
        body.pitch += 1.0f * cos * m2
        pose["left_leg"].pitch = 1.0f * cos * m
        pose["right_leg"].pitch = 1.0f * cos(0.8662f * p + PI_F) * m
        for ((name, x, pitch) in listOf(Triple("left_arm", 13.0f, -0.8f * cos * m), Triple("right_arm", -13.0f, -0.8f * sin * m))) {
            val arm = pose[name]
            arm.pitch = pitch
            arm.yaw = 0.0f; arm.roll = 0.0f
            arm.offset(x, -13.0f, 1.0f)
        }
        val tendrilPitch = tendril * cos(2.25f * age) * 0.1f * PI_F
        pose["left_tendril"].pitch = tendrilPitch
        pose["right_tendril"].pitch = -tendrilPitch
    }

    /** Behavior 72: the five emissive layers in draw order with their alphas; a layer at or below 0.00001 draws nothing. */
    fun wardenLayers(age: Float, tendril: Float, heart: Float) = listOf(
        WardenLayer.BIOLUMINESCENT to 1.0f,
        WardenLayer.PULSATING_SPOTS_1 to max(0.0f, cos(age * 0.045f) * 0.25f),
        WardenLayer.PULSATING_SPOTS_2 to max(0.0f, cos(age * 0.045f + PI_F) * 0.25f),
        WardenLayer.TENDRILS to tendril,
        WardenLayer.HEART to heart,
    )

    enum class WardenLayer(val texture: String, vararg val parts: String) {
        BIOLUMINESCENT("warden/warden_bioluminescent_layer", "head", "right_arm", "left_arm", "right_leg", "left_leg"),
        PULSATING_SPOTS_1("warden/warden_pulsating_spots_1", "body", "right_leg", "left_leg"),
        PULSATING_SPOTS_2("warden/warden_pulsating_spots_2", "body", "right_leg", "left_leg"),
        TENDRILS("warden/warden", "right_tendril", "left_tendril"),
        HEART("warden/warden_heart", "body"),
        ;
    }

    /** Behavior 66: the charged creeper's energy swirl U and V offset, the remainder keeping the sign of the age. */
    fun creeperSwirlOffset(age: Float) = (age * 0.01f) % 1.0f

    /** Behavior 106: the wind layer texture U offset. */
    fun breezeWindOffset(age: Float) = (age * 0.02f) % 1.0f

    /** Behavior 74: head angles and the twelve rod positions. */
    fun blaze(pose: ModelPose, headYaw: Float, headPitch: Float, age: Float) {
        head(pose, headYaw, headPitch)
        for (i in 0 until 12) {
            val position = MonsterMeshes.blazeRod(i, age)
            pose["rod$i"].offset(position[0], position[1], position[2])
        }
    }

    /** Behavior 113: wing rolls and tail pitches for the flap time. */
    fun phantom(pose: ModelPose, flap: Float) {
        val a = rad(flap * 7.448451f)
        val roll = rad(cos(a) * 16.0f)
        pose["left_wing_base"].roll = roll
        pose["left_wing_tip"].roll = roll
        pose["right_wing_base"].roll = -roll
        pose["right_wing_tip"].roll = -roll
        val tail = -rad(5.0f + cos(2 * a) * 5.0f)
        pose["tail_base"].pitch = tail
        pose["tail_tip"].pitch = tail
    }

    /** Behavior 105: head angles, spike pivots, tail yaws; [spikes] and [tail] are the interpolated spikes and tail animations. */
    fun guardian(pose: ModelPose, headYaw: Float, headPitch: Float, age: Float, spikes: Float, tail: Float) {
        head(pose, headYaw, headPitch)
        val w = (1.0f - spikes) * 0.55f
        for (i in 0 until 12) {
            val pivot = MonsterMeshes.guardianSpike(i, age, w)
            pose["spike$i"].offset(pivot[0], pivot[1], pivot[2])
        }
        val sway = sin(tail) * PI_F
        pose["tail0"].yaw = sway * 0.05f
        pose["tail1"].yaw = sway * 0.1f
        pose["tail2"].yaw = sway * 0.15f
    }

    /**
     * Behavior 105: the eye X in pixels from the horizontal view direction ([viewX], [viewZ]) and the horizontal
     * vector from the target's eye to the guardian's eye ([dx], [dz]).
     */
    fun guardianEyeX(viewX: Float, viewZ: Float, dx: Float, dz: Float): Float {
        val length = sqrt(dx * dx + dz * dz)
        val mx = if (length < 0.00001f) 0.0f else dx / length
        val mz = if (length < 0.00001f) 0.0f else dz / length
        val d = viewX * mz - viewZ * mx
        return 2.0f * sign(d) * sqrt(abs(d))
    }

    /** Behavior 105: the eye pivot for a look target, [above] when the target's eye is higher than the guardian's. */
    fun guardianEye(pose: ModelPose, eyeX: Float, above: Boolean) {
        val eye = pose["eye"]
        eye.x = eyeX
        eye.y = if (above) 0.0f else 1.0f
    }

    /** Behavior 80: [a] attack ticks, [stunned] stunned ticks and [roar] roar progress, all partial-tick adjusted. */
    fun ravager(pose: ModelPose, headYaw: Float, headPitch: Float, p: Float, v: Float, a: Float, stunned: Float, roar: Float) {
        val neck = pose["neck"]
        val mouth = pose["mouth"]
        if (a > 0.0f) {
            val w = (abs(a % 10.0f - 5.0f) - 2.5f) / 2.5f
            val slope = (1.0f + w) / 2.0f
            val position = slope * slope * slope * 12.0f
            neck.z = -6.5f + position
            neck.y = -7.0f - position * sin(neck.pitch)
            mouth.pitch = if (a > 5.0f) sin((-4.0f + a) / 4.0f) * PI_F * 0.4f else PI_F / 20.0f * sin(PI_F * a / 10.0f)
        } else {
            neck.offset(0.0f, -7.0f + sin(neck.pitch), 5.5f)
            neck.pitch = if (stunned > 0.0f) 0.21991149f else 0.0f
            if (stunned > 0.0f) {
                neck.x = sin(stunned / 40.0f * 10.0f) * 3.0f
                mouth.pitch = PI_F * 0.05f
            } else {
                mouth.pitch = PI_F * 0.01f
                if (roar > 0.0f) mouth.pitch = PI_F / 2.0f * sin(roar * PI_F * 0.25f)
            }
        }
        head(pose, headYaw, headPitch)
        val forward = 0.4f * v * cos(p * 0.6662f)
        val backward = 0.4f * v * cos(p * 0.6662f + PI_F)
        pose["right_hind_leg"].pitch = forward
        pose["left_front_leg"].pitch = forward
        pose["left_hind_leg"].pitch = backward
        pose["right_front_leg"].pitch = backward
    }

    /** Behavior 112: [right] and [left] tell whether the right and left hands hold an item. */
    fun vex(pose: ModelPose, headYaw: Float, headPitch: Float, age: Float, charging: Boolean, right: Boolean, left: Boolean) {
        head(pose, headYaw, headPitch)
        val bob = cos(rad(age * 5.5f)) * 0.1f
        val rightArm = pose["right_arm"]
        val leftArm = pose["left_arm"]
        rightArm.roll = PI_F / 5.0f + bob
        leftArm.roll = -(PI_F / 5.0f + bob)
        if (!charging) {
            pose["body"].pitch = PI_F / 20.0f
        } else {
            pose["body"].pitch = 0.0f
            val empty = !right && !left
            if (empty || right) rightArm.rotation(if (empty) -1.2217305f else 7.0f * PI_F / 6.0f, PI_F / 12.0f, -0.47123888f - bob)
            if (empty || left) leftArm.rotation(if (empty) -1.2217305f else 7.0f * PI_F / 6.0f, -PI_F / 12.0f, 0.47123888f + bob)
        }
        val wing = 1.0995574f + cos(rad(age * 45.836624f)) * rad(16.2f)
        val leftWing = pose["left_wing"]
        val rightWing = pose["right_wing"]
        leftWing.yaw = wing
        rightWing.yaw = -wing
        leftWing.pitch = 0.47123888f
        rightWing.pitch = 0.47123888f
        leftWing.roll = -0.47123888f
        rightWing.roll = 0.47123888f
    }
}
