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
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.cos
import kotlin.math.PI
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Behavior 59: the standard quadruped animation and shared helpers of the quadruped group. */
object QuadrupedAnimation {
    val PI_F = PI.toFloat()
    const val RATE = 0.6662f
    const val AMPLITUDE = 1.4f

    /** Head pitch and yaw from the render angles (degrees). */
    fun head(pose: ModelPose, headYaw: Float, headPitch: Float, part: String = "head") {
        val head = pose[part]
        head.pitch = rad(headPitch)
        head.yaw = rad(headYaw)
    }

    /** Right hind and left front by cos(0.6662 p) × 1.4 v, left hind and right front with π added. */
    fun legs(pose: ModelPose, position: Float, speed: Float) {
        val a = cos(position * RATE) * AMPLITUDE * speed
        val b = cos(position * RATE + PI_F) * AMPLITUDE * speed
        pose["right_hind_leg"].pitch = a
        pose["left_front_leg"].pitch = a
        pose["left_hind_leg"].pitch = b
        pose["right_front_leg"].pitch = b
    }

    fun animate(pose: ModelPose, headYaw: Float, headPitch: Float, position: Float, speed: Float) {
        head(pose, headYaw, headPitch)
        legs(pose, position, speed)
    }
}

/** A per-entity value interpolated from its previous to its current tick value. */
class Smoothed(var current: Float = 0.0f) {
    var previous = current

    fun save() {
        previous = current
    }

    operator fun get(partial: Float) = previous + partial * (current - previous)
}

/** A quadruped-group renderer that runs [tick] once per elapsed client tick before the frame is extracted. */
abstract class QuadrupedRenderer<E : LivingEntity>(renderer: EntitiesRenderer, entity: E) : LivingModelRenderer<E>(renderer, entity) {
    private var lastAge = -1

    /** One client tick of the renderer's own per-entity state. */
    protected open fun tick() = Unit

    /** Transforms applied after the living-entity rotation chain. */
    protected open fun afterRotations(matrix: MMat4f) = Unit

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        super.rotations(matrix, placement)
        afterRotations(matrix)
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        val age = entity.age
        if (lastAge >= 0) repeat((age - lastAge).coerceIn(0, 20)) { tick() }
        lastAge = age
        super.update(time, delta)
    }
}
