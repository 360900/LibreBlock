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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.deg
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The spear animation of rendering/entity-models behavior 154. */
object SpearAnimation {
    private const val PI_F = PI.toFloat()
    private const val C2 = 2.5949094f

    fun inverseLerp(time: Float, a: Float, b: Float) = ((time - a) / (b - a)).coerceIn(0.0f, 1.0f)

    fun quadraticIn(x: Float) = x * x
    fun outBack(x: Float) = 1.0f + 2.70158f * (x - 1.0f).pow(3) + 1.70158f * (x - 1.0f).pow(2)
    fun inOutSine(x: Float) = -(cos(PI_F * x) - 1.0f) / 2.0f
    fun inOutExpo(x: Float) = when {
        x <= 0.0f -> 0.0f
        x >= 1.0f -> 1.0f
        x < 0.5f -> 2.0f.pow(20.0f * x - 10.0f) / 2.0f
        else -> (2.0f - 2.0f.pow(-20.0f * x + 10.0f)) / 2.0f
    }

    fun outCubic(x: Float) = 1.0f - (1.0f - x).pow(3)
    fun inOutElastic(x: Float): Float {
        if (x <= 0.0f) return 0.0f
        if (x >= 1.0f) return 1.0f
        val wave = sin((20.0f * x - 11.125f) * PI_F * 4.0f / 9.0f)
        return if (x < 0.5f) -2.0f.pow(20.0f * x - 10.0f) * wave / 2.0f else 2.0f.pow(-20.0f * x + 10.0f) * wave / 2.0f + 1.0f
    }

    fun outCirc(x: Float) = sqrt(1.0f - (x - 1.0f) * (x - 1.0f))
    fun inCirc(x: Float) = 1.0f - sqrt(1.0f - x * x)
    fun outQuart(x: Float) = 1.0f - (1.0f - x).pow(4)
    fun inOutBack(x: Float): Float {
        if (x < 0.5f) return 4.0f * x * x * (7.189819f * x - C2) / 2.0f
        val d = 2.0f * x - 2.0f
        return (d * d * ((C2 + 1.0f) * d + C2) + 2.0f) / 2.0f
    }

    /** Kinetic weapon timing: delay ticks and the optional maximum durations of the dismount, knockback and damage conditions. */
    class Kinetic(val delay: Float, val dismount: Float? = null, val knockback: Float? = null, val damage: Float? = null, val forward: Float = 0.0f)

    fun kinetic(data: ItemData.KineticWeapon) = Kinetic(
        delay = data.delay.toFloat(),
        dismount = data.dismount?.toFloat(),
        knockback = data.knockback?.toFloat(),
        damage = data.damage?.toFloat(),
        forward = data.forward,
    )

    /** The use parameters derived from the used or held ticks. */
    class Use(val kinetic: Kinetic, val ticks: Float) {
        val raise = inverseLerp(ticks, 0.0f, kinetic.delay)
        val raiseStart = inverseLerp(raise, 0.0f, 0.5f)
        val raiseMiddle = inverseLerp(raise, 0.5f, 0.8f)
        val raiseEnd = inverseLerp(raise, 0.8f, 1.0f)
        private val finishSwaying = (kinetic.dismount ?: 0.0f) + kinetic.delay
        private val finishLowering = (kinetic.knockback ?: 0.0f) + kinetic.delay
        private val finishBack = (kinetic.damage ?: 0.0f) + kinetic.delay
        val sway = inverseLerp(ticks, finishSwaying - 20.0f, finishSwaying)
        val lower = outCubic(inOutElastic(inverseLerp(ticks - 20.0f, finishLowering - 40.0f, finishLowering)))
        val back = inverseLerp(ticks, finishBack - 5.0f, finishBack)
        val intensity = 2.0f * outCirc(sway) - 2.0f * inCirc(back)
        val slow = sin(ticks * 19.0f * PI_F / 180.0f) * intensity
        val fast = sin(ticks * 30.0f * PI_F / 180.0f) * intensity
    }

    /** The spear arm pose for the holding arm with side sign [side]; [use] when the use rule applies. */
    fun arm(part: ModelPose.Part, side: Float, headYaw: Float, headPitch: Float, lowered: Boolean, use: Use?) {
        part.yaw = rad(deg(-0.1f * side + headYaw).coerceIn(-60.0f, 60.0f))
        part.pitch = rad(deg(-PI_F / 2.0f + headPitch + 0.8f - if (lowered) 0.9599311f else 0.0f).coerceIn(-120.0f, 30.0f))
        use ?: return
        val degree = PI_F / 180.0f
        part.yaw += -side * use.fast * degree * use.intensity
        part.roll += -side * use.slow * degree * use.intensity * 0.5f
        part.pitch += degree * (-40.0f * use.raiseStart + 30.0f * use.raiseMiddle - 20.0f * use.raiseEnd + 20.0f * use.lower + 10.0f * use.back + 0.6f * use.slow * use.intensity)
    }

    fun prepare(animation: Float) = inOutSine(inverseLerp(animation, 0.0f, 0.05f))
    fun attack(animation: Float) = quadraticIn(inverseLerp(animation, 0.05f, 0.2f))
    fun retract(animation: Float) = inOutExpo(inverseLerp(animation, 0.4f, 1.0f))

    /** The stab swing: after behavior 23, undo the body yaw on the arms and add the stab pitch to the swinging arm. */
    fun stab(pose: ModelPose, swinging: ModelPose.Part, animation: Float) {
        val yaw = pose["body"].yaw
        pose["right_arm"].yaw -= yaw
        pose["left_arm"].yaw -= yaw
        pose["left_arm"].pitch -= yaw
        swinging.pitch += PI_F / 180.0f * (90.0f * prepare(animation) - 120.0f * attack(animation) + 30.0f * retract(animation))
    }

    /** The spear use item pose applied to the held item transform; [side] is +1 for the right hand. */
    fun useItem(matrix: MMat4f, kinetic: Kinetic, held: Float, side: Float, animation: Float, sinceHit: Float) {
        val use = Use(kinetic, held)
        val attack = attack(animation)
        val retract = retract(animation)
        val raise = 1.0f - outBack(1.0f - use.raise)
        val hit = 0.4f * (outQuart(inverseLerp(sinceHit, 1.0f, 3.0f)) - inOutSine(inverseLerp(sinceHit, 3.0f, 10.0f)))
        matrix.translateAssign(Vec3f(0.0f, -0.4f * hit, -kinetic.forward * (raise - use.back) + hit))
        rotateAround(matrix, Vec3f(0.0f, -0.03125f, 0.125f)) { it.rotateXAssign(-rad(70.0f * (use.raise - use.back) - 40.0f * (attack - retract))) }
        rotateAround(matrix, Vec3f(0.0f, 0.0f, 0.125f)) { it.rotateYAssign(rad(side * 90.0f * (use.raise - use.sway + 3.0f * retract + attack))) }
    }

    /** The third-person item of a stab swing on that arm. */
    fun stabItem(matrix: MMat4f, animation: Float, forward: Float) {
        val attack = attack(animation)
        val retract = retract(animation)
        rotateAround(matrix, Vec3f(0.0f, -0.125f, 0.125f)) { it.rotateXAssign(-rad(70.0f * (attack - retract))) }
        matrix.translateAssign(Vec3f(0.0f, forward * (attack - retract), 0.0f))
    }

    private fun rotateAround(matrix: MMat4f, point: Vec3f, rotate: (MMat4f) -> Unit) {
        matrix.translateAssign(point)
        rotate(matrix)
        matrix.translateAssign(-point)
    }
}
