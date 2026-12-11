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

package org.libreblock.data.chat.signature

import org.libreblock.data.chat.signature.ChatSignatureProperties.KEY_EXPIRY_GRACE
import org.libreblock.data.chat.signature.signer.MessageSigningUtil
import org.libreblock.protocol.PlayerPublicKey
import java.time.Instant

/** Sender validators (spec protocol/secure-chat statement 29). Returns null when rejected. */
fun interface MessageValidator {

    fun validate(message: SignedMessage, now: Instant): SignedMessage?

    object RejectAll : MessageValidator {
        override fun validate(message: SignedMessage, now: Instant): SignedMessage? = null
    }

    object AcceptUnsigned : MessageValidator {
        override fun validate(message: SignedMessage, now: Instant) = message.copy(
            link = MessageLink.unsigned(message.link.sender),
            signature = null,
            body = MessageBody(message.body.content, now, 0L, LastSeenMessageList.EMPTY),
        )
    }

    class KeyBased(private val key: PlayerPublicKey) : MessageValidator {
        private var valid = true
        private var last: SignedMessage? = null

        private fun isValid(message: SignedMessage, now: Instant): Boolean {
            if (key.expiresAt.plus(KEY_EXPIRY_GRACE).isBefore(now)) return false
            val signature = message.signature ?: return false
            if (!MessageSigningUtil.verify(key.publicKey, signature, message.link, message.body)) return false
            val last = this.last ?: return true
            return message == last || message.link.isDescendantOf(last.link)
        }

        @Synchronized
        override fun validate(message: SignedMessage, now: Instant): SignedMessage? {
            if (!valid) return null
            if (!isValid(message, now)) {
                valid = false
                return null
            }
            last = message
            return message
        }
    }

    companion object {
        fun fallback(enforce: Boolean) = if (enforce) RejectAll else AcceptUnsigned
    }
}
