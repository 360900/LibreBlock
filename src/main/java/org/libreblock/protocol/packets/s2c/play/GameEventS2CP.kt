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
package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.registries.misc.event.game.DefaultGameEventHandlers
import org.libreblock.data.registries.misc.event.game.handler.gamemode.GamemodeChangeHandler
import org.libreblock.data.registries.misc.event.game.handler.player.DemoEventHandler
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.floor

class GameEventS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val id = buffer.readUnsignedByte()
    val event = if (id in 0..MAX_ID) buffer.session.registries.gameEvent.getOrNull(id) else null
    val data: Float = buffer.readFloat()
    override val renderInBatch
        get() = when (DefaultGameEventHandlers[event]) {
            GamemodeChangeHandler -> true
            DemoEventHandler -> data == 0.0f
            else -> false
        }

    override fun handle(session: PlaySession) {
        check(session.world.loaded) { "No level loaded" }
        DefaultGameEventHandlers[event]?.handle(data, session)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Game event (id=$id, event=$event, data=$data)" }
    }

    companion object {
        private const val MAX_ID = 13

        /** The rounded parameter of events 3 and 10 (other/gaps-7 statement 41). */
        fun rounded(value: Float) = floor(value + 0.5f).toInt()
    }
}
