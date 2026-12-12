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
package org.libreblock.protocol.packets.s2c.status

import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.packets.c2s.status.PingC2SP
import org.libreblock.protocol.packets.s2c.StatusS2CPacket
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.status.ServerStatus
import org.libreblock.protocol.status.StatusPing
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class StatusS2CP(buffer: InByteBuffer) : StatusS2CPacket {
    val status: ServerStatus = ServerStatus(buffer.readJson())

    override fun handle(session: StatusSession) {
        if (session.status != null) {
            session.error = IllegalStateException("multiplayer.status.unrequested")
            return
        }
        val version: Version? = Versions.getByProtocol(status.protocolId ?: -1)
        if (version == null) {
            val translated = ViaTranslation.supports(status.protocolId ?: -1)
            Log.log(LogMessageType.NETWORK, if (translated) LogLevels.VERBOSE else LogLevels.WARN) { "Server is running on ${if (translated) "an older release, joined through ViaVersion" else "unknown version"} (protocolId=${status.protocolId})" }
        } else {
            session.serverVersion = version
        }

        session.status = status
        val ping = StatusPing()
        session.ping = ping
        session.state = StatusSessionStates.QUERYING_PING
        session.connection?.send(PingC2SP(System.nanoTime() / 1_000_000L))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Server status response (status=$status)" }
    }
}
