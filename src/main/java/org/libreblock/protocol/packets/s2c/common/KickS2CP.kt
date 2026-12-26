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
package org.libreblock.protocol.packets.s2c.common

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.text.ChatComponent
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class KickS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val reason: ChatComponent = when (buffer.session.connection.unsafeCast<NetworkConnection>().state) {
        ProtocolStates.LOGIN -> buffer.readJsonChatComponent()
        ProtocolStates.CONFIGURATION -> buffer.readNbtChatComponent(512, registryAccess = false)
        else -> buffer.readNbtChatComponent()
    }

    override fun handle(session: PlaySession) {
        if (!session.connection.active) {
            return // already disconnected, maybe timed out?
        }
        session.events.fire(KickEvent(session, session.secureChat.kickReason(reason)))
        // got kicked
        session.terminate()
        if (session.connection.unsafeCast<NetworkConnection>().state == ProtocolStates.LOGIN) {
            session.state = PlaySessionStates.ERROR
        } else {
            session.state = PlaySessionStates.KICKED
        }
        Log.log(LogMessageType.NETWORK, if (SingleplayerSessions.manager(session)?.ending == true) LogLevels.INFO else LogLevels.WARN) { "Kicked from ${session.connection.identifier}: $reason" }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Login kick (reason=$reason)" }
    }
}
