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

import org.libreblock.data.entities.EntityRotation

/**
 * Turns accumulated pointer deltas into camera rotation (spec ui/controls, pointer motion, sensitivity and smoothing)
 */
class MouseTurn {
    val x = Smoother()
    val y = Smoother()

    /**
     * @return the turn in turn units (one unit is [DEGREES_PER_UNIT] degrees)
     */
    fun turn(dx: Double, dy: Double, time: Double, sensitivity: Double, smooth: Boolean, scoping: Boolean, invertX: Boolean, invertY: Boolean): DoubleArray {
        val m = multiplier(sensitivity)
        val f = 8.0 * m
        val turn = when {
            smooth -> doubleArrayOf(x.feed(dx * f, time * f), y.feed(dy * f, time * f))
            else -> {
                x.reset(); y.reset()
                val factor = if (scoping) m else f
                doubleArrayOf(dx * factor, dy * factor)
            }
        }
        if (invertX) turn[0] = -turn[0]
        if (invertY) turn[1] = -turn[1]
        return turn
    }

    class Smoother(
        private var target: Double = 0.0,
        private var travelled: Double = 0.0,
        private var last: Double = 0.0,
    ) {
        val lastValue get() = last
        val travelledValue get() = travelled

        fun feed(amount: Double, weight: Double): Double {
            target += amount
            var delta = target - travelled
            val next = last + 0.5 * (delta - last)
            if ((delta > 0.0 && delta > last) || (delta < 0.0 && delta < last)) delta = next
            last = next
            val output = delta * weight
            travelled += output
            return output
        }

        fun reset() {
            target = 0.0
            travelled = 0.0
            last = 0.0
        }
    }

    companion object {
        const val DEGREES_PER_UNIT = 0.15f

        /** m = k³ with k = sensitivity × 0.6 + 0.2 (32-bit constants, 64-bit arithmetic) */
        fun multiplier(sensitivity: Double): Double {
            val k = sensitivity * 0.6f.toDouble() + 0.2f.toDouble()
            return k * k * k
        }

        /** The sensitivity option label: null at the minimum and maximum (slow and fast), else the percentage */
        fun sensitivityPercent(sensitivity: Double) = if (sensitivity == 0.0 || sensitivity == 1.0) null else (200.0 * sensitivity).toInt()

        /**
         * Applies a turn to a rotation: pitch is reduced modulo 360 and clamped to ±90, yaw is not wrapped, non-finite results are discarded
         */
        fun rotate(rotation: EntityRotation, turnX: Double, turnY: Double): EntityRotation {
            val yaw = rotation.yaw + turnX.toFloat() * DEGREES_PER_UNIT
            val pitch = ((rotation.pitch + turnY.toFloat() * DEGREES_PER_UNIT) % 360.0f).coerceIn(-90.0f, 90.0f)
            return EntityRotation(if (yaw.isFinite()) yaw else rotation.yaw, if (pitch.isFinite()) pitch else rotation.pitch)
        }

        /** The previous-tick rotation moved by the same turn, without the non-finite guard; its pitch is clamped to ±90 without modulo 360 */
        fun rotateOld(old: EntityRotation, turnX: Double, turnY: Double) = EntityRotation(old.yaw + turnX.toFloat() * DEGREES_PER_UNIT, (old.pitch + turnY.toFloat() * DEGREES_PER_UNIT).coerceIn(-90.0f, 90.0f))
    }
}
