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
package org.libreblock.protocol.packets.s2c.common

import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ServerLinksS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val links = ArrayList<Link>().apply {
        val count = buffer.readVarInt()
        require(count >= 0) { "Negative server link count: $count" }
        repeat(count) { add(Link(buffer.readLabel(), buffer.readString())) }
    }

    sealed interface Label {
        data class BuiltIn(val id: Int) : Label
        data class Custom(val text: ChatComponent) : Label
    }

    data class Link(
        val label: Label,
        val url: String,
    )

    private fun PlayInByteBuffer.readLabel(): Label {
        if (readBoolean()) {
            val id = readVarInt()
            return Label.BuiltIn(if (id in 0..9) id else 0)
        }
        return Label.Custom(readNbtChatComponent(512, registryAccess = false))
    }

    override fun handle(session: PlaySession) {
        session.serverLinks = links.mapNotNull { ServerLink.of(it) }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Server links (links=$links)" }
    }
}
