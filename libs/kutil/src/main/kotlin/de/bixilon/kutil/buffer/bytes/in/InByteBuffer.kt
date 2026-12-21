/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package de.bixilon.kutil.buffer.bytes.`in`

import de.bixilon.kutil.array.ArrayUtil.cast
import de.bixilon.kutil.base64.Base64Util.toBase64
import de.bixilon.kutil.buffer.ByteOrder
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.uuid.UUIDUtil.toUUID
import java.nio.charset.StandardCharsets
import java.util.*


open class InByteBuffer(
    val data: ArbitraryByteArray,
    val order: ByteOrder = ByteOrder.BIG_ENDIAN,
) {
    var offset = data.offset

    constructor(data: ByteArray, order: ByteOrder = ByteOrder.BIG_ENDIAN) : this(ArbitraryByteArray(data), order)
    constructor(buffer: InByteBuffer) : this(buffer.data.clone(), buffer.order) {
        this.offset = buffer.offset
    }

    val size get() = data.size
    val remaining get() = size - (offset - data.offset)

    open fun readLength() = readVarInt()

    inline fun <reified T> readArray(length: Int = readLength(), reader: () -> T): Array<T> {
        require(length, 1) // 1 byte is the minimum length
        val array: Array<T?> = arrayOfNulls(length)
        for (i in 0 until length) {
            array[i] = reader()
        }
        return array.cast()
    }

    inline fun <reified T> readSet(length: Int = readLength(), reader: () -> T): Set<T> {
        require(length, 1) // 1 byte is the minimum length
        val set: MutableSet<T> = LinkedHashSet(length)
        for (i in 0 until length) {
            set += reader()
        }
        return set
    }

    inline fun <reified K, reified V> readMap(length: Int = readLength(), key: () -> K, value: () -> V): Map<K, V> {
        require(length, 2) // 2 bytes is the minimum length
        val map: MutableMap<K, V> = LinkedHashMap(length)
        for (i in 0 until length) {
            map[key()] = value()
        }
        return map
    }

    fun require(count: Int, single: Int) {
        val next = offset - data.offset + count.toLong() * single
        if (next > data.size) throw ByteBufferUnderflowException(next, size)
    }

    fun readByte(): Byte {
        val position = (offset - data.offset)
        if (position >= size) {
            throw ByteBufferUnderflowException(position.toLong(), size)
        }
        return data[offset++]
    }

    open fun readByteArray(array: ByteArray) = readByteArray(array, 0, array.size)
    open fun readByteArray(array: ByteArray, offset: Int = 0, length: Int) {
        require(length, 1)
        if (offset + array.size < length) throw IllegalArgumentException("Provided array has not enough capacity! (required: ${offset + array.size}, length=$length)")
        System.arraycopy(data.array, this.offset, array, offset, length)
        this.offset += length
    }

    open fun readByteArray(length: Int = readLength()): ByteArray {
        require(length, 1)
        val array = ByteArray(length)
        readByteArray(array)
        return array
    }

    fun readUnsignedByte(): Int {
        return readByte().toInt() and ((1 shl Byte.SIZE_BITS) - 1)
    }

    fun readShort() = when (this.order) {
        ByteOrder.BIG_ENDIAN -> (readUnsignedByte() shl Byte.SIZE_BITS or readUnsignedByte()).toShort()
        ByteOrder.LITTLE_ENDIAN -> (readUnsignedByte() or (readUnsignedByte() shl Byte.SIZE_BITS)).toShort()
    }

    fun readShortArray(length: Int = readLength()): ShortArray {
        require(length, Short.SIZE_BYTES)
        val array = ShortArray(length)
        for (i in 0 until length) {
            array[i] = readShort()
        }
        return array
    }

    fun readUnsignedShort(): Int {
        return readShort().toInt() and ((1 shl Short.SIZE_BITS) - 1)
    }

    fun readInt() = when (this.order) {
        ByteOrder.BIG_ENDIAN -> readUnsignedShort() shl Short.SIZE_BITS or readUnsignedShort()
        ByteOrder.LITTLE_ENDIAN -> readUnsignedShort() or (readUnsignedShort() shl Short.SIZE_BITS)
    }

    fun readIntArray(length: Int = readLength()): IntArray {
        require(length, Int.SIZE_BYTES)
        val array = IntArray(length)
        for (i in 0 until length) {
            array[i] = readInt()
        }
        return array
    }

    fun readUnsignedInt(): Long {
        return readInt().toLong() and ((1L shl Int.SIZE_BITS) - 1)
    }


    fun readVarInt(): Int {
        var index = 0
        var result = 0
        var read: Int
        do {
            read = readUnsignedByte()
            result = result or (read and 0x7F shl (Byte.SIZE_BITS - 1) * index)
            index++
            require(index <= Int.SIZE_BYTES + 1) { "VarInt is too big" }
        } while (read and 0x80 != 0)

        return result
    }


    fun readVarIntArray(length: Int = readLength()): IntArray {
        require(length, 1) // 1 is the minimum length
        val array = IntArray(length)
        for (i in 0 until length) {
            array[i] = readVarInt()
        }
        return array
    }


    fun readLong() = when (this.order) {
        ByteOrder.BIG_ENDIAN -> readUnsignedInt() shl Int.SIZE_BITS or readUnsignedInt()
        ByteOrder.LITTLE_ENDIAN -> readUnsignedInt() or (readUnsignedInt() shl Int.SIZE_BITS)
    }

    fun readLongArray(length: Int = readLength()): LongArray {
        require(length, Long.SIZE_BYTES)
        val array = LongArray(length)
        for (i in 0 until length) {
            array[i] = readLong()
        }
        return array
    }

    fun readLongArray(target: LongArray, length: Int = readLength()) {
        require(length, Long.SIZE_BYTES) // 1 is the minimum length
        for (i in 0 until length) {
            target[i] = readLong()
        }
    }


    fun readVarLong(): Long {
        var index = 0
        var result = 0L
        var read: Int
        do {
            read = readUnsignedByte()
            result = result or ((read and 0x7F shl (Byte.SIZE_BITS - 1) * index).toLong())
            index++
            require(index <= Long.SIZE_BYTES + 1) { "VarLong is too big" }
        } while (read and 0x80 != 0)

        return result
    }

    fun readVarLongArray(length: Int = readLength()): LongArray {
        require(length, 1) // 1 is the minimum length
        val array = LongArray(length)
        for (i in 0 until length) {
            array[i] = readVarLong()
        }
        return array
    }

    open fun readFloat(): Float {
        return Float.fromBits(readInt())
    }

    fun readFloatArray(length: Int = readLength()): FloatArray {
        require(length, Float.SIZE_BYTES) // 1 is the minimum length
        val array = FloatArray(length)
        for (i in 0 until length) {
            array[i] = readFloat()
        }
        return array
    }


    open fun readDouble(): Double {
        return Double.fromBits(readLong())
    }

    fun readDoubleArray(length: Int = readLength()): DoubleArray {
        require(length, Double.SIZE_BYTES) // 1 is the minimum length
        val array = DoubleArray(length)
        for (i in 0 until length) {
            array[i] = readDouble()
        }
        return array
    }


    fun readBoolean(): Boolean {
        return readUnsignedByte() != 0
    }

    open fun readString(length: Int = readLength()): String {
        return String(readByteArray(length), StandardCharsets.UTF_8)
    }

    fun readNullString(length: Int = readLength()): String? {
        val string = readString(length)
        if (string.isBlank()) {
            return null
        }
        return string
    }

    fun readUUID(): UUID {
        return UUID(readLong(), readLong())
    }

    fun readUUIDString(): UUID {
        return readString().toUUID()
    }

    fun readRemaining(): ByteArray {
        return readByteArray(length = remaining)
    }

    fun readBase64(length: Int = remaining): String {
        return readByteArray(length).toBase64()
    }

    inline fun <T> readOptional(reader: InByteBuffer.() -> T): T? {
        return if (readBoolean()) reader.invoke(this) else null
    }
}
