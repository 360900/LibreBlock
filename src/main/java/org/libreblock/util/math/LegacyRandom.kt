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

package org.libreblock.util.math

/** The game's 48-bit linear congruential source (rendering/sky, Data and identifiers). */
class LegacyRandom(seed: Long = 0L) {
    private var state = 0L
    private var nextNormal = 0.0
    private var hasNextNormal = false

    init {
        setSeed(seed)
    }

    fun setSeed(seed: Long) {
        state = (seed xor MULTIPLIER) and MASK
        hasNextNormal = false
    }

    fun next(bits: Int): Int {
        state = (state * MULTIPLIER + INCREMENT) and MASK
        return (state ushr (48 - bits)).toInt()
    }

    fun nextInt(): Int = next(32)

    fun nextInt(bound: Int): Int {
        require(bound > 0)
        if (bound and -bound == bound) return ((bound.toLong() * next(31).toLong()) shr 31).toInt()
        var bits: Int
        var value: Int
        do {
            bits = next(31)
            value = bits % bound
        } while (bits - value + (bound - 1) < 0)
        return value
    }

    fun nextLong(): Long = (next(32).toLong() shl 32) + next(32)

    fun nextFloat(): Float = next(24) * FLOAT_UNIT

    /** Single-precision product of the 53-bit integer rounded to single precision and 2^-53. */
    fun nextDouble(): Double = double((next(26).toLong() shl 27) + next(27))

    fun nextGaussian(): Double {
        if (hasNextNormal) {
            hasNextNormal = false
            return nextNormal
        }
        var x: Double
        var y: Double
        var r: Double
        do {
            x = 2.0 * nextDouble() - 1.0
            y = 2.0 * nextDouble() - 1.0
            r = x * x + y * y
        } while (r >= 1.0 || r == 0.0)
        val multiplier = StrictMath.sqrt(-2.0 * StrictMath.log(r) / r)
        nextNormal = y * multiplier
        hasNextNormal = true
        return x * multiplier
    }

    companion object {
        fun double(n: Long) = (n.toFloat() * DOUBLE_UNIT).toDouble()

        private const val MULTIPLIER = 25214903917L
        private const val INCREMENT = 11L
        private const val MASK = (1L shl 48) - 1
        private const val FLOAT_UNIT = 1.0f / (1 shl 24)
        private const val DOUBLE_UNIT = 1.110223e-16f
    }
}
