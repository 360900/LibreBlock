/*
 * OpenBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.data.chat.message.internal

import org.openblock.data.chat.ChatTextPositions
import org.openblock.data.chat.ChatUtil
import org.openblock.data.chat.message.ChatMessage
import org.openblock.data.registries.chat.ChatMessageType
import org.openblock.data.registries.chat.ChatParameter
import org.openblock.data.registries.chat.TypeProperties
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.text.BaseComponent
import org.openblock.data.text.ChatComponent

open class InternalChatMessage(
    val raw: ChatComponent,
) : ChatMessage {
    override val type: ChatMessageType get() = TYPE

    init {
        raw.setFallbackColor(ChatUtil.DEFAULT_CHAT_COLOR)
    }

    override val text: ChatComponent = BaseComponent(PREFIX, raw)

    companion object {
        val TYPE = ChatMessageType(openblock("internal_message"), TypeProperties("%s", listOf(ChatParameter.CONTENT), mapOf()), narration = null, position = ChatTextPositions.CHAT)
        const val PREFIX = "§f[§a§lINTERNAL§f] "
    }
}
