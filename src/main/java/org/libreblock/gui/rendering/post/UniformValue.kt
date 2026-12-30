/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.post

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class UniformType(val align: Int, val size: Int, val components: Int, val integer: Boolean = false) {
    INT(4, 4, 1, true),
    IVEC2(8, 8, 2, true),
    IVEC3(16, 12, 3, true),
    FLOAT(4, 4, 1),
    VEC2(8, 8, 2),
    VEC3(16, 12, 3),
    VEC4(16, 16, 4),
    MATRIX4X4(16, 64, 16),
    ;

    companion object {
        val NAMES = (entries - IVEC2).associateBy { it.name.lowercase() }
    }
}

class UniformValue(val type: UniformType, val values: DoubleArray) {

    init {
        require(values.size == type.components) { "Expected ${type.components} values for $type, got ${values.size}" }
    }

    fun write(buffer: ByteBuffer, offset: Int) {
        if (type == UniformType.MATRIX4X4) {
            for (column in 0 until 4) for (row in 0 until 4) {
                buffer.putFloat(offset + (column * 4 + row) * 4, values[row * 4 + column].toFloat())
            }
            return
        }
        for ((index, value) in values.withIndex()) {
            if (type.integer) buffer.putInt(offset + index * 4, value.toInt()) else buffer.putFloat(offset + index * 4, value.toFloat())
        }
    }

    companion object {
        fun int(value: Int) = UniformValue(UniformType.INT, doubleArrayOf(value.toDouble()))
        fun float(value: Float) = UniformValue(UniformType.FLOAT, doubleArrayOf(value.toDouble()))
        fun ivec3(x: Int, y: Int, z: Int) = UniformValue(UniformType.IVEC3, doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble()))
        fun vec2(x: Float, y: Float) = UniformValue(UniformType.VEC2, doubleArrayOf(x.toDouble(), y.toDouble()))
        fun vec3(x: Float, y: Float, z: Float) = UniformValue(UniformType.VEC3, doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble()))

        fun offsets(types: List<UniformType>): IntArray {
            var offset = 0
            return IntArray(types.size) {
                val type = types[it]
                offset = (offset + type.align - 1) / type.align * type.align
                val start = offset
                offset += type.size
                start
            }
        }

        fun size(types: List<UniformType>): Int {
            if (types.isEmpty()) return 0
            return offsets(types).last() + types.last().size
        }

        fun pack(values: List<UniformValue>): ByteBuffer {
            val types = values.map { it.type }
            val offsets = offsets(types)
            val buffer = ByteBuffer.allocate(size(types)).order(ByteOrder.nativeOrder())
            for ((index, value) in values.withIndex()) {
                value.write(buffer, offsets[index])
            }
            return buffer
        }

        fun samplerInfo(output: Pair<Int, Int>, inputs: List<Pair<Int, Int>>) = pack((listOf(output) + inputs).map { vec2(it.first.toFloat(), it.second.toFloat()) })
    }
}
