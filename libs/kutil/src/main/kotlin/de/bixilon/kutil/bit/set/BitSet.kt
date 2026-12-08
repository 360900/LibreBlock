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

import de.bixilon.kutil.array.ByteArrayUtil
import de.bixilon.kutil.array.IntArrayUtil
import de.bixilon.kutil.array.LongArrayUtil


interface BitSet : Cloneable {
    val capacity: Int
    val size: Int
    val length: Int

    operator fun get(index: Int): Boolean

    operator fun set(index: Int, value: Boolean)
    fun clear()
    fun setAll()

    public override fun clone(): BitSet

    fun toByteArray(): ByteArray {
        val length = length
        if (length == 0) return ByteArrayUtil.EMPTY

        val array = ByteArray((length + Byte.SIZE_BITS - 1) / Byte.SIZE_BITS)

        for (index in 0 until length) {
            val offset = index / Byte.SIZE_BITS
            val or = if (this[index]) 1 shl (index % Byte.SIZE_BITS) else 0
            array[offset] = (array[offset].toInt() or or).toByte()
        }

        return array
    }

    fun toIntArray(): IntArray {
        val length = length
        if (length == 0) return IntArrayUtil.EMPTY

        val array = IntArray((length + Int.SIZE_BITS - 1) / Int.SIZE_BITS)

        for (index in 0 until length) {
            val offset = index / Int.SIZE_BITS
            val or = if (this[index]) 1 shl (index % Int.SIZE_BITS) else 0
            array[offset] = (array[offset] or or)
        }

        return array
    }

    fun toLongArray(): LongArray {
        val length = length
        if (length == 0) return LongArrayUtil.EMPTY

        val array = LongArray((length + Long.SIZE_BITS - 1) / Long.SIZE_BITS)

        for (index in 0 until length) {
            val offset = index / Long.SIZE_BITS
            val or = if (this[index]) 1L shl (index % Long.SIZE_BITS) else 0
            array[offset] = (array[offset] or or)
        }

        return array
    }


    companion object {

        fun of(capacity: Int) = when {
            capacity < 0 -> throw IllegalArgumentException("Capacity must be non negative: $capacity")
            capacity == 0 -> EmptyBitSet
            capacity <= Int.SIZE_BITS -> IntBitSet()
            capacity <= Long.SIZE_BITS -> LongBitSet()
            else -> ArrayBitSet(capacity)
        }

        private fun update(set: BitSet, data: ByteArray) {
            for ((index, byte) in data.withIndex()) {
                for (bit in 0 until Byte.SIZE_BITS) {
                    if (byte.toInt() and (1 shl bit) == 0) continue
                    set[index * Byte.SIZE_BITS + bit] = true
                }
            }
        }


        fun of(data: ByteArray) = when {
            data.size == 0 -> EmptyBitSet
            data.size <= Int.SIZE_BYTES -> IntBitSet().apply { update(this, data) }
            data.size <= Long.SIZE_BYTES -> LongBitSet().apply { update(this, data) }
            else -> ArrayBitSet(data)
        }

        fun of(data: IntArray) = when (data.size) {
            0 -> EmptyBitSet
            1 -> IntBitSet(data[0])
            2 -> LongBitSet(data[1].toLong() shl Int.SIZE_BITS or (data[0].toLong() and 0xFFFFFFFFL))
            else -> {
                val set = ArrayBitSet(data.size * Int.SIZE_BITS)

                for (index in 0 until data.size) {
                    if (data[index] == 0) continue
                    for (bit in 0 until Int.SIZE_BITS) {
                        if (data[index] and (1 shl bit) == 0) continue

                        set[index * Int.SIZE_BITS + bit] = true
                    }
                }

                set
            }
        }

        fun of(data: LongArray) = when (data.size) {
            0 -> EmptyBitSet
            1 -> LongBitSet(data[0])
            else -> {
                val set = ArrayBitSet(data.size * Long.SIZE_BITS)

                for (index in 0 until data.size) {
                    if (data[index] == 0L) continue
                    for (bit in 0 until Long.SIZE_BITS) {
                        if (data[index] and (1L shl bit) == 0L) continue

                        set[index * Long.SIZE_BITS + bit] = true
                    }
                }

                set
            }
        }
    }
}
