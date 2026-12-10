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

import org.libreblock.data.chat.ChatUtil.getMessageSender
import org.libreblock.data.chat.filter.ChatFilter
import org.libreblock.data.chat.message.SignedChatMessage
import org.libreblock.data.chat.signature.lastSeen.IndexedMessageSignatureData
import org.libreblock.data.chat.signature.verifyer.MessageVerifyUtil
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readChatType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.time.Instant

class SignedChatMessageS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val globalIndex = buffer.readVarInt()
    val sender = buffer.readUUID()
    val index = buffer.readVarInt()
    val signature = buffer.readOptional { buffer.readSignatureData() }
    val content = buffer.readStringMax(MAX_CONTENT)
    val sent = buffer.readInstant()
    val salt = buffer.readLong()
    val previousMessages = buffer.readArray(buffer.readVarInt().also { check(it in 0..MAX_LAST_SEEN) { "Last seen count $it outside 0..$MAX_LAST_SEEN" } }) { buffer.readIndexedLastSeenMessage() }
    val unsignedContent = buffer.readOptional { buffer.readNbtChatComponent() }
    val filter = (ChatFilter.VALUES.getOrNull(buffer.readVarInt()) ?: ChatFilter.UNFILTERED).reader.invoke(buffer)
    val type = buffer.readChatType()
    val senderName = buffer.readNbtChatComponent()
    val targetName = buffer.readOptional { buffer.readNbtChatComponent() }

    val parameters: Map<ChatParameter, ChatComponent> = mutableMapOf<ChatParameter, ChatComponent>().apply {
        this[ChatParameter.SENDER] = senderName
        targetName?.let { this[ChatParameter.TARGET] = it }
        this[ChatParameter.CONTENT] = unsignedContent ?: TextComponent(content)
    }

    val message: SignedChatMessage

    init {
        val received = Instant.now()
        message = SignedChatMessage(
            session = buffer.session,
            message = content,
            type = type,
            sender = buffer.session.getMessageSender(sender),
            parameters = parameters,
            filter = filter,
            error = MessageVerifyUtil.verifyMessage(sent, received, salt, content, sender),
            sent = sent,
            received = received,
        )
    }

    fun PlayInByteBuffer.readIndexedLastSeenMessage(): IndexedMessageSignatureData {
        val id = readVarInt() - 1
        var signature: ByteArray? = null
        if (id == -1) {
            signature = readSignatureData()
        }
        return IndexedMessageSignatureData(id, signature)
    }

    override fun handle(session: PlaySession) {
        if (message.error != null) {
            // failed
            Log.log(LogMessageType.CHAT_IN, LogLevels.WARN) { "Signature error: ${message.error}: ${message.text}" }

            if (session.profiles.session.signature.ignoreBadSignedMessages) {
                return
            }
        }
        session.events.fire(ChatMessageEvent(session, message))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Chat message (message=$message)" }
    }

    companion object {
        const val MAX_CONTENT = 256
        const val MAX_LAST_SEEN = 20
    }
}
