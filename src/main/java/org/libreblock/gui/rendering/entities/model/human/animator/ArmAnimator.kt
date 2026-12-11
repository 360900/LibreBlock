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

package org.libreblock.gui.rendering.entities.model.human.animator

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.math.MathConstants.PIf
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.gui.rendering.camera.arm.SpearAnimation
import org.libreblock.gui.rendering.entities.model.human.HumanModel
import org.libreblock.gui.rendering.skeletal.instance.TransformInstance
import org.libreblock.util.math.SineTable
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class ArmAnimator(
    val model: HumanModel<*>,
    val left: TransformInstance,
    val right: TransformInstance,
) {
    private var swinging = FloatArray(Arms.VALUES.size) { Float.NaN }

    fun update(delta: Duration) {
        apply()
        for ((arm, progress) in swinging.withIndex()) {
            if (progress.isNaN()) continue
            swinging[arm] += (delta / 0.2.seconds).toFloat()
            if (swinging[arm] >= 1.0f) {
                swinging[arm] = Float.NaN
            }
        }
    }

    private fun apply() {
        val angle = model.speedAnimator.getAngle(MAX_ANGLE).rad

        apply(Arms.LEFT, angle)
        apply(Arms.RIGHT, -angle)
    }

    private fun apply(arm: Arms, walking: Float) {
        val transform = this[arm]
        val entity = model.renderer.entity as? LivingEntity
        val player = entity as? PlayerEntity
        val hand = if (player != null) {
            if (arm == player.mainArm) Hands.MAIN else Hands.OFF
        } else {
            if (arm == Arms.RIGHT) Hands.MAIN else Hands.OFF
        }
        val activeSwing = entity?.swing?.active
        val swingProgress = if (activeSwing != null && activeSwing.hand == hand && activeSwing.type != SwingTypes.NONE) {
            entity.swing.value(0.0f)
        } else {
            swinging[arm.ordinal]
        }

        transform.matrix.translateAssign(transform.pivot)

        val headPitch = (entity?.physics?.rotation?.pitch ?: 0.0f).rad
        val pose = player?.armPose(hand)
        if (pose == PlayerEntity.ArmPose.BLOCK) {
            val xRot = walking * 0.5f - 0.9424779f + headPitch.coerceIn(-BLOCK_PITCH, 0.43633232f)
            val yRot = if (arm == Arms.RIGHT) (-30.0f).rad else 30.0f.rad
            transform.matrix.rotateRadAssign(Vec3f(xRot, yRot, 0.0f))
        } else if (swingProgress.isNaN() || (activeSwing != null && activeSwing.type == SwingTypes.NONE)) {
            transform.matrix.rotateXAssign(walking)
        } else {
            val swing = SpearAnimation.outQuart(swingProgress.coerceIn(0.0f, 1.0f))
            val sinQuart = SineTable.sin((swing * PIf).toDouble())
            val sinProg = SineTable.sin((swingProgress * PIf).toDouble())
            val x = walking - (sinQuart * 1.2f + sinProg * -(headPitch - 0.7f) * 0.75f)
            val y = SineTable.sin((sqrt(swingProgress) * PIf * 2.0f).toDouble()) * 0.4f * (if (arm == Arms.RIGHT) 1.0f else -1.0f)
            val z = sinProg * -0.4f
            transform.matrix.rotateRadAssign(Vec3f(x, y, z))
        }
        transform.matrix.translateAssign(transform.nPivot)
    }

    private operator fun get(arm: Arms) = when (arm) {
        Arms.LEFT -> left
        Arms.RIGHT -> right
    }


    fun swing(arm: Arms) {
        if (!swinging[arm.ordinal].isNaN()) return
        swinging[arm.ordinal] = 0.0f
    }

    /** The swing value of [arm], 0 to 1, or 0 while it does not swing. */
    fun progress(arm: Arms) = swinging[arm.ordinal].takeUnless { it.isNaN() } ?: 0.0f

    private companion object {
        const val MAX_ANGLE = 40.0f
        const val BLOCK_PITCH = 4.0f * PIf / 9.0f
    }
}
