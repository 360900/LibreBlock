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

package org.libreblock.data.entities.interpolation

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.interpolation.EntityAngles.lerp
import org.libreblock.data.entities.interpolation.EntityAngles.lerpAngle

/** Linear handler (behaviors 6 and 7): the remaining distance divided evenly over the remaining steps. */
open class LinearInterpolator(entity: Entity, steps: Int = DEFAULT_STEPS) : EntityInterpolator(entity) {
    override val steps: Int = steps

    override var targetPosition = Vec3d.EMPTY
        protected set
    override var targetYaw = 0.0f
        protected set
    override var targetPitch = 0.0f
        protected set
    var remaining = 0
        private set

    override val interpolating get() = remaining > 0

    override fun start(path: InterpolationPath, yaw: Float, pitch: Float) {
        targetPosition = path.end
        targetYaw = yaw
        targetPitch = pitch
        remaining = steps
    }

    override fun step(speed: Float) {
        if (remaining <= 0) return
        val physics = entity.physics
        val delta = 1.0 / remaining
        val rotation = physics.rotation
        physics.forceTeleport(lerp(delta, physics.position, targetPosition))
        physics.setRotation(lerpAngle(delta, rotation.yaw.toDouble(), targetYaw.toDouble()).toFloat(), lerp(delta, rotation.pitch.toDouble(), targetPitch.toDouble()).toFloat())
        remaining--
    }

    override fun shift(delta: Vec3d) {
        targetPosition += delta
    }

    override fun rotate(yaw: Float, pitch: Float) {
        targetYaw += yaw
        targetPitch += pitch
    }

    override fun cancel() {
        remaining = 0
    }

    companion object {
        const val DEFAULT_STEPS = 3
    }
}
