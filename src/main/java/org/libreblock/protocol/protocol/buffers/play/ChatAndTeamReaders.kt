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
package org.libreblock.protocol.protocol.buffers.play

import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.TeamCollisionRules

private val INLINE_CHAT_TYPE = ResourceLocation("libreblock", "inline_chat_type")

private fun PlayInByteBuffer.readChatParameter(): ChatParameter {
    return when (readVarInt()) {
        0 -> ChatParameter.SENDER
        1 -> ChatParameter.TARGET
        2 -> ChatParameter.CONTENT
        else -> throw IllegalArgumentException("Unknown chat parameter")
    }
}

private fun PlayInByteBuffer.readChatDecoration(): TypeProperties {
    val translationKey = readString()
    val parameters = List(readVarInt()) { readChatParameter() }
    @Suppress("UNCHECKED_CAST")
    val style = readNBT() as? Map<String, Any> ?: emptyMap()
    return TypeProperties(translationKey, parameters, style)
}

/** `Chat Type`: a registry id or an inline definition. */
fun PlayInByteBuffer.readChatType(): ChatMessageType {
    val id = readVarInt()
    if (id != 0) return session.registries.messageType[id - 1]
    return ChatMessageType(INLINE_CHAT_TYPE, readChatDecoration(), readChatDecoration(), ChatTextPositions.CHAT)
}

fun PlayInByteBuffer.readNameTagVisibility(): NameTagVisibilities {
    return when (readVarInt()) {
        0 -> NameTagVisibilities.ALWAYS
        1 -> NameTagVisibilities.NEVER
        2 -> NameTagVisibilities.HIDE_FOR_ENEMIES
        3 -> NameTagVisibilities.HIDE_FOR_MATES
        else -> throw IllegalArgumentException("Unknown name tag visibility")
    }
}

fun PlayInByteBuffer.readTeamCollisionRule(): TeamCollisionRules {
    return when (readVarInt()) {
        0 -> TeamCollisionRules.ALWAYS
        1 -> TeamCollisionRules.NEVER
        2 -> TeamCollisionRules.PUSH_ENEMIES
        3 -> TeamCollisionRules.PUSH_MATES
        else -> throw IllegalArgumentException("Unknown collision rule")
    }
}

