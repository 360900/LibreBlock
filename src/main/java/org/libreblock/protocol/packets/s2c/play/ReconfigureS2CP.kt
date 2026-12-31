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
package org.libreblock.protocol.packets.s2c.play

import org.libreblock.client.Client
import org.libreblock.client.resourcepack.PackService
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.modding.event.events.HudResetEvent
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.ReconfigureC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType


class ReconfigureS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {

    override fun handle(session: PlaySession) {
        session.load.cancel() // the next login starts it again
        session.secureChat.reconfigure()
        session.player.totemActivation.reset()
        Client.active?.showScreen {
            session.player.items.opened?.close(force = true) // before the screens go, which would tell the server
            it.context.narrator.clear()
            ReconfigureScreen.open(it, session)
        }
        session.player.items.opened?.close(force = true)
        PackService.dropPrompt(session)
        session.events.fire(HudResetEvent(session))
        session.bossbarManager.bossbars.clear()
        session.tabList.setTexts(ChatComponent.EMPTY, ChatComponent.EMPTY)
        session.deferred.clear()
        session.connection.teleports.flush()
        session.util.resetWorld()
        session.world.environment.sampler.reset()
        session.waypoints.clear()
        session.world.maps.clearAll()
        session.world.loaded = false
        session.codeOfConduct = false
        session.configuration = SyncedRegistryCollector()
        session.connection.send(ReconfigureC2SP())
        (session.connection as? NetworkConnection)?.state = ProtocolStates.CONFIGURATION
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Reconfigure" }
    }
}
