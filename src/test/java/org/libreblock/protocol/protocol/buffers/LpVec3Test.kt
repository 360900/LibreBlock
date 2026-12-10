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

package org.libreblock.protocol.protocol.buffers

import de.bixilon.kmath.vec.vec3.d.Vec3d
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class LpVec3Test {

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun assertVector(vec: Vec3d, expected: ByteArray) {
        val out = OutByteBuffer().apply { writeLpVec3(vec) }.toArray()
        assertContentEquals(expected, out)
        val read = InByteBuffer(out).readLpVec3()
        val scale = maxOf(1.0, ceil(maxOf(abs(vec.x), abs(vec.y), abs(vec.z))))
        for ((actual, expected) in listOf(read.x to vec.x, read.y to vec.y, read.z to vec.z)) assertEquals(expected, actual, scale * 2.0 / 32766)
    }

    @Test
    fun zero() = assertVector(Vec3d.EMPTY, bytes(0x00))

    @Test
    fun unit() = assertVector(Vec3d(1.0, 0.0, -1.0), bytes(0xF1, 0xFF, 0x00, 0x00, 0xFF, 0xFF))

    @Test
    fun continuation() = assertVector(Vec3d(10.0, 0.2, -5.0), bytes(0xF6, 0xFF, 0x40, 0x01, 0x05, 0x1F, 0x02))

    @Test
    fun large() = assertVector(Vec3d(123457.0, 15.071, 0.0), bytes(0xF5, 0xFF, 0x7F, 0xFF, 0x00, 0x07, 0x90, 0xF1, 0x01))

    private fun assertBytes(vec: Vec3d, expected: ByteArray) {
        assertContentEquals(expected, OutByteBuffer().apply { writeLpVec3(vec) }.toArray())
    }

    @Test
    fun notANumberComponent() = assertBytes(Vec3d(Double.NaN, 1.0, 0.0), bytes(0xF9, 0xFF, 0x7F, 0xFF, 0xFF, 0xF9))

    @Test
    fun positiveInfinity() = assertBytes(Vec3d(Double.POSITIVE_INFINITY, 0.0, 0.0), bytes(0xF7, 0xFF, 0x7F, 0xFE, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0x0F))

    @Test
    fun negativeInfinity() = assertBytes(Vec3d(Double.NEGATIVE_INFINITY, 0.0, 0.0), bytes(0x07, 0x00, 0x7F, 0xFE, 0xFF, 0xFC, 0xFF, 0xFF, 0xFF, 0xFF, 0x0F))
}
