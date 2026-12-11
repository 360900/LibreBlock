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

package org.libreblock.gui.rendering.models.block.state.apply

import org.libreblock.data.direction.Directions

class BlockRotation(
    val x: Int,
    val y: Int,
    val z: Int,
) {
    val matrix = multiply(power(Z, z), multiply(power(Y, y), power(X, x)))
    val identity = matrix.contentEquals(IDENTITY)

    fun rotate(direction: Directions) = direction(transform(matrix, direction.vector.x, direction.vector.y, direction.vector.z))

    fun apply(positions: FloatArray) {
        for (index in 0 until positions.size / 3) {
            val offset = index * 3
            val x = positions[offset + 0] - 0.5f
            val y = positions[offset + 1] - 0.5f
            val z = positions[offset + 2] - 0.5f
            positions[offset + 0] = matrix[0] * x + matrix[1] * y + matrix[2] * z + 0.5f
            positions[offset + 1] = matrix[3] * x + matrix[4] * y + matrix[5] * z + 0.5f
            positions[offset + 2] = matrix[6] * x + matrix[7] * y + matrix[8] * z + 0.5f
        }
    }

    fun lockUV(direction: Directions, uv: FloatArray) {
        val face = multiply(matrix, frame(direction))
        val side = direction(transform(face, 0, 0, 1))
        val inverse = transpose(multiply(transpose(frame(side)), face))
        for (index in 0 until uv.size / 2) {
            val u = uv[index * 2 + 0] - 0.5f
            val v = uv[index * 2 + 1] - 0.5f
            uv[index * 2 + 0] = inverse[0] * u + inverse[1] * v + 0.5f
            uv[index * 2 + 1] = inverse[3] * u + inverse[4] * v + 0.5f
        }
    }

    override fun equals(other: Any?) = other is BlockRotation && other.matrix.contentEquals(matrix)
    override fun hashCode() = matrix.contentHashCode()
    override fun toString() = "BlockRotation(x=$x, y=$y, z=$z)"

    companion object {
        private val IDENTITY = intArrayOf(1, 0, 0, 0, 1, 0, 0, 0, 1)
        private val X = intArrayOf(1, 0, 0, 0, 0, 1, 0, -1, 0)
        private val Y = intArrayOf(0, 0, -1, 0, 1, 0, 1, 0, 0)
        private val Z = intArrayOf(0, 1, 0, -1, 0, 0, 0, 0, 1)
        private val FRAMES = arrayOf(
            intArrayOf(1, 0, 0, 0, 0, -1, 0, 1, 0),
            intArrayOf(1, 0, 0, 0, 0, 1, 0, -1, 0),
            intArrayOf(-1, 0, 0, 0, 1, 0, 0, 0, -1),
            IDENTITY,
            intArrayOf(0, 0, -1, 0, 1, 0, 1, 0, 0),
            intArrayOf(0, 0, 1, 0, 1, 0, -1, 0, 0),
        )
        val NONE = BlockRotation(0, 0, 0)

        fun frame(direction: Directions) = FRAMES[direction.ordinal]

        private fun multiply(a: IntArray, b: IntArray) = IntArray(9) { a[it / 3 * 3] * b[it % 3] + a[it / 3 * 3 + 1] * b[3 + it % 3] + a[it / 3 * 3 + 2] * b[6 + it % 3] }
        private fun transpose(a: IntArray) = IntArray(9) { a[it % 3 * 3 + it / 3] }
        private fun power(a: IntArray, count: Int): IntArray {
            var result = IDENTITY
            for (i in 0 until count) result = multiply(a, result)
            return result
        }

        private fun transform(matrix: IntArray, x: Int, y: Int, z: Int) = intArrayOf(
            matrix[0] * x + matrix[1] * y + matrix[2] * z,
            matrix[3] * x + matrix[4] * y + matrix[5] * z,
            matrix[6] * x + matrix[7] * y + matrix[8] * z,
        )

        private fun direction(vector: IntArray) = Directions.VALUES.first { it.vector.x == vector[0] && it.vector.y == vector[1] && it.vector.z == vector[2] }

        fun quarters(degrees: Int): Int {
            val reduced = degrees.mod(360)
            if (reduced % 90 != 0) throw IllegalArgumentException("Invalid rotation: $degrees")
            return reduced / 90
        }
    }
}
