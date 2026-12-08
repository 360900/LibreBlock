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
import org.libreblock.data.chat.filter.Filter
import org.libreblock.data.chat.message.SignedChatMessage
import org.libreblock.data.chat.signature.lastSeen.IndexedMessageSignatureData
import org.libreblock.data.chat.signature.lastSeen.MessageSignatureData
import org.libreblock.data.chat.signature.verifyer.MessageVerifyUtil
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ChatMessageSender
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.time.Instant
import java.util.*

class SignedChatMessageS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val message = buffer.readSignedMessage()


    fun PlayInByteBuffer.readSender(): ChatMessageSender {
        return ChatMessageSender(readUUID(), readChatComponent(), if (versionId >= ProtocolVersions.V_22W18A) readOptional { readChatComponent() } else null)
    }


    fun PlayInByteBuffer.readLastSeenMessage(): MessageSignatureData {
        return MessageSignatureData(readUUID(), readByteArray())
    }

    fun PlayInByteBuffer.readIndexedLastSeenMessage(): IndexedMessageSignatureData {
        val id = readVarInt() - 1
        var signature: ByteArray? = null
        if (id == -1) {
            signature = readSignatureData()
        }
        return IndexedMessageSignatureData(id, signature)
    }

    private fun PlayInByteBuffer.readLegacySignedMessage(): SignedChatMessage {
        val parameters: MutableMap<ChatParameter, ChatComponent> = mutableMapOf()
        val message = readString()
        parameters[ChatParameter.CONTENT] = TextComponent(message)

        val unsigned = if (versionId >= ProtocolVersions.V_22W19A) readOptional { readString() } else null
        val type = readRegistryItem(session.registries.messageType)
        val sender = readSender()

        parameters[ChatParameter.SENDER] = sender.name
        sender.team?.let { parameters[ChatParameter.TARGET] = it }

        val sent = readInstant()
        val salt = readLong()
        val signature = readSignatureData()

        val received = Instant.now()

        val error = MessageVerifyUtil.verifyMessage(session.version, sent, received, versionId, salt, message, sender.uuid)


        return SignedChatMessage(session, message, type, session.getMessageSender(sender.uuid), parameters, null, error, sent, received)
    }

    fun PlayInByteBuffer.readSignedMessage(): SignedChatMessage {
        if (versionId < ProtocolVersions.V_1_19_1_PRE4) {
            return readLegacySignedMessage()
        }

        val parameters: MutableMap<ChatParameter, ChatComponent> = mutableMapOf()
        val senderUUID: UUID = if (versionId >= ProtocolVersions.V_22W42A) {
            readUUID()
        } else {
            val header = readMessageHeader()
            header.sender
        }
        val index: Int = if (versionId >= ProtocolVersions.V_22W42A) readVarInt() else -1
        val signature = if (versionId >= ProtocolVersions.V_22W42A) readOptional { readSignatureData() } else readSignatureData()


        val message = readChatComponent().message
        if (versionId >= ProtocolVersions.V_1_19_1_PRE5 && versionId < ProtocolVersions.V_22W42A) {
            readOptional { readNbtChatComponent() } // formatted text
        }

        val sent = readInstant()
        val salt = readLong()
        val lastSeen = readArray { if (versionId >= ProtocolVersions.V_22W42A) readIndexedLastSeenMessage() else readLastSeenMessage() }

        parameters[ChatParameter.CONTENT] = TextComponent(message)
        val unsigned = readOptional { readNbtChatComponent() }
        var filter: Filter? = null
        if (versionId >= ProtocolVersions.V_1_19_1_RC3) {
            filter = ChatFilter[readVarInt()].reader.invoke(this)
        }
        val type = readRegistryItem(session.registries.messageType)

        readChatMessageParameters(parameters)

        val sender = session.getMessageSender(senderUUID)
        val received = Instant.now()

        val error = MessageVerifyUtil.verifyMessage(session.version, sent, received, versionId, salt, message, senderUUID)

        return SignedChatMessage(
            session = session,
            message = message,
            type = type,
            sender = sender,
            parameters = parameters,
            filter = filter,
            error = error,
            sent = sent,
            received = received
        )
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
}
