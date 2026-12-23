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

package org.libreblock.protocol.packets.c2s.play.chat

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.ItemNbt

class CustomClickActionC2SP(
    val id: ResourceLocation,
    val payload: Any?,
) : PlayC2SPacket {

    constructor(buffer: PlayInByteBuffer) : this(buffer.readResourceLocation(), readPayload(buffer))

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeResourceLocation(id)
        val data = PlayOutByteBuffer(buffer.session).apply { writeNBTTag(ItemNbt.prepare(payload)) }.toArray()
        require(data.size <= 65536) { "Invalid NBT payload length: ${data.size}" }
        buffer.writeVarInt(data.size)
        buffer.writeBareByteArray(data)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Custom click action (id=$id, payload=$payload)" }
    }

    companion object {
        private fun readPayload(buffer: PlayInByteBuffer): Any? {
            val length = buffer.readVarInt()
            require(length in 1..65536) { "Invalid NBT payload length: $length" }
            val data = buffer.readByteArray(length)
            require(buffer.remaining == 0) { "Extra custom click action data" }
            return PlayInByteBuffer(data, buffer.session).readNbt(32768, 16, accounted = true)
        }
    }
}
