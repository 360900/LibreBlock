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

package org.libreblock.protocol.packets.c2s.configuration

import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class KnownPacksC2SP(val packs: Collection<KnownPack>) : PlayC2SPacket {

    constructor(buffer: PlayInByteBuffer) : this(ArrayList<KnownPack>().apply {
        val count = buffer.readVarInt()
        require(count in 0..64) { "Invalid known pack count: $count" }
        repeat(count) { add(KnownPack(buffer.readString(), buffer.readString(), buffer.readString())) }
    })

    override fun write(buffer: PlayOutByteBuffer) {
        require(packs.size <= 64) { "Too many known packs: ${packs.size}" }
        buffer.writeVarInt(packs.size)
        for (pack in packs) {
            buffer.writeString(pack.namespace)
            buffer.writeString(pack.id)
            buffer.writeString(pack.version)
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Known packs (packs=$packs)" }
    }
}
