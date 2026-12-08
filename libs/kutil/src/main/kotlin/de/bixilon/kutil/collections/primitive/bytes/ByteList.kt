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

package de.bixilon.kutil.collections.primitive.bytes

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.collections.primitive.PrimitiveList
import java.nio.ByteBuffer


interface ByteList : PrimitiveList<Byte> {

    fun add(value: Byte)
    fun add(array: ByteArray, offset: Int, length: Int) {
        ensureSize(length)
        for (index in offset until offset + length) {
            add(array[index])
        }
    }

    fun add(array: ByteArray) = add(array, 0, array.size)
    fun add(array: ArbitraryByteArray) = add(array.array, array.offset, array.size)

    fun add(buffer: ByteBuffer, offset: Int, length: Int) {
        ensureSize(length)
        for (index in offset until offset + length) {
            add(buffer[index])
        }
    }

    fun add(list: ByteList, start: Int, length: Int) {
        ensureSize(length)
        list.toArbitraryArray()?.let { return this.add(it.array, start, length) }
        list.toUnsafeNativeBuffer()?.let { return this.add(it, start, length) }

        // TODO: copy in chunks (buffer) when size is greater than something
        for (index in start until start + length) {
            add(list[index])
        }
    }

    fun add(buffer: ByteBuffer) = add(buffer, 0, buffer.limit())
    fun add(list: ByteList) = add(list, 0, list.size)

    operator fun plusAssign(value: Byte) = add(value)
    operator fun plusAssign(value: ByteArray) = add(value)
    operator fun plusAssign(value: ArbitraryByteArray) = add(value)
    operator fun plusAssign(value: ByteList) = add(value)

    operator fun get(index: Int): Byte
    fun get(destination: ByteArray, sourceOffset: Int, destinationOffset: Int, length: Int) {
        for (index in 0 until length) {
            destination[destinationOffset + index] = this[sourceOffset + index]
        }
    }

    fun get(destination: ByteBuffer, sourceOffset: Int, length: Int) {
        for (index in sourceOffset until sourceOffset + length) {
            destination.put(this[index])
        }
    }

    fun toArray(): ByteArray {
        val array = ByteArray(size)
        this.get(array, 0, 0, size)
        return array
    }

    fun toArbitraryArray(): ArbitraryByteArray? = null

    fun toBuffer(allocator: (Int) -> ByteBuffer = ByteBuffer::allocate): ByteBuffer {
        val buffer = allocator.invoke(size)
        this.get(buffer, 0, size)
        return buffer
    }

    fun toUnsafeNativeBuffer(): ByteBuffer? = null


    fun add(value1: Byte, value2: Byte) {
        add(value1); add(value2)
    }

    fun add(value1: Byte, value2: Byte, value3: Byte) {
        add(value1); add(value2); add(value3)
    }

    fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte) {
        add(value1); add(value2); add(value3); add(value4)
    }

    fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte) {
        add(value1); add(value2); add(value3); add(value4); add(value5)
    }

    fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6)
    }

    fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte, value7: Byte) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6); add(value7)
    }

    fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte, value7: Byte, value8: Byte) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6); add(value7); add(value8)
    }

    fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte, value7: Byte, value8: Byte, value9: Byte) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6); add(value7); add(value8); add(value9)
    }

    fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte, value7: Byte, value8: Byte, value9: Byte, value10: Byte) {
        add(value1); add(value2); add(value3); add(value4); add(value5); add(value6); add(value7); add(value8); add(value9); add(value10)
    }
}
