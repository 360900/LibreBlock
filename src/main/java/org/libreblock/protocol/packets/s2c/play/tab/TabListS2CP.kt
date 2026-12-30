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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.additional.AdditionalDataUpdate
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.modding.event.events.TabListEntryChangeEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.play.tab.actions.AbstractAction
import org.libreblock.protocol.packets.s2c.play.tab.actions.Actions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class TabListS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val actions = buffer.readEnumSet(Actions)
    val updates: List<Pair<UUID, AdditionalDataUpdate>>
    val entries: Map<UUID, AdditionalDataUpdate?>


    init {
        val actions = actions.actions()
        this.updates = List(buffer.readCount()) {
            val uuid = buffer.readUUID()
            val entry = AdditionalDataUpdate()
            for (action in actions) action.read(buffer, entry)
            Pair(uuid, entry)
        }
        this.entries = updates.associate { it }
    }

    private fun Set<Actions>.actions(): Array<AbstractAction> {
        val array = arrayOfNulls<AbstractAction>(this.size)
        for ((index, entry) in this.withIndex()) {
            array[index] = entry.action
        }
        return array.unsafeCast()
    }

    /** other/gaps-7 statements 12 and 13. */
    override fun handle(session: PlaySession) {
        val tabList = session.tabList
        val added = tabList.exclusive { add(session) }
        // takes its time for the signatures, so nothing that draws the list waits for it
        for ((uuid, data) in updates) if (data.initializeChat) tabList.uuid[uuid]?.let { session.secureChat.initialize(it, uuid, data.chatSession) }
        tabList.exclusive { update(session) }

        if (added.isNotEmpty()) session.events.fire(TabListEntryChangeEvent(session, added))
    }

    /** The new entries, not listed yet */
    private fun add(session: PlaySession): Map<UUID, AdditionalDataUpdate?> {
        val tabList = session.tabList
        val added: MutableMap<UUID, AdditionalDataUpdate?> = mutableMapOf()
        if (Actions.INITIALIZE !in actions) return added
        for ((uuid, data) in updates) {
            if (uuid in tabList.uuid) continue
            val name = data.name!!
            val item = PlayerAdditional(name, ping = 0, properties = data.properties, listed = false, scoreboard = session.scoreboard)
            session.secureChat.reset(item)
            tabList.uuid[uuid] = item
            tabList.name[name] = item
            tabList.seen[name] = uuid
            added[uuid] = data
        }
        return added
    }

    private fun update(session: PlaySession) {
        for ((uuid, data) in updates) {
            val item = session.tabList.uuid[uuid]
            if (item == null) {
                // Older servers tell everybody the game mode of a joining player before its entry, which has the same one.
                val level = if (actions.singleOrNull() == Actions.GAMEMODE && ViaTranslation.older(session.connection, ProtocolVersion.v1_19_3)) LogLevels.VERBOSE else LogLevels.WARN
                Log.log(LogMessageType.NETWORK_IN, level) { "Ignoring player info update for unknown player $uuid" }
                continue
            }
            data.gamemode?.let {
                if (it != item.gamemode && uuid == session.player.uuid && it == Gamemodes.SPECTATOR) session.player.physics.velocity.y = 0.0
                item.gamemode = it
            }
            data.listed?.let { item.listed = it }
            data.ping?.let { item.ping = it }
            data.hasDisplayName?.let { item.displayName = data.displayName }
            data.listPriority?.let { item.listPriority = it }
            data.hat?.let { item.hat = it }
        }
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Tab list data (entries=$entries)" }
    }
}
