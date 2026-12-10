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
package org.libreblock.protocol.packets.s2c.common.resourcepack

import de.bixilon.kutil.url.URLUtil.checkWeb
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.client.Client
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ResourcePackScreen
import org.libreblock.modding.event.events.ResourcePackRequestEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ResourcepackS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    var uuid = buffer.readUUID()
    val url: String = buffer.readString().apply { toURL().checkWeb() }
    val hash: String = buffer.readString()
    val forced = buffer.readBoolean()
    var promptText: ChatComponent? = buffer.readOptional { buffer.readNbtChatComponent(512, registryAccess = false) }
        private set

    override fun handle(session: PlaySession) {
        val event = ResourcePackRequestEvent(session, this)
        if (session.events.fire(event)) {
            return
        }
        val client = Client.active
        if (client == null) {
            session.connection.send(ResourcepackC2SP(uuid, ResourcepackC2SP.ResourcePackStates.SUCCESSFULLY))
            return
        }
        client.openScreen { ResourcePackScreen.open(it, session, uuid, promptText, forced) }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Resourcepack (uuid=$uuid, url=$url, hash=$hash, forced=$forced, promptText=$promptText)" }
    }
}
