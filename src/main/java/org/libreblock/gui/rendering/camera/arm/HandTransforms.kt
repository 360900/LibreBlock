/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/** First-person hand and held item poses of spec rendering/camera, rules 46 and 54 to 62; [s] is +1 for the right arm and -1 for the left. */
object HandTransforms {
    private const val PI_F = PI.toFloat()

    private fun sin(value: Float) = SineTable.sin(value.toDouble())
    private fun cos(value: Float) = SineTable.cos(value.toDouble())

    private fun MMat4f.rotateX(degrees: Float) = rotateXAssign(degrees.rad)
    private fun MMat4f.rotateY(degrees: Float) = rotateYAssign(degrees.rad)
    private fun MMat4f.rotateZ(degrees: Float) = rotateZAssign(degrees.rad)

    /** rendering/entity-models edge case 9: the arm part at rest, rolled +0.1 (right) or −0.1 (left) about its pivot (∓5, 2, 0) pixels. */
    fun armRoll(matrix: MMat4f, s: Float) {
        matrix.translateAssign(s * -5.0f / 16.0f, 2.0f / 16.0f, 0.0f)
        matrix.rotateZAssign(s * 0.1f)
        matrix.translateAssign(s * 5.0f / 16.0f, -2.0f / 16.0f, 0.0f)
    }

    /** Rule 46, everything before drawing the arm part. */
    fun arm(matrix: MMat4f, s: Float, swing: SwingTypes?, a: Float, v: Float) {
        val whack = if (swing == SwingTypes.WHACK) a else 0.0f
        val root = sqrt(whack)
        matrix.translateAssign(s * (-0.3f * sin(root * PI_F) + 0.64000005f), 0.4f * sin(root * PI_F * 2.0f) - 0.6f - 0.6f * v, -0.4f * sin(whack * PI_F) - 0.71999997f)
        matrix.rotateY(s * 45.0f)
        when (swing) {
            SwingTypes.WHACK -> {
                matrix.rotateY(s * sin(sqrt(a) * PI_F) * 70.0f)
                matrix.rotateZ(s * sin(a * a * PI_F) * -20.0f)
            }

            SwingTypes.STAB -> SpearAnimation.firstPersonAttack(matrix, s, a, 0.0f, true)
            else -> Unit
        }
        matrix.translateAssign(-s, 3.6f, 3.5f)
        matrix.rotateZ(s * 120.0f)
        matrix.rotateX(200.0f)
        matrix.rotateY(s * -135.0f)
        matrix.translateAssign(s * 5.6f, 0.0f, 0.0f)
    }

    /** The auto-spin pose replaces the held item unless it is in use; a crossbow never takes it (entity/combat-visuals 20). */
    fun spinPose(crossbow: Boolean, using: Boolean, riptide: Boolean) = riptide && !using && !crossbow

    /** Rule 54. */
    fun itemArm(matrix: MMat4f, s: Float, v: Float) {
        matrix.translateAssign(s * 0.56f, -0.52f - v * 0.6f, -0.72f)
    }

    /** Rule 55. */
    fun itemSwing(matrix: MMat4f, s: Float, swing: SwingTypes?, a: Float) {
        when (swing) {
            SwingTypes.WHACK -> whack(matrix, s, a)
            SwingTypes.STAB -> SpearAnimation.firstPersonAttack(matrix, s, a, 0.0f, true)
            else -> Unit
        }
    }

    fun whack(matrix: MMat4f, s: Float, a: Float) {
        val root = sin(sqrt(a) * PI_F)
        matrix.translateAssign(s * (-0.4f * root), 0.2f * sin(sqrt(a) * PI_F * 2.0f), -0.2f * sin(a * PI_F))
        matrix.rotateY(s * (45.0f + sin(a * a * PI_F) * -20.0f))
        matrix.rotateZ(s * root * -20.0f)
        matrix.rotateX(root * -80.0f)
        matrix.rotateY(s * -45.0f)
    }

    /** Rule 56, a crossbow being charged; [t] is the use time of rule 58. */
    fun crossbowCharge(matrix: MMat4f, s: Float, t: Float, chargeTicks: Int) {
        matrix.translateAssign(s * -0.4785682f, -0.094387f, 0.05731531f)
        matrix.rotateX(-11.935f)
        matrix.rotateY(s * 65.3f)
        matrix.rotateZ(s * -9.785f)
        draw(matrix, s, t, minOf(PerItemPredictions.chargeFraction(t, chargeTicks), 1.0f), 0.04f)
    }

    fun crossbowCharged(matrix: MMat4f, s: Float) {
        matrix.translateAssign(s * -0.641864f, 0.0f, 0.0f)
        matrix.rotateY(s * 10.0f)
    }

    /** Rule 59; [remaining] is R - pt + 1. */
    fun eat(matrix: MMat4f, s: Float, remaining: Float, duration: Int, v: Float) {
        val ratio = remaining / duration
        if (ratio < 0.8f) matrix.translateAssign(0.0f, abs(cos(remaining / 4.0f * PI_F) * 0.1f), 0.0f)
        val j = (1.0 - ratio.toDouble().pow(27.0)).toFloat()
        matrix.translateAssign(j * 0.6f * s, j * -0.5f, 0.0f)
        matrix.rotateY(s * j * 90.0f)
        matrix.rotateX(j * 10.0f)
        matrix.rotateZ(s * j * 30.0f)
        itemArm(matrix, s, v)
    }

    /** Rule 60. */
    fun block(matrix: MMat4f, s: Float, shield: Boolean) {
        if (shield) return
        matrix.translateAssign(s * -0.14142136f, 0.08f, 0.14142136f)
        matrix.rotateX(-102.25f)
        matrix.rotateY(s * 13.365f)
        matrix.rotateZ(s * 78.05f)
    }

    fun bowProgress(t: Float): Float {
        val p = t / 20.0f
        return minOf((p * p + p * 2.0f) / 3.0f, 1.0f)
    }

    /** Rule 61. */
    fun bow(matrix: MMat4f, s: Float, t: Float) {
        matrix.translateAssign(s * -0.2785682f, 0.18344387f, 0.15731531f)
        matrix.rotateX(-13.935f)
        matrix.rotateY(s * 35.3f)
        matrix.rotateZ(s * -9.785f)
        draw(matrix, s, t, bowProgress(t), 0.04f)
    }

    fun trident(matrix: MMat4f, s: Float, t: Float) {
        matrix.translateAssign(s * -0.5f, 0.7f, 0.1f)
        matrix.rotateX(-55.0f)
        matrix.rotateY(s * 35.3f)
        matrix.rotateZ(s * -9.785f)
        draw(matrix, s, t, minOf(t / 10.0f, 1.0f), 0.2f)
    }

    fun draw(matrix: MMat4f, s: Float, t: Float, p: Float, depth: Float) {
        if (p > 0.1f) matrix.translateAssign(0.0f, sin((t - 0.1f) * 1.3f) * (p - 0.1f) * 0.004f, 0.0f)
        matrix.translateAssign(0.0f, 0.0f, p * depth)
        matrix.scaleAssign(1.0f, 1.0f, 1.0f + p * 0.2f)
        matrix.rotateY(s * -45.0f)
    }

    fun brushAngle(remaining: Int, partial: Float): Float {
        val delta = (remaining % 10) - partial + 1.0f
        val f = 1.0f - delta / 10.0f
        return -15.0f + 75.0f * cos(f * 2.0f * PI_F)
    }

    /** Rule 62. */
    fun brush(matrix: MMat4f, right: Boolean, angle: Float) {
        if (right) {
            matrix.translateAssign(-0.25f, 0.22f, 0.35f)
            matrix.rotateX(-80.0f)
            matrix.rotateY(90.0f)
            matrix.rotateZ(0.0f)
            matrix.rotateX(angle)
        } else {
            matrix.translateAssign(0.1f, 0.83f, 0.35f)
            matrix.rotateX(-80.0f)
            matrix.rotateY(-90.0f)
            matrix.rotateX(angle)
            matrix.translateAssign(-0.3f, 0.22f, 0.35f)
        }
    }

    fun spinAttack(matrix: MMat4f, s: Float, v: Float) {
        itemArm(matrix, s, v)
        matrix.translateAssign(s * -0.4f, 0.8f, 0.3f)
        matrix.rotateY(s * 65.0f)
        matrix.rotateZ(s * -85.0f)
    }

    /** Spec rendering/items rule 26 for the first-person contexts. */
    fun display(matrix: MMat4f, left: Boolean, rotation: FloatArray, translation: FloatArray, scale: FloatArray) {
        val sign = if (left) -1.0f else 1.0f
        matrix.translateAssign(translation[0] * sign, translation[1], translation[2])
        matrix.rotateX(rotation[0])
        matrix.rotateY(rotation[1] * sign)
        matrix.rotateZ(rotation[2] * sign)
        matrix.scaleAssign(scale[0], scale[1], scale[2])
        matrix.translateAssign(-0.5f, -0.5f, -0.5f)
    }
}
