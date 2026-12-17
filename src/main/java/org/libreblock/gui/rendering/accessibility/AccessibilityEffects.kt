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

package org.libreblock.gui.rendering.accessibility

import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import kotlin.math.floor
import kotlin.math.sqrt

/** Accessibility option formulas of ui/social-accessibility 3 not owned by another renderer. */
object AccessibilityEffects {

    /** Darkness effect scale and FOV effects store the square of the slider position. */
    fun quadratic(slider: Double) = slider * slider

    fun quadraticSlider(value: Double) = sqrt(value)

    /** "Off" at 0, else the whole percent; null stands for "Off". */
    fun percent(value: Float): Int? = if (value == 0.0f) null else floor(value * 100.0f).toInt()

    /** The green nausea overlay strength (3.8), or 0 when it is not drawn. */
    fun nauseaOverlay(portal: Float, nausea: Float, scale: Float) = if (portal == 0.0f && nausea > 0.0f && scale < 1.0f) HudSpec.nauseaStrength(nausea, scale) else 0.0f

    // rotate with minecart (3.11)

    fun wrapDegrees(value: Float): Float {
        var wrapped = value % 360.0f
        if (wrapped >= 180.0f) wrapped -= 360.0f
        if (wrapped < -180.0f) wrapped += 360.0f
        return wrapped
    }

    class MinecartRotation(var cart: Float = 0.0f, var player: Float = 0.0f) {

        fun mount() {
            player = cart
        }

        fun tick(yawBefore: Float, yawAfter: Float, moved: Double) {
            val delta = (yawAfter - yawBefore) % 360.0f
            if (moved > 0.01) cart = (cart + delta) % 360.0f
        }

        /** Positions the rider and returns its new yaw. */
        fun position(yaw: Float): Float {
            val target = player + 0.5f * wrapDegrees(cart - player)
            val result = yaw - (target - player)
            player = target
            return result
        }
    }
}
