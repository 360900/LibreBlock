/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.via

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** A server before 1.17 accepted the click [number] in menu [containerId]; today's servers do not tell. */
class ClickAnswer(val containerId: Int, val number: Int) : PlayS2CPacket {
    override fun handle(session: PlaySession) {
        val container = session.player.items.menu(containerId) ?: return
        container.lock.locked { container.clickAnswered(number) }
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) return
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Click answer (containerId=$containerId, number=$number)" }
    }

    companion object {
        private const val REFUSAL = 1 shl 30

        /** The ping a refused click becomes, see [ViaTranslation]. */
        fun refusal(containerId: Int, number: Int) = REFUSAL or (containerId shl 16) or (number and 0xFFFF)

        /** Whether the client answers [ping]: a refusal only in the player's own menu or the open one. */
        fun acknowledges(session: PlaySession, ping: Int): Boolean {
            if (ping and REFUSAL == 0 || !ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) return true
            val container = session.player.items.menu((ping shr 16) and 0xFF) ?: return false
            container.lock.locked { container.clickRefused(ping.toShort().toInt()) }
            return true
        }
    }
}
