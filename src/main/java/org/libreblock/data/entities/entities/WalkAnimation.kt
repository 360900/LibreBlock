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

package org.libreblock.data.entities.entities

import kotlin.math.min

/** Walk (limb swing) animation of entity/client-entities, behaviors 31 to 34. */
class WalkAnimation {
    var oldSpeed = 0.0f
        private set
    var speed = 0.0f
        private set
    var position = 0.0f
        private set
    var scale = 1.0f
        private set

    /** A not-a-number [target] sticks: only [stop] or a new entity repairs it. */
    fun update(target: Float, factor: Float, scale: Float) {
        oldSpeed = speed
        speed += (target - speed) * factor
        position += speed
        this.scale = scale
    }

    fun stop() {
        oldSpeed = 0.0f
        speed = 0.0f
        position = 0.0f
    }

    fun hurt() {
        speed = DAMAGE_SPEED
    }

    fun speed(partial: Float) = min(oldSpeed + partial * (speed - oldSpeed), 1.0f)

    fun position(partial: Float) = (position - speed * (1.0f - partial)) * scale

    val isMoving get() = speed > MOVING_THRESHOLD

    companion object {
        const val DAMAGE_SPEED = 1.5f
        const val MOVING_THRESHOLD = 1.0E-5f
    }
}
