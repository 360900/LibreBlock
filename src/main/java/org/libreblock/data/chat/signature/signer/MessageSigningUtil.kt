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

import org.libreblock.data.chat.signature.ChatSignatureProperties.FORMAT_VERSION
import org.libreblock.data.chat.signature.MessageBody
import org.libreblock.data.chat.signature.MessageLink
import org.libreblock.data.chat.signature.MessageSignature
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.protocol.protocol.encryption.ProtocolCrypto
import java.nio.ByteBuffer
import java.security.PublicKey
import java.util.*

/** Signed payload (spec protocol/secure-chat statement 11). */
object MessageSigningUtil {

    private fun ByteBuffer.putUUID(uuid: UUID) = putLong(uuid.mostSignificantBits).putLong(uuid.leastSignificantBits)

    fun payload(link: MessageLink, body: MessageBody): ByteArray {
        val content = body.content.encodeNetwork()
        val lastSeen = body.lastSeen.entries
        val buffer = ByteBuffer.allocate(4 + 16 + 16 + 4 + 8 + 8 + 4 + content.size + 4 + lastSeen.sumOf { it.bytes.size })
        buffer.putInt(FORMAT_VERSION).putUUID(link.sender).putUUID(link.session).putInt(link.index)
        buffer.putLong(body.salt).putLong(Math.floorDiv(body.timestamp.toEpochMilli(), 1000L))
        buffer.putInt(content.size).put(content)
        buffer.putInt(lastSeen.size)
        for (entry in lastSeen) buffer.put(entry.bytes)
        return buffer.array()
    }

    fun verify(key: PublicKey, signature: MessageSignature, link: MessageLink, body: MessageBody) = try {
        val instance = ProtocolCrypto.createChatSignature()
        instance.initVerify(key)
        instance.update(payload(link, body))
        instance.verify(signature.bytes)
    } catch (error: Exception) {
        false
    }
}
