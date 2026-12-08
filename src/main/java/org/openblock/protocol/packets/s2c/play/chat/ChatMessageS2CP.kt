/*
 * OpenBlock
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
package org.openblock.protocol.packets.s2c.play.chat

import org.openblock.data.chat.ChatUtil.getMessageSender
import org.openblock.data.chat.message.ChatMessage
import org.openblock.data.chat.message.PlayerChatMessage
import org.openblock.data.chat.message.SimpleChatMessage
import org.openblock.data.chat.type.DefaultMessageTypes
import org.openblock.data.registries.chat.ChatMessageType
import org.openblock.data.text.ChatComponent
import org.openblock.data.text.formatting.color.ChatColors
import org.openblock.modding.event.events.chat.ChatMessageEvent
import org.openblock.protocol.network.session.play.PlaySession
import org.openblock.protocol.packets.s2c.PlayS2CPacket
import org.openblock.protocol.protocol.ProtocolVersions
import org.openblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.openblock.util.KUtil
import org.openblock.util.logging.Log
import org.openblock.util.logging.LogLevels
import org.openblock.util.logging.LogMessageType
import java.util.*

class ChatMessageS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val text: ChatComponent = buffer.readNbtChatComponent()
    var type: ChatMessageType = buffer.session.registries.messageType[DefaultMessageTypes.CHAT]!!
        private set
    var sender: UUID? = null
        private set
    var overlay: Boolean = false
        private set

    init {
        if (buffer.versionId >= ProtocolVersions.V_14W04A) {
            if (buffer.versionId >= ProtocolVersions.V_1_19_1_PRE2) {
                overlay = buffer.readBoolean()
            } else {
                type = buffer.readRegistryItem(buffer.session.registries.messageType)
                if (buffer.versionId >= ProtocolVersions.V_20W21A && buffer.versionId < ProtocolVersions.V_22W17A) {
                    sender = buffer.readUUID()
                }
            }
        }
        text.setFallbackColor(ChatColors.WHITE)
    }

    override fun handle(session: PlaySession) {
        val type = if (overlay) session.registries.messageType[DefaultMessageTypes.GAME]!! else type
        val sender = sender
        val message: ChatMessage = if (sender == null || sender == KUtil.NULL_UUID) {
            SimpleChatMessage(text, type)
        } else {
            PlayerChatMessage(text, type, session.getMessageSender(sender))
        }
        session.events.fire(ChatMessageEvent(session, message))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Chat message (text=\"$text\", sender=$sender, overlay=$overlay)" }
    }
}
