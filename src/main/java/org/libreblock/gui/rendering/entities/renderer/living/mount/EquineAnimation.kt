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

package org.libreblock.gui.rendering.entities.renderer.living.mount

import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.lerp
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.cos
import org.libreblock.gui.rendering.entities.model.code.sin
import kotlin.math.PI
import kotlin.math.max

/** Behavior 124: the equine animation of every equine mesh. */
object EquineAnimation {
    private const val PI_F = PI.toFloat()

    /** Mesh form constants: front leg lift (Ys, Zs), stand leg pitches X0 and A, tail offset T. */
    enum class Form(val ys: Float, val zs: Float, val x0: Float, val a: Float, val tail: Float) {
        ADULT(12.0f, 4.0f, -PI_F / 3, PI_F / 12, 0.0f),
        BABY_HORSE(4.0f, 0.0f, -PI_F / 3, PI_F / 12, -PI_F / 2),
        BABY_DONKEY(1.0f, 0.5f, 0.0f, PI_F / 3, -PI_F / 4),
    }

    class Input(
        var walkPosition: Float = 0.0f,
        var walkSpeed: Float = 0.0f,
        var age: Float = 0.0f,
        /** Render yaw and pitch in degrees. */
        var headYaw: Float = 0.0f,
        var headPitch: Float = 0.0f,
        var eating: Float = 0.0f,
        var standing: Float = 0.0f,
        var feeding: Float = 0.0f,
        var inWater: Boolean = false,
        var tailAnimating: Boolean = false,
        var ageScale: Float = 1.0f,
    )

    fun animate(pose: ModelPose, form: Form, input: Input): Unit = with(input) {
        val p = walkPosition
        val v = walkSpeed
        val e = eating
        val s = standing
        val f = feeding
        val y = rad(headYaw.coerceIn(-20.0f, 20.0f))
        val h = rad(headPitch) + if (v > 0.2f) cos(0.8f * p) * 0.15f * v else 0.0f
        val w = if (inWater) 0.2f else 1.0f
        val l = cos(w * p * 0.6662f + PI_F)
        val m = 1.0f - max(s, e)

        val head = pose["head_parts"]
        head.pitch = pitchOf(s, e, m, f, h)
        head.yaw = s * y + m * y
        when (form) {
            Form.ADULT -> head.y += lerp(e, lerp(s, 0.0f, -8.0f), 7.0f)
            Form.BABY_HORSE -> head.y += lerp(e, lerp(s, 0.0f, -2.0f), 2.0f)
            Form.BABY_DONKEY -> head.y = lerp(e, head.y, -1.2f)
        }
        head.z = lerp(s, head.z, if (form == Form.BABY_DONKEY) -3.6f else -4.0f)

        val body = pose["body"]
        body.pitch = s * (-PI_F / 4) + (1.0f - s) * body.pitch

        val leftFront = pose["left_front_leg"]
        val rightFront = pose["right_front_leg"]
        val leftHind = pose["left_hind_leg"]
        val rightHind = pose["right_hind_leg"]
        leftFront.y -= form.ys * s
        leftFront.z += form.zs * s
        rightFront.y = leftFront.y
        rightFront.z = leftFront.z

        val b = cos(0.6f * age + PI_F)
        leftFront.pitch = (form.x0 + b) * s + 0.8f * l * v * (1.0f - s)
        rightFront.pitch = (form.x0 - b) * s - 0.8f * l * v * (1.0f - s)
        leftHind.pitch = form.a * s - 0.5f * l * v * (1.0f - s)
        rightHind.pitch = form.a * s + 0.5f * l * v * (1.0f - s)

        if (form == Form.BABY_DONKEY) {
            leftHind.y = lerp(s, leftHind.y, -0.3f)
            rightHind.y = lerp(s, leftHind.y, -0.3f)
        }

        val tail = pose["tail"]
        tail.pitch = form.tail + PI_F / 6 + 0.75f * v
        tail.y += v * ageScale
        tail.z += 2.0f * v * ageScale
        tail.yaw = if (tailAnimating) cos(0.7f * age) else 0.0f

        if (form == Form.BABY_DONKEY) head.pitch = pitchOf(s, e, m, f, -PI_F / 6, PI_F / 2)
    }

    private fun Input.pitchOf(s: Float, e: Float, m: Float, f: Float, h: Float, eat: Float = 2.1816616f) =
        s * (PI_F / 12 + h) + e * (eat + 0.05f * sin(age)) + m * (PI_F / 6 + h + 0.05f * f * sin(age))
}
