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

package org.libreblock.data.chat.message

import org.libreblock.data.chat.ChatTrust
import org.libreblock.data.chat.filter.Filter
import org.libreblock.data.chat.sender.MessageSender
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import java.time.Instant

class SignedChatMessage(
    session: PlaySession,
    val message: String,
    type: ChatMessageType,
    override val sender: MessageSender,
    parameters: Map<ChatParameter, ChatComponent>,
    val filter: Filter?,
    val sent: Instant,
    val received: Instant,
    override val signature: ByteArray?,
    val trust: ChatTrust,
) : FormattedChatMessage(session, type, parameters), ChatMessage, PlayerSentMessage
