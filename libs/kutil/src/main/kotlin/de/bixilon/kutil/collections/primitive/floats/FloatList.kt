/*
 * Minosoft
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.kutil.collections.primitive.floats

import de.bixilon.kutil.buffer.arbitrary.ArbitraryFloatArray
import de.bixilon.kutil.collections.primitive.PrimitiveList
import java.nio.FloatBuffer

interface FloatList : PrimitiveList<Float> {

    fun add(value: Float)
    fun add(array: FloatArray, offset: Int, length: Int) {
        for (index in offset until offset + length) {
            add(array[index])
        }
    }

    fun add(array: FloatArray) = add(array, 0, array.size)
    fun add(array: ArbitraryFloatArray) = add(array.array, array.offset, array.size)

    fun add(buffer: FloatBuffer, offset: Int, length: Int) {
        ensureSize(length)
        for (index in offset until offset + length) {
            add(buffer[index])
        }
    }

    fun add(list: FloatList, start: Int, length: Int) {
        ensureSize(length)
        list.toArbitraryArray()?.let { return this.add(it.array, start, length) }
        list.toUnsafeNativeBuffer()?.let { return this.add(it, start, length) }

        // TODO: copy in chunks (buffer) when size is greater than something
        for (index in start until start + length) {
            add(list[index])
        }
    }

    fun add(buffer: FloatBuffer) = add(buffer, 0, buffer.limit())
    fun add(list: FloatList) = add(list, 0, list.size)

    operator fun plusAssign(value: Float) = add(value)
    operator fun plusAssign(value: FloatArray) = add(value)
    operator fun plusAssign(value: ArbitraryFloatArray) = add(value)
    operator fun plusAssign(value: FloatList) = add(value)

    operator fun get(index: Int): Float
    fun get(destination: FloatArray, sourceOffset: Int, destinationOffset: Int, length: Int) {
        for (index in 0 until length) {
            destination[destinationOffset + index] = this[sourceOffset + index]
        }
    }

    fun get(destination: FloatBuffer, sourceOffset: Int, length: Int) {
        for (index in sourceOffset until sourceOffset + length) {
            destination.put(this[index])
        }
    }


    fun toArray(): FloatArray {
        val array = FloatArray(size)
        this.get(array, 0, 0, size)
        return array
    }

    fun toArbitraryArray(): ArbitraryFloatArray? = null

    fun toBuffer(allocator: (Int) -> FloatBuffer = FloatBuffer::allocate): FloatBuffer {
        val buffer = allocator.invoke(size)
        this.get(buffer, 0, size)
        return buffer
    }

    fun toUnsafeNativeBuffer(): FloatBuffer? = null


    fun add(value1: Float, value2: Float) {
        add(value1); add(value2)
    }

    fun add(value1: Float, value2: Float, value3: Float) {
        add(value1); add(value2); add(value3)
    }

    fun add(value1: Float, value2: Float, value3: Float, value4: Float) {
        add(value1); add(value2); add(value3); add(value4)
    }

    fun add(value1: Float, value2: Float, value3: Float, value4: Float, value5: Float) {
        add(value1); add(value2); add(value3); add(value4); add(value5)
    }

    fun add(value1: Float, value2: Float, value3: Float, value4: Float, value5: Float, value6: Float) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6)
    }

    fun add(value1: Float, value2: Float, value3: Float, value4: Float, value5: Float, value6: Float, value7: Float) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6); add(value7)
    }

    fun add(value1: Float, value2: Float, value3: Float, value4: Float, value5: Float, value6: Float, value7: Float, value8: Float) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6); add(value7); add(value8)
    }

    fun add(value1: Float, value2: Float, value3: Float, value4: Float, value5: Float, value6: Float, value7: Float, value8: Float, value9: Float) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6); add(value7); add(value8); add(value9)
    }

    fun add(value1: Float, value2: Float, value3: Float, value4: Float, value5: Float, value6: Float, value7: Float, value8: Float, value9: Float, value10: Float) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6); add(value7); add(value8); add(value9); add(value10)
    }
}
