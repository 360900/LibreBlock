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
package org.libreblock.protocol.packets.s2c.play.tab

import org.libreblock.data.entities.entities.player.additional.AdditionalDataUpdate
import org.libreblock.modding.event.events.TabListEntryChangeEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class TabListRemoveS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val uuids: Array<UUID> = buffer.readArray { buffer.readUUID() }


    override fun handle(session: PlaySession) {
        val event: MutableMap<UUID, AdditionalDataUpdate?> = mutableMapOf()

        session.tabList.exclusive {
            for (uuid in uuids) {
                session.tabList.remove(uuid)
                event[uuid] = null
            }
        }

        session.events.fire(TabListEntryChangeEvent(session, event))
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Tab list remove (uuids=$uuids)" }
    }
}
