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
package org.libreblock.protocol.packets.s2c.play.scoreboard

import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.modding.event.events.scoreboard.ObjectivePositionSetEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ObjectivePositionS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    private val position: ScoreboardPositions = ScoreboardPositions.VALUES.getOrNull(buffer.readVarInt()) ?: ScoreboardPositions.TAB_LIST
    private val name: String = buffer.readString()

    override fun handle(session: PlaySession) {
        val scoreboardManager = session.scoreboard
        val objective = if (name.isEmpty()) null else scoreboardManager.objectives[name]
        if (objective == null) {
            scoreboardManager.positions -= position
            session.events.fire(ObjectivePositionSetEvent(session, position, null))
            return
        }
        scoreboardManager.positions[position] = objective

        session.events.fire(ObjectivePositionSetEvent(session, position, objective))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Objective position (position=$position, objective=$name)" }
    }
}
