/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec2.d.Vec2d
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.compression.zlib.GzipUtil.decompress
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.config.DebugOptions
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.tag.NBTTagTypes
import java.nio.charset.StandardCharsets


open class InByteBuffer : de.bixilon.kutil.buffer.bytes.`in`.InByteBuffer {

    constructor(data: ArbitraryByteArray) : super(data)
    constructor(data: ByteArray) : super(data)

    fun readFixedPointNumberInt(): Double {
        return readInt() / 32.0
    }

    override fun readString(length: Int): String {
        val string = String(readByteArray(length), StandardCharsets.UTF_8)
        check(string.length <= ProtocolDefinition.STRING_MAX_LENGTH) { "String max string length exceeded ${string.length} > ${ProtocolDefinition.STRING_MAX_LENGTH}" }
        return string
    }

    fun readJson(): Map<String, Any> {
        return Jackson.MAPPER.readValue(readString(), Jackson.JSON_MAP_TYPE)
    }

    open fun readChatComponent(): ChatComponent {
        val string = readString()
        if (DebugOptions.LOG_RAW_CHAT) {
            Log.log(LogMessageType.CHAT_IN, LogLevels.VERBOSE) { TextComponent(string) }
        }
        return ChatComponent.of(string, null, restricted = true)
    }

    fun readDirection(): Directions {
        return Directions.VALUES[readVarInt()]
    }

    fun readPose(): Poses {
        return Poses[readVarInt()]
    }

    fun readAngle(): Float {
        return (readByte() * ProtocolDefinition.ROTATION_ANGLE_DIVIDER)
    }

    fun readEntityRotation(): EntityRotation {
        return EntityRotation(readAngle(), readAngle())
    }

    fun readVec2f(): Vec2f {
        return Vec2f(readFloat(), readFloat())
    }

    fun readVec2d(): Vec2d {
        return Vec2d(readDouble(), readDouble())
    }

    fun readVec3f(): Vec3f {
        return Vec3f(readFloat(), readFloat(), readFloat())
    }

    open fun readVec3d(): Vec3d {
        return Vec3d(readDouble(), readDouble(), readDouble())
    }

    fun readVec4f(): Vec4f {
        return Vec4f(readFloat(), readFloat(), readFloat(), readFloat())
    }


    /** `LpVec3`: three doubles packed relative to their largest magnitude. */
    fun readLpVec3(): Vec3d {
        val first = readUnsignedByte()
        if (first == 0) return Vec3d.EMPTY
        val second = readUnsignedByte().toLong()
        val packed = (readInt().toLong() and 0xFFFFFFFFL shl 16) or (second shl 8) or first.toLong()
        var scale = first.toLong() and LP_SCALE_BITS
        if (first.toLong() and LP_CONTINUATION != 0L) scale = scale or (readVarInt().toLong() and 0xFFFFFFFFL shl 2)
        return Vec3d(unpackLp(packed shr 3) * scale, unpackLp(packed shr 18) * scale, unpackLp(packed shr 33) * scale)
    }

    private fun unpackLp(value: Long) = minOf((value and 0x7FFF).toDouble(), LP_MAX) * 2.0 / LP_MAX - 1.0

    fun readResourceLocation(): ResourceLocation {
        return ResourceLocation.of(readString())
    }

    fun readChunkPosition(): ChunkPosition {
        return ChunkPosition(readInt(), readInt())
    }

    fun readNBTTag(tagType: NBTTagTypes): Any? {
        return readNBTTag(tagType, 0, offset, Int.MAX_VALUE, Int.MAX_VALUE)
    }

    /** Reads one tag, failing when the nesting reaches past [maxDepth] or the bytes read since [start] pass [maxBytes]. */
    protected fun readNBTTag(tagType: NBTTagTypes, depth: Int, start: Int, maxBytes: Int, maxDepth: Int): Any? {
        check(depth <= maxDepth) { "NBT depth $depth above $maxDepth" }

        val tag = when (tagType) {
            NBTTagTypes.END -> null
            NBTTagTypes.BYTE -> readByte()
            NBTTagTypes.SHORT -> readShort()
            NBTTagTypes.INT -> readInt()
            NBTTagTypes.LONG -> readLong()
            NBTTagTypes.FLOAT -> readFloat()
            NBTTagTypes.DOUBLE -> readDouble()
            NBTTagTypes.BYTE_ARRAY -> readByteArray(readInt())
            NBTTagTypes.STRING -> readString(readUnsignedShort())
            NBTTagTypes.LIST -> {
                val listType = NBTTagTypes[readUnsignedByte()]
                val length = readInt()
                val out: MutableList<Any> = mutableListOf()
                for (i in 0 until length) {
                    readNBTTag(listType, depth + 1, start, maxBytes, maxDepth)?.let { out.add(it) }
                }
                out
            }

            NBTTagTypes.COMPOUND -> {
                val out: MutableMap<String, Any> = mutableMapOf()
                while (true) {
                    val compoundTagType = NBTTagTypes[readUnsignedByte()]
                    if (compoundTagType === NBTTagTypes.END) {
                        // end tag
                        break
                    }
                    val tagName: String = readString(readUnsignedShort())
                    val tag = readNBTTag(compoundTagType, depth + 1, start, maxBytes, maxDepth) ?: continue
                    out[tagName] = tag
                }
                out
            }

            NBTTagTypes.INT_ARRAY -> readIntArray(readInt())
            NBTTagTypes.LONG_ARRAY -> readLongArray(readInt())
        }

        check(offset - start <= maxBytes) { "NBT size ${offset - start} above $maxBytes" }
        return tag
    }

    fun readNBTTag(compressed: Boolean, named: Boolean): Any? {
        if (compressed) {
            val length = readShort().toInt()
            return if (length == -1) {
                // no nbt data here...
                null
            } else {
                InByteBuffer(readByteArray(length).decompress()).readNBTTag(false, named)
            }
        }
        val type = NBTTagTypes[readUnsignedByte()]
        if (type === NBTTagTypes.COMPOUND && named) {
            var name = readString(readUnsignedShort()) // ToDo: Should this name be ignored?
        }
        return readNBTTag(type)
    }

    fun <T : Enum<*>> readEnum(universe: ValuesEnum<T>): T {
        val ordinal = readVarInt()
        return universe[ordinal]
    }

    companion object {
        const val LP_MAX = 32766.0
        const val LP_CONTINUATION = 0x04L
        const val LP_SCALE_BITS = 0x03L
    }
}
