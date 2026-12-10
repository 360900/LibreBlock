/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.common

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ChannelS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val channel = buffer.readResourceLocation()

    val data: ByteArray = if (channel == BRAND) {
        buffer.readString().toByteArray(Charsets.UTF_8) // the brand is one string, not a byte-counted payload
    } else {
        check(buffer.remaining <= MAX_DATA) { "Custom payload with ${buffer.remaining} bytes above $MAX_DATA" }
        buffer.readRemaining()
    }

    override fun handle(session: PlaySession) {
        session.channels.play.handle(channel, data)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Channel (channel=$channel, size=${data.size})" }
    }

    companion object {
        val BRAND = ResourceLocation("minecraft", "brand")
        const val MAX_DATA = 1048576
    }
}
