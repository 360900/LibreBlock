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

package org.libreblock.protocol.packets.s2c.play.bossbar

import org.libreblock.data.bossbar.Bossbar
import org.libreblock.data.bossbar.BossbarColors
import org.libreblock.data.bossbar.BossbarFlags
import org.libreblock.data.bossbar.BossbarNotches
import org.libreblock.modding.event.events.bossbar.BossbarAddEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class AddBossbarS2CP(
    val uuid: UUID,
    buffer: PlayInByteBuffer,
) : BossbarS2CP {
    val title = buffer.readNbtChatComponent()
    val value = buffer.readFloat()
    val color = BossbarColors[buffer.readVarInt()]
    val notches = BossbarNotches[buffer.readVarInt()]
    val flags = BossbarFlags(buffer.readUnsignedByte())


    override fun check(session: PlaySession) {
        check(value in 0.0f..1.0f) { "Value of of bounds!" }
    }

    override fun handle(session: PlaySession) {
        val bossbar = Bossbar(
            title = title,
            progress = value,
            color = color,
            notches = notches,
            flags = flags,
        )

        // ToDo: Check if bossbar is already present
        session.bossbarManager.bossbars[uuid] = bossbar

        session.events.fire(BossbarAddEvent(session, uuid, bossbar))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Bossbar add (uuid=$uuid, title=\"$title\", health=$value, color=$color, notches=$notches, flags=$flags)" }
    }
}
