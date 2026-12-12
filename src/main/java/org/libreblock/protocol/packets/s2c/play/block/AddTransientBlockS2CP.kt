/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.block

import org.libreblock.modding.event.events.TransientBlockEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.MonotonicClock
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class AddTransientBlockS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val position = buffer.readBlockPosition()
    val state = buffer.session.registries.blockState.strict(buffer.readVarInt())

    /** Spec other/gaps-8 statement 31: queued for drawing, the client world is not changed. */
    override fun handle(session: PlaySession) {
        session.events.fire(TransientBlockEvent(session, position, state, MonotonicClock.nanos))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Add transient block (position=$position, state=$state)" }
    }
}
