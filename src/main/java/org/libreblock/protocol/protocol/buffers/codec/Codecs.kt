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

package org.libreblock.protocol.protocol.buffers.codec

import java.util.*
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderOr
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderSet

/** Building blocks for [NetworkCodec]s, named after the public protocol documentation's data types. */
@Suppress("UNCHECKED_CAST")
object Codecs {
    val BOOLEAN = of({ readBoolean() }, { writeBoolean(it) })
    val BYTE = of({ readByte().toInt() }, { writeByte(it) })
    val UNSIGNED_BYTE = of({ readUnsignedByte() }, { writeByte(it) })
    val SHORT = of({ readShort().toInt() }, { writeShort(it) })
    val INT = of({ readInt() }, { writeInt(it) })
    val LONG = of({ readLong() }, { writeLong(it) })
    val FLOAT = of({ readFloat() }, { writeFloat(it) })
    val DOUBLE = of({ readDouble() }, { writeDouble(it) })
    val VAR_INT = of({ readVarInt() }, { writeVarInt(it) })
    val VAR_LONG = of({ readWideVarLong() }, { writeVarLong(it) })
    val STRING = of({ readString() }, { writeString(it) })
    val IDENTIFIER = of<String>({ ResourceLocationUtil.identifier(readString()).toString() }, { writeString(ResourceLocationUtil.identifier(it).toString()) })
    val UUID = of<UUID>({ readUUID() }, { writeUUID(it) })
    val BYTE_ARRAY = of({ readByteArray() }, { writeByteArray(it) })
    val POSITION = LONG

    /** Unnamed network NBT; text components are NBT too. */
    val NBT = of<Any?>({ readNBTTag(false, false) }, { writeNBT(it, false, false) })
    val TEXT = NBT

    /** A text component with quota: the same bytes with a 2097152-byte accounted size and depth 512. */
    val TEXT_WITH_QUOTA = of<Any?>({ readNbt(2097152, 512, accounted = true) }, { writeNBT(it, false, false) })

    /** No data. */
    val UNIT = of<Unit>({ }, { })

    /** `ID Set`: a tag or listed registry ids. */
    val ID_SET = object : NetworkCodec<IdSet> {
        override fun read(buffer: InByteBuffer) = buffer.readHolderSet()

        override fun write(buffer: OutByteBuffer, value: IdSet) {
            val ids = value.ids
            if (ids == null) {
                buffer.writeVarInt(0); buffer.writeString(value.tag!!)
            } else {
                buffer.writeVarInt(ids.size + 1); ids.forEach { buffer.writeVarInt(it) }
            }
        }
    }

    fun <T> of(read: InByteBuffer.() -> T, write: OutByteBuffer.(T) -> Unit) = object : NetworkCodec<T> {
        override fun read(buffer: InByteBuffer) = buffer.read()
        override fun write(buffer: OutByteBuffer, value: T) = buffer.write(value)
    }

    /** Resolved on first use, for recursive formats. */
    fun <T> lazy(codec: () -> NetworkCodec<T>) = object : NetworkCodec<T> {
        private val delegate by kotlin.lazy(codec)
        override fun read(buffer: InByteBuffer) = delegate.read(buffer)
        override fun write(buffer: OutByteBuffer, value: T) = delegate.write(buffer, value)
    }

    /** `Prefixed Optional X`. */
    fun <T> optional(codec: NetworkCodec<T>) = of({ if (readBoolean()) codec.read(this) else null }, { writeBoolean(it != null); if (it != null) codec.write(this, it) })

    /** `Prefixed Array of X`. */
    fun <T> list(codec: NetworkCodec<T>) = of({ List(readVarInt()) { codec.read(this) } }, { writeVarInt(it.size); it.forEach { value -> codec.write(this, value) } })

    /** Fixed-size `Array of X`. */
    fun <T> array(size: Int, codec: NetworkCodec<T>) = of({ List(size) { codec.read(this) } }, { check(it.size == size); it.forEach { value -> codec.write(this, value) } })

    fun <K, V> map(key: NetworkCodec<K>, value: NetworkCodec<V>) = of({ (0 until readVarInt()).associate { key.read(this) to value.read(this) } }, {
        writeVarInt(it.size); for ((k, v) in it) { key.write(this, k); value.write(this, v) }
    })

    /** `ID or X`: a registry id ([IdOr.id] >= 0) or an inline value. */
    fun <T> idOr(codec: NetworkCodec<T>) = of({ readHolderOr(null) { codec.read(this) } }, {
        writeVarInt(it.id + 1); if (it.id < 0) codec.write(this, it.value as T)
    })

    /** Fields in order, read into a map by name. */
    fun record(vararg fields: Pair<String, NetworkCodec<*>>) = of<Map<String, Any?>>({ fields.associate { (name, codec) -> name to codec.read(this) } }, {
        for ((name, codec) in fields) (codec as NetworkCodec<Any?>).write(this, it[name])
    })

    /** A VarInt type followed by that type's [record] fields; the type is stored as [TYPE]. */
    fun dispatch(types: List<NetworkCodec<Map<String, Any?>>>) = of({ val type = readVarInt(); types[type].read(this) + (TYPE to type) }, {
        val type = it[TYPE] as Int; writeVarInt(type); types[type].write(this, it)
    })

    /** VarInt enum: its ordinal. */
    val ENUM = VAR_INT

    /** `Prefixed Optional` written as one boolean choosing [left] or [right]. */
    fun <L, R> either(left: NetworkCodec<L>, right: NetworkCodec<R>) = of({ if (readBoolean()) Either(true, left.read(this)) else Either(false, right.read(this)) }, {
        writeBoolean(it.left); if (it.left) left.write(this, it.value as L) else right.write(this, it.value as R)
    })

    const val TYPE = "type"

    data class IdOr<T>(val id: Int, val value: T?)
    data class IdSet(val tag: String?, val ids: IntArray?, val tagSet: Any? = null) {
        override fun equals(other: Any?): Boolean {
            if (other !is IdSet) return false
            if (tagSet != null && other.tagSet != null) return tagSet === other.tagSet
            return other.tag == tag && other.ids.contentEquals(ids)
        }
        override fun hashCode() = Objects.hash(tag, ids?.contentHashCode())
    }

    data class Either(val left: Boolean, val value: Any?)
}
