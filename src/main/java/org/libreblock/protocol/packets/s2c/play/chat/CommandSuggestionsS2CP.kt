/*
 * LibreBlock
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
package org.libreblock.protocol.packets.s2c.play.chat

import org.libreblock.commands.arguments.SuggestionItem
import org.libreblock.modding.event.events.CommandSuggestionsEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.data.text.ChatComponent
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class CommandSuggestionsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val id = buffer.readVarInt()
    val start = buffer.readVarInt()
    val length = buffer.readVarInt()
    val matches = buffer.readArray { Match(buffer.readString(), buffer.readOptional { buffer.readNbtChatComponent() }) }

    override fun handle(session: PlaySession) {
        val items = matches.map { SuggestionItem(start, start + length, it.match, it.tooltip) }
        @Suppress("SENSELESS_COMPARISON")
        session.serverSuggestions?.onResponse(id, start, length, items)
        session.events.fire(CommandSuggestionsEvent(session, id, start, length, matches))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Command suggestions (id=$id, start=$start, length=$length, matches=$matches)" }
    }

    data class Match(val match: String, val tooltip: ChatComponent?)
}
