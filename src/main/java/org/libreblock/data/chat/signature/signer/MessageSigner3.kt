/*
 * LibreBlock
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

package org.libreblock.data.chat.signature.signer

import org.libreblock.data.chat.signature.ChatSignatureProperties.SIGNATURE_SIZE
import org.libreblock.data.chat.signature.LastSeenMessageList
import org.libreblock.data.chat.signature.MessageBody
import org.libreblock.data.chat.signature.MessageLink
import org.libreblock.data.chat.signature.MessageSignature
import org.libreblock.protocol.protocol.encryption.ProtocolCrypto
import java.security.PrivateKey
import java.time.Instant
import java.util.*

/** Signing chain of a chat session (spec protocol/secure-chat statements 10 to 12). */
class MessageSigner3(
    val sessionId: UUID,
    private var index: Int = 0,
) {
    private var ended = false

    @Synchronized
    fun sign(key: PrivateKey, sender: UUID, body: MessageBody): MessageSignature? {
        if (ended) return null
        val link = MessageLink(index, sender, sessionId)
        if (index == Int.MAX_VALUE) ended = true else index++

        val signature = ProtocolCrypto.createChatSignature()
        signature.initSign(key)
        signature.update(MessageSigningUtil.payload(link, body))
        val bytes = signature.sign()
        check(bytes.size == SIGNATURE_SIZE) { "Signature size ${bytes.size} is not $SIGNATURE_SIZE" }
        return MessageSignature(bytes)
    }

    fun signMessage(privateKey: PrivateKey, message: String, salt: Long, sender: UUID, time: Instant, lastSeen: LastSeenMessageList): ByteArray? {
        return sign(privateKey, sender, MessageBody(message, time, salt, lastSeen))?.bytes
    }
}
