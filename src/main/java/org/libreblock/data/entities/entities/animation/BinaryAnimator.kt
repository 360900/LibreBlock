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

import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.physics.VanillaMath

/** Binary transition animator (entity/mob-client-ticks, Notation). */
class BinaryAnimator(val length: Int, val ease: (Float) -> Float = ::inOutSine) {
    var ticks = 0
        private set
    var oldTicks = 0
        private set

    fun tick(active: Boolean) {
        oldTicks = ticks
        if (active) {
            if (ticks < length) ticks++
        } else if (ticks > 0) ticks--
    }

    fun factor(partial: Float) = ease(EntityAngles.lerp(partial, oldTicks.toFloat(), ticks.toFloat()) / length)

    companion object {
        fun inOutSine(x: Float) = -(VanillaMath.cos(VanillaMath.PI * x) - 1.0f) / 2.0f
    }
}
