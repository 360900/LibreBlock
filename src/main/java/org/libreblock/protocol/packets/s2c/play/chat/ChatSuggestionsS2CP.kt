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

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ChatSuggestionsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val action = Actions.getOrNull(buffer.readVarInt()) ?: Actions.ADD
    val entries = buffer.readArray { buffer.readString() }

    override fun handle(session: PlaySession) {
        @Suppress("SENSELESS_COMPARISON")
        val completions = session.customChatCompletions ?: return
        when (action) {
            Actions.ADD -> completions.add(entries.asList())
            Actions.REMOVE -> completions.remove(entries.asList())
            Actions.SET -> completions.set(entries.asList())
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Chat suggestions (action=$action, entries=$entries)" }
    }

    enum class Actions {
        ADD,
        REMOVE,
        SET,
        ;

        companion object : ValuesEnum<Actions> {
            override val VALUES: Array<Actions> = values()
            override val NAME_MAP: Map<String, Actions> = EnumUtil.getEnumValues(VALUES)
        }
    }
}
