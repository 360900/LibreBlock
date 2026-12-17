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

import org.libreblock.data.chat.ChatUtil
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

open class FormattedChatMessage(
    private val session: PlaySession,
    final override val type: ChatMessageType,
    val parameters: Map<ChatParameter, ChatComponent>,
) : ChatMessage {
    final override val text: ChatComponent = type.chat.decorate(session.languageView, parameters).apply { setFallbackColor(ChatUtil.DEFAULT_CHAT_COLOR) }

    /** The narration decoration of the same parameters (spec ui/chat statements 4h, 5 and 43). */
    open val narration: ChatComponent get() = (type.narration ?: type.chat).decorate(session.languageView, parameters)
}
