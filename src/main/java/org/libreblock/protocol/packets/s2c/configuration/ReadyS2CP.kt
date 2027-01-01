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
package org.libreblock.protocol.packets.s2c.configuration

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.world.time.ClockManager
import org.libreblock.gui.rendering.Rendering
import org.libreblock.modding.event.events.chat.ChatConfigurationEvent
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.configuration.ReadyC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType


class ReadyS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {

    override fun handle(session: PlaySession) {
        session.util.chunkReceiver.reset()
        val configuration = session.configuration
        session.configuration = SyncedRegistryCollector()
        val strict = session.version >= ProtocolVersions.V_26_4
        val connection = session.connection as NetworkConnection
        val wire = strict && connection.serverProtocol == session.version.protocolId
        val tags = configuration.finish(session.registries, session.tags, KnownPackRepository.of(session.version.name), BuiltinRegistries.identifiers, strict, wire)
        if (strict) SyncedRegistryCollector.checkRequired(session.registries, tags)
        session.tags = tags
        ItemDefaults.bind(session.registries, tags)
        if (configuration.received) Rendering.current?.models?.synced?.update(session)
        if (configuration.received) session.registries.syncedData[DialogRegistry.REGISTRY]?.let { session.dialogs.entries = it.toList() }
        tags.ids[DialogRegistry.REGISTRY]?.let { session.dialogs.tags = it }
        session.player.items.creative.onTags()
        session.registries.jukeboxSong.validate(session.registries)
        session.util.prepareSpawn()
        session.tabList.clear()
        session.scoreboard.clear()
        session.advancements.reset()
        session.waypoints.clear()
        session.clocks = ClockManager()
        val finish: () -> Unit = {
            session.connection.send(ReadyC2SP())
            connection.state = ProtocolStates.PLAY
            session.events.fire(ChatConfigurationEvent(session, ChatConfigurationEvent.Phases.RESUME))
        }
        session.worldPreparation?.invoke(finish) ?: finish()
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Ready" }
    }
}
