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

import org.junit.jupiter.api.Test
import java.math.BigInteger
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TexelMeanTest {
    /** 1.0 in linear light as a whole number with 200 bits; the linear part has no remainder in it. */
    private val one = BigInteger.valueOf(32946L).shiftLeft(185)

    /** Linear light by doubled value, so odd ones are halfway between two values. Whole numbers only: 255 * 12.92 = 3294.6, 255 * 1.055 = 269.025, 255 * 0.055 = 14.025. */
    private val light = Array(512) { doubled ->
        // 0.04045 * 255 = 10.31475
        if (doubled <= 20) return@Array one * BigInteger.valueOf(doubled * 10L) / BigInteger.valueOf(65892L)
        val top = BigInteger.valueOf(doubled * 500L + 14025L).pow(12) * one.pow(5)
        val bottom = BigInteger.valueOf(269025L).pow(12)
        // the largest x with x^5 * bottom <= top, bit by bit
        var root = BigInteger.ZERO
        for (bit in 210 downTo 0) {
            val next = root.setBit(bit)
            if (next.pow(5) * bottom <= top) root = next
        }
        root
    }

    private fun texel(red: Int, green: Int, blue: Int, alpha: Int) = (red shl 24) or (green shl 16) or (blue shl 8) or alpha
    private fun gray(value: Int, alpha: Int = 0xFF) = texel(value, value, value, alpha)

    private fun reference(texels: IntArray): Int {
        val alphas = texels.map { it and 0xFF }
        var alpha = (alphas.sum() + 2) / 4
        if (alphas.any { it == 0xFF } && alphas.any { it != 0xFF }) {
            if (alpha < 127) return 0
            alpha = 0xFF
        }
        val weights = if (alphas.all { it == 0 }) listOf(1, 1, 1, 1) else alphas
        var result = alpha
        for (shift in intArrayOf(8, 16, 24)) result = result or (nearest(IntArray(4) { (texels[it] ushr shift) and 0xFF }, weights) shl shift)
        return result
    }

    /** The exactly rounded mean, halfway the lower one. */
    private fun nearest(values: IntArray, weights: List<Int>): Int {
        val weight = BigInteger.valueOf(weights.sum().toLong())
        var sum = BigInteger.ZERO
        for (index in 0 until 4) sum += light[values[index] * 2] * BigInteger.valueOf(weights[index].toLong())
        val linear = values.indices.all { weights[it] == 0 || values[it] <= 10 }

        fun above(value: Int): Boolean {
            val distance = sum - light[value * 2 + 1] * weight
            // cut parts of the numbers must not decide
            if (!linear) assertTrue(distance.abs() > weight, "${values.toList()} $weights")
            return distance.signum() > 0
        }
        // any start will do, a close one is faster
        val mean = sum.toDouble() / (one * weight).toDouble()
        var value = (255.0 * mean.pow(1.0 / 2.2)).toInt()
        while (value > 0 && !above(value - 1)) value--
        while (above(value)) value++
        return value
    }

    private fun average(texels: IntArray) = TexelMean.average(texels[0], texels[1], texels[2], texels[3])

    private fun check(vararg texels: Int) {
        val expected = reference(texels)
        val actual = average(texels)
        if (expected != actual) assertEquals(expected.toUInt().toString(16), actual.toUInt().toString(16), texels.joinToString { it.toUInt().toString(16) })
    }

    private fun random(seed: Int, alphas: (Random) -> IntArray) {
        val random = Random(seed)
        repeat(300_000) { run ->
            // dark colours are in the linear part and have the halfway cases
            val limit = if (run % 4 == 0) 12 else 256
            val alpha = alphas(random)
            check(*IntArray(4) { texel(random.nextInt(limit), random.nextInt(limit), random.nextInt(limit), alpha[it]) })
        }
    }

    @Test
    fun `hard edges`() {
        val clear = 0xFFFFFF00.toInt()
        val white = 0xFFFFFFFF.toInt()
        assertEquals(white, TexelMean.average(clear, white, white, white))
        assertEquals(white, TexelMean.average(clear, clear, white, white))
        assertEquals(0, TexelMean.average(clear, clear, clear, white))
        assertEquals(white, TexelMean.average(0, 0, white, white))
    }

    @Test
    fun `hard edge limit`() {
        // 505 / 4 = 126.25, 506 / 4 = 126.5
        assertEquals(0, TexelMean.average(gray(9, 255), gray(9, 250), gray(9, 0), gray(9, 0)))
        assertEquals(gray(9), TexelMean.average(gray(9, 255), gray(9, 251), gray(9, 0), gray(9, 0)))
    }

    @Test
    fun `black and white`() {
        assertEquals(0xBCBCBCFF.toInt(), TexelMean.average(gray(0), gray(0), gray(255), gray(255)))
    }

    @Test
    fun `halfway is rounded down`() {
        assertEquals(gray(0), TexelMean.average(gray(0), gray(0), gray(1), gray(1)))
        assertEquals(gray(1), TexelMean.average(gray(0), gray(0), gray(3), gray(3)))
        assertEquals(gray(1), TexelMean.average(gray(0), gray(2), gray(2), gray(2)))
        for (a in 0..10) for (b in 0..10) for (c in 0..10) for (d in 0..10) {
            // ceil(mean - 0.5)
            val expected = (a + b + c + d + 1) / 4
            assertEquals(gray(expected), TexelMean.average(gray(a), gray(b), gray(c), gray(d)))
            assertEquals(gray(expected, 77), TexelMean.average(gray(a, 77), gray(b, 77), gray(c, 77), gray(d, 77)))
        }
    }

    @Test
    fun `just above halfway is rounded up`() {
        // 110.50000000027
        assertEquals(gray(111, 86), TexelMean.average(gray(227, 57), gray(14, 90), gray(39, 81), gray(75, 114)))
        check(gray(227, 57), gray(14, 90), gray(39, 81), gray(75, 114))
    }

    @Test
    fun `just below halfway is rounded down`() {
        // 3.49957, value 11 is not in the linear part
        assertEquals(gray(3, 73), TexelMean.average(gray(11, 3), gray(0, 200), gray(0, 0), gray(11, 90)))
    }

    @Test
    fun `alpha is rounded half up`() {
        assertEquals(gray(50, 1), TexelMean.average(gray(50, 0), gray(50, 0), gray(50, 1), gray(50, 1)))
        assertEquals(gray(50, 0), TexelMean.average(gray(50, 0), gray(50, 0), gray(50, 0), gray(50, 1)))
    }

    @Test
    fun `invisible texels keep their colour but do not give it away`() {
        assertEquals(gray(200, 0), TexelMean.average(gray(200, 0), gray(200, 0), gray(200, 0), gray(200, 0)))
        assertEquals(gray(0xBC, 0), TexelMean.average(gray(0, 0), gray(255, 0), gray(0, 0), gray(255, 0)))
        assertEquals(gray(200, 50), TexelMean.average(gray(200, 100), gray(3, 0), gray(200, 100), gray(3, 0)))
    }

    @Test
    fun `same colour stays`() {
        for (value in 0..255) for (alpha in 0..255) {
            val texel = gray(value, alpha)
            assertEquals(texel, TexelMean.average(texel, texel, texel, texel))
        }
    }

    @Test
    fun `all pairs`() {
        for (a in 0..255) for (b in 0..255) {
            check(gray(a), gray(a), gray(b), gray(b))
            check(gray(a), gray(b), gray(b), gray(b))
            check(gray(a, 0), gray(b, 0), gray(b, 0), gray(b, 0))
            check(gray(a, 3), gray(b, 200), gray(b, 0), gray(a, 90))
        }
    }

    @Test
    fun `random opaque`() = random(1) { intArrayOf(0xFF, 0xFF, 0xFF, 0xFF) }

    @Test
    fun `random hard edges`() = random(2) { random -> IntArray(4) { if (random.nextBoolean()) 0xFF else 0 } }

    @Test
    fun `random alpha`() = random(3) { random -> IntArray(4) { random.nextInt(256) } }

    @Test
    fun `random equal alpha`() = random(4) { random ->
        val alpha = random.nextInt(256)
        IntArray(4) { alpha }
    }

    @Test
    fun `order does not matter`() {
        val orders = ArrayList<IntArray>()
        for (a in 0..3) for (b in 0..3) for (c in 0..3) for (d in 0..3) if (setOf(a, b, c, d).size == 4) orders += intArrayOf(a, b, c, d)
        assertEquals(24, orders.size)

        val random = Random(5)
        repeat(20_000) { run ->
            val limit = if (run % 2 == 0) 12 else 256
            val texels = IntArray(4) { texel(random.nextInt(limit), random.nextInt(limit), random.nextInt(limit), if (run % 3 == 0) 0xFF else random.nextInt(256)) }
            val expected = average(texels)
            for (order in orders) assertEquals(expected, TexelMean.average(texels[order[0]], texels[order[1]], texels[order[2]], texels[order[3]]))
        }
    }
}
