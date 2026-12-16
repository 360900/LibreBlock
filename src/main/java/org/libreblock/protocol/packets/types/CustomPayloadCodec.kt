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
package org.libreblock.protocol.packets.types

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.protocol.buffers.InByteBuffer

object CustomPayloadCodec {
    const val CLIENTBOUND_LIMIT = 1048576
    const val SERVERBOUND_LIMIT = 32767

    fun read(buffer: InByteBuffer, channel: ResourceLocation, serverbound: Boolean): ByteArray {
        val start = buffer.offset
        when (channel.toString()) {
            "minecraft:brand" -> {
                buffer.readString()
                require(buffer.remaining == 0) { "Extra custom payload data" }
            }

            "minecraft:mod_list" -> if (serverbound) {
                readModList(buffer)
                require(buffer.remaining == 0) { "Extra custom payload data" }
            } else {
                readUnknown(buffer, CLIENTBOUND_LIMIT)
            }

            else -> readUnknown(buffer, if (serverbound) SERVERBOUND_LIMIT else CLIENTBOUND_LIMIT)
        }
        return buffer.data.array.copyOfRange(start, buffer.offset)
    }

    fun validate(channel: ResourceLocation, data: ByteArray, serverbound: Boolean) {
        val buffer = InByteBuffer(data)
        read(buffer, channel, serverbound)
        require(buffer.offset - buffer.data.offset == data.size) { "Extra custom payload data" }
    }

    private fun readUnknown(buffer: InByteBuffer, limit: Int) {
        val remaining = buffer.data.size - (buffer.offset - buffer.data.offset)
        require(remaining <= limit) { "Custom payload too large: $remaining > $limit" }
        buffer.readRemaining()
    }

    private fun readModList(buffer: InByteBuffer) {
        val mods = buffer.readVarInt()
        require(mods in 0..8192) { "Invalid mod count: $mods" }
        repeat(mods) {
            buffer.readResourceLocation()
            val properties = buffer.readVarInt()
            require(properties in 0..32) { "Invalid mod property count: $properties" }
            repeat(properties) {
                buffer.readResourceLocation()
                readStringLimit(buffer, 128)
            }
        }
    }

    private fun readStringLimit(buffer: InByteBuffer, max: Int): String {
        val length = buffer.readVarInt()
        require(length in 0..max * 4) { "String too long: $length" }
        val value = buffer.readString(length)
        require(value.length <= max) { "String too long: ${value.length} > $max" }
        return value
    }
}
