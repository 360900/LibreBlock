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

package org.libreblock.data.entities.entities.animation

import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.interpolation.EntityAngles

/** Wing flap state of chickens and parrots (entity/mob-client-ticks 43). */
class FlapAnimation {
    var flap = 0.0f
        private set
    var oldFlap = 0.0f
        private set
    var speed = 0.0f
        private set
    var oldSpeed = 0.0f
        private set
    private var flapping = 0.0f

    /** Flap angle progress interpolated from the previous to the current tick by [partial]. */
    fun flapAt(partial: Float) = EntityAngles.lerp(partial, oldFlap, flap)

    /** Flap speed interpolated from the previous to the current tick by [partial]. */
    fun speedAt(partial: Float) = EntityAngles.lerp(partial, oldSpeed, speed)

    fun tick(entity: LivingEntity, airborne: Boolean) {
        oldFlap = flap
        oldSpeed = speed
        speed = (speed + (if (airborne) 4 else -1) * 0.3f).coerceIn(0.0f, 1.0f)
        val grounded = entity.physics.onGround
        if (!grounded && flapping < 1.0f) flapping = 1.0f
        flapping *= 0.9f
        val velocity = entity.physics.velocity
        if (!grounded && velocity.y < 0.0) velocity.y *= 0.6
        flap += flapping * 2.0f
    }
}
