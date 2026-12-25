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
import de.bixilon.kutil.reflection.ReflectionUtil.field
import java.nio.ByteBuffer

class HeapByteList(
    initialSize: Int = DEFAULT_INITIAL_SIZE,
) : ByteList {
    private var data = ByteArray(initialSize)
    override val capacity get() = data.size
    override var size = 0

    private val nextGrowStep = when {
        initialSize <= 0 -> DEFAULT_INITIAL_SIZE
        initialSize <= 64 -> 64
        else -> initialSize
    }

    override fun clear() {
        size = 0
    }

    private fun grow(size: Int) {
        val oldData = data
        data = ByteArray(size)
        System.arraycopy(oldData, 0, data, 0, oldData.size)
    }

    override fun ensureSize(needed: Int) {
        if (capacity - size >= needed) {
            return
        }
        var newSize = capacity
        while (newSize - size < needed) {
            newSize += maxOf(nextGrowStep, newSize / 2) // a fixed step alone copies a large list over and over
        }
        grow(newSize)
    }


    override fun add(value: Byte) {
        ensureSize(1)
        data[size] = value
        size += 1
    }

    override fun add(array: ByteArray, offset: Int, length: Int) {
        ensureSize(length)
        System.arraycopy(array, offset, data, this.size, length)
        this.size += length
    }

    override fun add(buffer: ByteBuffer, offset: Int, length: Int) {
        ensureSize(length)

        val position = buffer.position()
        val limit = buffer.limit()
        buffer.limit(length); buffer.position(offset)

        buffer.get(this.data, this.size, length)

        buffer.limit(limit); buffer.position(position)

        this.size += length
    }

    override operator fun get(index: Int): Byte {
        assert(index >= 0 && index < this.size)
        return data[index]
    }

    override fun get(destination: ByteArray, sourceOffset: Int, destinationOffset: Int, length: Int) {
        assert(sourceOffset >= 0 && sourceOffset + length <= this.size)
        System.arraycopy(data, sourceOffset, destination, destinationOffset, length)
    }

    override fun get(destination: ByteBuffer, sourceOffset: Int, length: Int) {
        assert(sourceOffset >= 0 && sourceOffset + length <= this.size)

        destination.put(this.data, sourceOffset, length)
    }


    override fun toArbitraryArray() = ArbitraryByteArray(0, this.size, this.data)


    override fun add(value1: Byte, value2: Byte) {
        ensureSize(2)
        data[size + 0] = value1; data[size + 1] = value2
        size += 2
    }

    override fun add(value1: Byte, value2: Byte, value3: Byte) {
        ensureSize(3)
        data[size + 0] = value1; data[size + 1] = value2; data[size + 2] = value3
        size += 3
    }

    override fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte) {
        ensureSize(4)
        data[size + 0] = value1; data[size + 1] = value2; data[size + 2] = value3; data[size + 3] = value4
        size += 4
    }

    override fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte) {
        ensureSize(5)
        data[size + 0] = value1; data[size + 1] = value2; data[size + 2] = value3; data[size + 3] = value4; data[size + 4] = value5
        size += 5
    }

    override fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte) {
        ensureSize(6)
        data[size + 0] = value1; data[size + 1] = value2; data[size + 2] = value3; data[size + 3] = value4; data[size + 4] = value5; data[size + 5] = value6
        size += 6
    }

    override fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte, value7: Byte) {
        ensureSize(7)
        data[size + 0] = value1; data[size + 1] = value2; data[size + 2] = value3; data[size + 3] = value4; data[size + 4] = value5; data[size + 5] = value6; data[size + 6] = value7
        size += 7
    }

    override fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte, value7: Byte, value8: Byte) {
        ensureSize(8)
        data[size + 0] = value1; data[size + 1] = value2; data[size + 2] = value3; data[size + 3] = value4; data[size + 4] = value5; data[size + 5] = value6; data[size + 6] = value7; data[size + 7] = value8
        size += 8
    }

    override fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte, value7: Byte, value8: Byte, value9: Byte) {
        ensureSize(9)
        data[size + 0] = value1; data[size + 1] = value2; data[size + 2] = value3; data[size + 3] = value4; data[size + 4] = value5; data[size + 5] = value6; data[size + 6] = value7; data[size + 7] = value8; data[size + 8] = value9
        size += 9
    }

    override fun add(value1: Byte, value2: Byte, value3: Byte, value4: Byte, value5: Byte, value6: Byte, value7: Byte, value8: Byte, value9: Byte, value10: Byte) {
        ensureSize(10)
        data[size + 0] = value1; data[size + 1] = value2; data[size + 2] = value3; data[size + 3] = value4; data[size + 4] = value5; data[size + 5] = value6; data[size + 6] = value7; data[size + 7] = value8; data[size + 8] = value9; data[size + 9] = value10
        size += 10
    }


    override fun free() {
        DATA[this] = null
    }

    private companion object {
        private val DATA = HeapByteList::data.field
        private const val DEFAULT_INITIAL_SIZE = 1024
    }
}
