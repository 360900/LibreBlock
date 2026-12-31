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

package org.libreblock.gui.rendering.system.base.texture.data.buffer

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Mean of four RGBA texels: colours in linear light and weighted with alpha.
 *
 * The colours are rounded exactly to the nearest value, halfway to the lower one.
 */
object TexelMean {
    private const val OPAQUE = 0xFF

    /** The last value in the linear part of the curve. */
    private const val LAST_LINEAR = 10

    /** 1.0 in linear light. The linear part (value * 10 / 32946) is a whole number in this unit, so halfway is hit exactly there; the weighted sums stay below 2^61. */
    private const val ONE = 32946L shl 35

    /** End of the linear part in linear light, and values per linear light in it. */
    private const val DARK = 0.0031308f
    private const val DARK_SLOPE = 12.92f * 255.0f

    private val LINEAR = LongArray(256) { linear(it * 2, BigInteger.valueOf(ONE)).toLong() }

    /** Value -> halfway to the next one. */
    private val LIMIT = LongArray(256) { linear(it * 2 + 1, BigInteger.valueOf(ONE)).toLong() }

    /** Sum of the weights -> factor from the weighted sum to linear light. */
    private val SCALE = FloatArray(4 * 0xFF + 1) { if (it == 0) 0.0f else (1.0 / (ONE.toDouble() * it)).toFloat() }

    /** Linear light of half of [doubled] in units of 1 / [one], cut to a whole number. */
    private fun linear(doubled: Int, one: BigInteger): BigInteger {
        if (doubled <= 2 * LAST_LINEAR) return one * BigInteger.valueOf(5L * doubled) / BigInteger.valueOf(32946L)
        // (value / 255 + 0.055) / 1.055 as a fraction, to the power of 12 / 5
        return root5(BigInteger.valueOf(20L * doubled + 561L).pow(12) * one.pow(5) / BigInteger.valueOf(10761L).pow(12))
    }

    /** Largest whole number whose fifth power is not above [value]. */
    private fun root5(value: BigInteger): BigInteger {
        var root = BigInteger.ONE.shiftLeft(value.bitLength() / 5 + 1)
        while (true) {
            // Newton from above falls until it is there
            val next = (root.shiftLeft(2) + value / root.pow(4)) / BigInteger.valueOf(5L)
            if (next >= root) return root
            root = next
        }
    }

    /** Less than 0.5 off, so cut to an integer it is the rounded value or one less. */
    private fun estimate(mean: Float): Int {
        if (mean <= DARK) return (mean * DARK_SLOPE).toInt()
        // the curve is mean^(5/12), which is almost straight over the root: this is the polynomial of degree 4 through five of its points, the mean is the square of the root
        val root = sqrt(mean)
        return ((-59.93f * mean - 214.37f + 175.27f * root) * mean + (363.04f * root - 9.085f)).toInt()
    }

    private fun light(color: Int, shift: Int) = LINEAR[(color ushr shift) and 0xFF]

    private fun channel(a: Int, b: Int, c: Int, d: Int, shift: Int): Int {
        return round(a, b, c, d, light(a, shift) + light(b, shift) + light(c, shift) + light(d, shift), 4, shift)
    }

    private fun channel(a: Int, b: Int, c: Int, d: Int, shift: Int, weight: Int): Int {
        val sum = light(a, shift) * (a and 0xFF) + light(b, shift) * (b and 0xFF) + light(c, shift) * (c and 0xFF) + light(d, shift) * (d and 0xFF)
        return round(a, b, c, d, sum, weight, shift)
    }

    private fun round(a: Int, b: Int, c: Int, d: Int, sum: Long, weight: Int, shift: Int): Int {
        val value = estimate(sum * SCALE[weight])
        val above = sum - LIMIT[value] * weight
        // each table entry lacks less than 1, so both sides lack less than the sum of the weights
        if (abs(above) < weight) return exact(a, b, c, d, shift, value) shl shift
        // the sign bit is set above the limit; a branch would be mispredicted often
        return (value + (-above ushr 63).toInt()) shl shift
    }

    /**
     * [value] or the next one, for means so close to the limit between them that the cut parts of the tables could decide.
     *
     * Only means of the linear part can be halfway: the others are sums of fifth roots that never cancel out against the limit, so more digits decide in the end.
     */
    private fun exact(a: Int, b: Int, c: Int, d: Int, shift: Int, value: Int): Int {
        val texels = intArrayOf(a, b, c, d)
        val same = texels.all { it and 0xFF == OPAQUE } || texels.all { it and 0xFF == 0 }
        val weights = IntArray(4) { if (same) 1 else texels[it] and 0xFF }
        val values = IntArray(4) { (texels[it] ushr shift) and 0xFF }
        if (values.indices.all { weights[it] == 0 || values[it] <= LAST_LINEAR }) return value

        val weight = BigInteger.valueOf(weights.sum().toLong())
        var one = BigInteger.valueOf(ONE)
        while (true) {
            one = one.shiftLeft(64)
            var above = -linear(value * 2 + 1, one) * weight
            for (index in values.indices) above += linear(values[index] * 2, one) * BigInteger.valueOf(weights[index].toLong())
            if (above.abs() >= weight) return if (above.signum() > 0) value + 1 else value
        }
    }

    private fun plain(a: Int, b: Int, c: Int, d: Int, alpha: Int) = channel(a, b, c, d, shift = 24) or channel(a, b, c, d, shift = 16) or channel(a, b, c, d, shift = 8) or alpha

    fun average(a: Int, b: Int, c: Int, d: Int): Int {
        if (a and b and c and d and 0xFF == OPAQUE) return plain(a, b, c, d, alpha = OPAQUE)

        val alphaA = a and 0xFF
        val alphaB = b and 0xFF
        val alphaC = c and 0xFF
        val alphaD = d and 0xFF
        val weight = alphaA + alphaB + alphaC + alphaD
        if (weight == 0) return plain(a, b, c, d, alpha = 0)

        var alpha = (weight + 2) shr 2
        // only 255 + 1 reaches the ninth bit
        if (((alphaA + 1) or (alphaB + 1) or (alphaC + 1) or (alphaD + 1)) > OPAQUE) {
            // blending would make hard edges translucent
            if (alpha < 127) return 0
            alpha = OPAQUE
        }

        return channel(a, b, c, d, 24, weight) or channel(a, b, c, d, 16, weight) or channel(a, b, c, d, 8, weight) or alpha
    }
}
