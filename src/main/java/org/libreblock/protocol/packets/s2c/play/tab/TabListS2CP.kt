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
import org.libreblock.data.chat.signature.RemoteChatSession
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
        val chats = verify(session)
        val added: MutableMap<UUID, AdditionalDataUpdate?> = LinkedHashMap()
        val unknown = ArrayList<UUID>()
        val observers = ArrayList<() -> Unit>()
        tabList.exclusive {
            for ((index, update) in updates.withIndex()) {
                val (uuid, data) = update
                val listed = tabList.uuid[uuid]
                val item = listed ?: create(session, data)
                if (item == null) {
                    unknown += uuid
                    continue
                }
                if (data.initializeChat) session.secureChat.initialize(item, chats[index])
                observers += item.change { update(session, uuid, item, data) }
                if (listed != null) continue
                // only now that it is complete: not everybody who looks an entry up takes the lock
                tabList.uuid[uuid] = item
                tabList.name[item.name] = item
                tabList.seen[item.name] = uuid
                added[uuid] = data
            }
        }
        for (uuid in unknown) warn(session, uuid)
        for (tell in observers) tell()
        if (added.isNotEmpty()) session.events.fire(TabListEntryChangeEvent(session, added))
    }

    /** The valid chat sessions of the [updates]. Checking the signatures takes its time, so nothing that draws the list waits for it. */
    private fun verify(session: PlaySession): List<RemoteChatSession?> {
        val known = session.tabList.exclusive { updates.map { (uuid, _) -> Actions.INITIALIZE in actions || uuid in session.tabList.uuid } }
        return updates.mapIndexed { index, (uuid, data) -> if (data.initializeChat && known[index]) session.secureChat.verified(uuid, data.chatSession) else null }
    }

    /** A new entry, not listed yet; null if the packet adds none */
    private fun create(session: PlaySession, data: AdditionalDataUpdate): PlayerAdditional? {
        if (Actions.INITIALIZE !in actions) return null
        return PlayerAdditional(data.name!!, ping = 0, properties = data.properties, listed = false, scoreboard = session.scoreboard).also(session.secureChat::reset)
    }

    private fun warn(session: PlaySession, uuid: UUID) {
        // Older servers tell everybody the game mode of a joining player before its entry, which has the same one.
        val level = if (actions.singleOrNull() == Actions.GAMEMODE && ViaTranslation.older(session.connection, ProtocolVersion.v1_19_3)) LogLevels.VERBOSE else LogLevels.WARN
        Log.log(LogMessageType.NETWORK_IN, level) { "Ignoring player info update for unknown player $uuid" }
    }

    private fun update(session: PlaySession, uuid: UUID, item: PlayerAdditional, data: AdditionalDataUpdate) {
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

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Tab list data (entries=$entries)" }
    }
}
