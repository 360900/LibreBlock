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

package org.libreblock.gui.rendering.particle

import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Rule 17 of spec `rendering/particles`: the shared generator's uniforms and bounded integers. */
@Test(groups = ["particle"])
class ParticleRandomTest {

    private class Bits(vararg values: Int) : ParticleRandom() {
        private val values = ArrayDeque(values.toList())
        val bits = mutableListOf<Int>()

        override fun next(bits: Int): Int {
            this.bits += bits
            return values.removeFirst()
        }
    }

    private fun double(high: Int, low: Int) = Bits(high, low).nextDouble()

    fun `double uniform rounds k to single precision`() {
        assertEquals(double((1 shl 26) - 2, 0), 1.0)
        assertEquals(double((1 shl 26) - 1, 0), 1.0)
        assertEquals(double((1 shl 26) - 3, (1 shl 27) - 1), 1.0 - Math.scalb(1.0, -24))
        assertEquals(double((1 shl 26) - 2, (1 shl 27) - 1), 1.0)
        assertEquals(double(0, (1 shl 24) + 1), Math.scalb(1.0, -29))
    }

    fun `double uniform draws 26 then 27 bits`() {
        val random = Bits(1, 2)
        random.nextDouble()
        assertEquals(random.bits, listOf(26, 27))
    }

    fun `single uniform`() {
        assertEquals(Bits((1 shl 24) - 1).nextFloat(), 1.0f - Math.scalb(1.0f, -24))
    }

    fun `bounded integer rejects the last partial block`() {
        val random = Bits(2147483645, 7)
        assertEquals(random.nextInt(10), 7)
        assertEquals(random.bits, listOf(31, 31))
    }

    fun `bounded integer power of two`() {
        assertEquals(Bits(1 shl 30).nextInt(8), 4)
    }

    fun `seeded sources match`() {
        val a = ParticleRandom(625974462L)
        val b = ParticleRandom(625974462L)
        repeat(10) { assertEquals(a.nextInt(21), b.nextInt(21)); assertEquals(a.nextDouble(), b.nextDouble()) }
    }
}
