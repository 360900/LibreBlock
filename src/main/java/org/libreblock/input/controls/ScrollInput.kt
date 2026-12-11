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

package org.libreblock.input.controls

import org.libreblock.data.container.types.PlayerInventory
import java.util.*
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sign

/**
 * Scroll wheel handling in the world (spec ui/controls, scroll wheel)
 */
class ScrollInput {
    private var x = 0.0
    private var y = 0.0

    /**
     * Adds scaled offsets and returns the whole steps (x, y) taken out of them
     */
    fun accumulate(dx: Double, dy: Double): IntArray {
        x = reset(x, dx) + dx
        y = reset(y, dy) + dy
        val steps = intArrayOf(x.toInt(), y.toInt())
        x -= steps[0]
        y -= steps[1]
        return steps
    }

    private fun reset(stored: Double, offset: Double) = if (stored != 0.0 && sign(offset) != sign(stored)) 0.0 else stored

    companion object {
        const val FLIGHT_SPEED_STEP = 0.005f
        const val MAX_FLIGHT_SPEED = 0.2f

        fun scale(offset: Double, sensitivity: Double, discrete: Boolean) = if (discrete) sign(offset) * sensitivity else offset * sensitivity

        /** Vertical steps when nonzero, else minus the horizontal steps */
        fun wheel(steps: IntArray) = if (steps[1] != 0) steps[1] else -steps[0]

        fun hotbar(slot: Int, wheel: Int) = Math.floorMod(slot - wheel.sign, PlayerInventory.HOTBAR_SLOTS)

        fun flightSpeed(speed: Float, vertical: Int) = (speed + vertical * FLIGHT_SPEED_STEP).coerceIn(0.0f, MAX_FLIGHT_SPEED)

        fun wheelSensitivity(slider: Int) = 10.0.pow(slider / 100.0)

        fun wheelSlider(value: Double) = floor(log10(value) * 100.0).toInt()

        fun wheelLabel(value: Double) = String.format(Locale.ROOT, "%.2f", value)
    }
}
