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
package org.libreblock.protocol.protocol.buffers

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.compression.zlib.GzipUtil.compress
import kotlin.math.abs
import kotlin.math.ceil
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.InByteBuffer.Companion.LP_CONTINUATION
import org.libreblock.protocol.protocol.buffers.InByteBuffer.Companion.LP_MAX
import org.libreblock.protocol.protocol.buffers.InByteBuffer.Companion.LP_SCALE_BITS
import org.libreblock.util.json.Jackson
import org.libreblock.util.nbt.ModifiedUtf8
import org.libreblock.util.nbt.tag.NBTTagTypes
import org.libreblock.util.nbt.tag.NBTUtil.nbtType

open class OutByteBuffer : de.bixilon.kutil.buffer.bytes.out.OutByteBuffer {

    constructor() : super()
    constructor(buffer: OutByteBuffer) : super(buffer)

    fun writeJson(json: Any) {
        writeString(Jackson.MAPPER.writeValueAsString(json))
    }

    fun writeChatComponent(chatComponent: ChatComponent) {
        writeJson(chatComponent.toJson())
    }


    override fun writeString(string: String) {
        check(string.length <= ProtocolDefinition.STRING_MAX_LENGTH) { "String max string length exceeded ${string.length} > ${ProtocolDefinition.STRING_MAX_LENGTH}" }
        val bytes = string.encodeNetwork()
        writeVarInt(bytes.size)
        writeBareByteArray(bytes)
    }

    override fun writeFloat(float: Float) {
        writeInt(float.toRawBits())
    }

    override fun writeDouble(double: Double) {
        writeLong(double.toRawBits())
    }

    protected fun writeNBTTagType(type: NBTTagTypes) {
        writeByte(type.ordinal)
    }

    fun writeNBT(nbt: Any?, compressed: Boolean, named: Boolean) {
        if (compressed) {
            if (nbt == null) {
                writeShort(-1)
                return
            }
            val out = OutByteBuffer()
            out.writeNBT(nbt, false, named)

            val compressed = out.data.toArray().compress() // TODO: Optimize (reduce allocations)

            writeShort(compressed.size)
            writeBareByteArray(compressed)
            return
        }
        if (nbt is Map<*, *>) {
            if (nbt.isEmpty()) {
                return writeNBTTag(null)
            }
            writeNBTTagType(NBTTagTypes.COMPOUND)
            if (named) {
                writeShort(0) // Length of compound tag name
            }
            writeNBTTag(nbt, false)
            return
        }
        writeNBTTag(nbt)
    }

    fun writeNBTTag(tag: Any?, writeType: Boolean = true) {
        fun writeNBTTagType(type: NBTTagTypes) {
            if (!writeType) {
                return
            }
            this.writeNBTTagType(type)
        }

        val type = tag.nbtType
        writeNBTTagType(type)
        if (type == NBTTagTypes.END) {
            return
        }
        when (tag) {
            is Byte -> writeByte(tag)
            is Short -> writeShort(tag)
            is Int -> writeInt(tag)
            is Long -> writeLong(tag)
            is Float -> writeFloat(tag)
            is Double -> writeDouble(tag)
            is ByteArray -> {
                writeInt(tag.size)
                writeBareByteArray(tag)
            }

            is CharSequence -> {
                val bytes = ModifiedUtf8.encode(tag.toString())
                if (bytes.size > 0xFFFF) {
                    error("String exceeds max length!")
                }
                writeShort(bytes.size)
                writeBareByteArray(bytes)
            }

            is Collection<*> -> {
                this.writeNBTTagType(
                    if (tag.isEmpty()) {
                        NBTTagTypes.END
                    } else {
                        tag.iterator().next().nbtType
                    }
                )

                writeInt(tag.size)

                for (element in tag) {
                    writeNBTTag(element, false)
                }
            }

            is Map<*, *> -> {
                for ((key, value) in tag) {
                    val valueType = value.nbtType
                    if (valueType == NBTTagTypes.END) {
                        error("NBT does not support null as value in a compound tag!")
                    }
                    this.writeNBTTagType(valueType)
                    writeNBTTag(key?.toString() ?: "", false)
                    writeNBTTag(value, false)
                }
                this.writeNBTTagType(NBTTagTypes.END)
            }

            is IntArray -> {
                writeInt(tag.size)
                writeBareIntArray(tag)
            }

            is LongArray -> {
                writeInt(tag.size)
                writeBareLongArray(tag)
            }
        }
    }

    /** `LpVec3`, see [InByteBuffer.readLpVec3]. */
    fun writeLpVec3(vec: Vec3d) {
        val x = vec.x.lpComponent()
        val y = vec.y.lpComponent()
        val z = vec.z.lpComponent()
        val max = maxOf(abs(x), abs(y), abs(z))
        if (max < 1.0 / LP_MAX) return writeByte(0)
        val scale = ceil(max).toLong()
        val continuation = scale and LP_SCALE_BITS != scale
        val packed = (packLp(z / scale) shl 33) or (packLp(y / scale) shl 18) or (packLp(x / scale) shl 3) or (if (continuation) scale and LP_SCALE_BITS or LP_CONTINUATION else scale)
        writeByte(packed.toInt())
        writeByte((packed shr 8).toInt())
        writeInt((packed shr 16).toInt())
        if (continuation) writeVarInt((scale shr 2).toInt())
    }

    private fun packLp(value: Double) = Math.round((value * 0.5 + 0.5) * LP_MAX)

    private fun Double.lpComponent(): Double {
        if (isNaN()) return 0.0
        return coerceIn(-LP_COMPONENT_MAX, LP_COMPONENT_MAX)
    }

    fun writeResourceLocation(identifier: ResourceLocation) {
        writeString(identifier.toString())
    }

    fun writeVec3d(vec3: Vec3f) {
        writeVec3d(Vec3d(vec3))
    }

    fun writeVec3d(vec3: Vec3d) {
        writeDouble(vec3.x)
        writeDouble(vec3.y)
        writeDouble(vec3.z)
    }

    fun writeVec3f(vec3: Vec3f) {
        writeFloat(vec3.x)
        writeFloat(vec3.y)
        writeFloat(vec3.z)
    }

    companion object {
        const val LP_COMPONENT_MAX = 17179869183.0 // 2^34 - 1
    }
}
