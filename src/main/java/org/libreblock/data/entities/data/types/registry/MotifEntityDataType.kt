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

package org.libreblock.data.entities.data.types.registry

import org.libreblock.data.registries.Motif
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

object MotifEntityDataType : RegistryEntityDataType<Motif> {

    /** `ID or Painting Variant`: an inline variant's width and height are varints. */
    override fun read(buffer: PlayInByteBuffer): Motif {
        val id = buffer.readVarInt()
        if (id != 0) return buffer.session.registries.motif.getOrNull(id - 1) ?: throw IllegalArgumentException("Unknown painting variant $id")
        val width = buffer.readVarInt()
        val height = buffer.readVarInt()
        val asset = buffer.readMetadataIdentifier()
        Codecs.optional(Codecs.TEXT).read(buffer)
        Codecs.optional(Codecs.TEXT).read(buffer)
        return Motif(asset, width, height)
    }
}
