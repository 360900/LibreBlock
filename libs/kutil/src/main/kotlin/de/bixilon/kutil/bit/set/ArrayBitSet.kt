/*
 * Minosoft
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.kutil.bit.set

import de.bixilon.kutil.primitive.ByteUtil.bitCount
import java.util.*

class ArrayBitSet(private var data: ByteArray) : BitSet {
    override val capacity = data.size * Byte.SIZE_BITS
    override val size get() = size()
    override val length get() = length()

    constructor(capacity: Int) : this(ByteArray((capacity + Byte.SIZE_BITS - 1) / Byte.SIZE_BITS))

    override operator fun get(index: Int): Boolean {
        checkIndex(index)
        val offset = index / Byte.SIZE_BITS
        val data = this.data[offset]
        val mask = 1 shl (index % Byte.SIZE_BITS)
        return (data.toInt() and mask) != 0
    }

    override operator fun set(index: Int, value: Boolean) {
        checkIndex(index)
        val offset = index / Byte.SIZE_BITS
        val data = this.data[offset].toInt()
        val mask = 1 shl (index % Byte.SIZE_BITS)
        this.data[offset] = (if (value) data or mask else data and mask.inv()).toByte()
    }

    override fun clear() {
        Arrays.fill(data, 0)
    }

    override fun setAll() {
        Arrays.fill(data, -1)
    }

    private fun length(): Int {
        var max = 0
        for ((index, byte) in data.withIndex()) {
            if (byte == 0.toByte()) continue

            max = (index * Byte.SIZE_BITS) + (Byte.SIZE_BITS - byte.countLeadingZeroBits())
        }
        return max
    }

    private fun size(): Int {
        var count = 0
        for (byte in data) {
            count += byte.bitCount()
        }
        return count
    }

    override fun toString() = "ArrayBitSet(capacity=$capacity)"


    override fun clone(): ArrayBitSet {
        return ArrayBitSet(data.clone())
    }

    override fun hashCode(): Int {
        return data.contentHashCode()
    }

    override fun equals(other: Any?): Boolean {
        if (other !is ArrayBitSet) return false
        return data.contentEquals(other.data)
    }

    override fun toByteArray() = this.data


    private inline fun checkIndex(index: Int) {
        if (index < 0 || index >= capacity) throw IndexOutOfBoundsException("Index out of bounds $index")
    }
}
