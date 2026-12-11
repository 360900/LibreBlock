/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.chat

import org.libreblock.data.chat.filter.ChatFilter
import org.libreblock.data.chat.signature.MessageSignature
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readChatType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class SignedChatMessageS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val globalIndex = buffer.readVarInt()
    val sender = buffer.readUUID()
    val index = buffer.readVarInt()
    val signature = buffer.readOptional { MessageSignature(buffer.readSignatureData()) }
    val content = buffer.readStringMax(MAX_CONTENT)
    val sent = buffer.readInstant()
    val salt = buffer.readLong()
    val lastSeen = buffer.readArray(buffer.readVarInt().also { check(it in 0..MAX_LAST_SEEN) { "Last seen count $it outside 0..$MAX_LAST_SEEN" } }) { buffer.readPackedSignature() }.toList()
    val unsignedContent = buffer.readOptional { buffer.readNbtChatComponent() }
    val filter = (ChatFilter.VALUES.getOrNull(buffer.readVarInt()) ?: ChatFilter.UNFILTERED).reader.invoke(buffer)
    val type = buffer.readChatType()
    val senderName = buffer.readNbtChatComponent()
    val targetName = buffer.readOptional { buffer.readNbtChatComponent() }

    override fun handle(session: PlaySession) {
        session.secureChat.receive(this)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Player chat (index=$globalIndex, sender=$sender, content=$content, signature=$signature)" }
    }

    companion object {
        const val MAX_CONTENT = 256
        const val MAX_LAST_SEEN = 20
    }
}
