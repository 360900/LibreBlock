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


package org.libreblock.gui.rendering.camera.fov

import kotlin.math.min

/** Field of view of spec rendering/camera, rules 21 to 25. */
object FieldOfView {
    const val SMOOTHING = 0.5f
    const val MIN_MODIFIER = 0.1f
    const val MAX_MODIFIER = 1.5f
    const val HAND = 70.0f
    const val PANORAMIC = 90.0f
    const val FLYING = 1.1f
    const val BOW_ZOOM = 0.15f
    const val SPYGLASS = 0.1f
    const val FLUID = 0.85714287f

    fun lerp(t: Float, a: Float, b: Float) = a + t * (b - a)

    /** The value outlives sessions, so a [target] that is not a number (a server's NaN walking speed) must not enter it. */
    fun smooth(current: Float, target: Float) = (if (target.isNaN()) current else current + (target - current) * SMOOTHING).coerceIn(MIN_MODIFIER, MAX_MODIFIER)

    /** Rule 23; [bowTicks] is the ticks a bow has been used, or null when not drawing a bow. */
    fun playerModifier(flying: Boolean, walkingSpeed: Float, movementSpeed: Float, bowTicks: Int?, scoping: Boolean, effects: Float): Float {
        var modifier = 1.0f
        if (flying) modifier *= FLYING
        if (walkingSpeed != 0.0f) modifier *= ((movementSpeed / walkingSpeed) + 1.0f) / 2.0f
        if (bowTicks != null) {
            val draw = min(bowTicks / 20.0f, 1.0f)
            modifier *= 1.0f - draw * draw * BOW_ZOOM
        } else if (scoping) {
            return SPYGLASS
        }
        return lerp(effects, 1.0f, modifier)
    }

    /** Rule 22 then 24, in degrees; [deathTicks] is null when the camera entity is not dead or dying. */
    fun world(option: Float, modifier: Float, effects: Float, deathTicks: Float?, fluid: Boolean): Float {
        return apply(option * modifier, effects, deathTicks, fluid)
    }

    fun apply(fov: Float, effects: Float, deathTicks: Float?, fluid: Boolean): Float {
        var value = fov
        if (deathTicks != null) {
            val t = min(deathTicks, 20.0f)
            value /= lerp(effects, 1.0f, (1.0f - 500.0f / (t + 500.0f)) * 2.0f + 1.0f)
        }
        if (fluid) value *= lerp(effects, 1.0f, FLUID)
        return value
    }
}
