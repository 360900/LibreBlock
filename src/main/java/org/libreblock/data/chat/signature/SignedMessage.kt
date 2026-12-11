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

import org.libreblock.data.chat.filter.Filter
import org.libreblock.data.text.ChatComponent
import java.time.Instant
import java.util.*

data class MessageLink(val index: Int, val sender: UUID, val session: UUID) {

    fun isDescendantOf(other: MessageLink) = index > other.index && sender == other.sender && session == other.session

    companion object {
        val NIL = UUID(0L, 0L)

        fun unsigned(sender: UUID) = MessageLink(0, sender, NIL)
    }
}

data class MessageBody(val content: String, val timestamp: Instant, val salt: Long, val lastSeen: LastSeenMessageList)

/** A received player chat message (spec protocol/secure-chat statement 22). */
data class SignedMessage(
    val link: MessageLink,
    val signature: MessageSignature?,
    val body: MessageBody,
    val unsigned: ChatComponent?,
    val filter: Filter,
)
