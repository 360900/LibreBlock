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

package org.libreblock.data.entities.data.types

import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

/** Serializer 41: a full or partial game profile followed by a skin patch, as a map of its parts. */
object ResolvableProfileEntityDataType : EntityDataType<Map<String, Any?>> {

    override fun read(buffer: PlayInByteBuffer): Map<String, Any?> {
        val result = linkedMapOf<String, Any?>()
        if (buffer.readBoolean()) {
            result["profile_kind"] = 1
            result["profile"] = linkedMapOf(
                "uuid" to buffer.readUUID(),
                "username" to buffer.readStringLimit(16),
                "properties" to readProperties(buffer),
            )
        } else {
            result["profile_kind"] = 0
            result["username"] = buffer.readOptional { buffer.readStringLimit(16) }
            result["uuid"] = buffer.readOptional { buffer.readUUID() }
            result["properties"] = readProperties(buffer)
        }
        result["body"] = buffer.readOptional { buffer.readMetadataIdentifier() }
        result["cape"] = buffer.readOptional { buffer.readMetadataIdentifier() }
        result["elytra"] = buffer.readOptional { buffer.readMetadataIdentifier() }
        result["model"] = buffer.readOptional { buffer.readBoolean() }
        return result
    }

    private fun readProperties(buffer: PlayInByteBuffer): List<Map<String, Any?>> {
        val count = buffer.readVarInt()
        require(count <= 16) { "Too many profile properties $count" }
        return List(count.coerceAtLeast(0)) {
            linkedMapOf(
                "name" to buffer.readStringLimit(64),
                "value" to buffer.readStringLimit(32767),
                "signature" to buffer.readOptional { buffer.readStringLimit(1024) },
            )
        }
    }
}
