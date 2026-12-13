/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.server

import de.bixilon.kutil.collections.CollectionUtil.synchronizedListOf
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.status.ServerStatus
import org.libreblock.protocol.via.ViaTranslation
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.Executors

/** Pings saved servers (spec ui/multiplayer-realms section 4) and writes the results into their [ServerData]. */
class ServerPinger {
    private val sessions: MutableList<StatusSession> = synchronizedListOf()

    /** Marks [server] as pinging and pings it on the 5-thread pool; [changed] runs after every update, [save] when a new icon is stored. */
    fun ping(server: ServerData, changed: () -> Unit = {}, save: () -> Unit = {}) {
        server.state = ServerPingState.PINGING
        server.motd = ChatComponent.EMPTY
        server.status = ChatComponent.EMPTY
        POOL.execute { start(server, changed, save) }
    }

    private fun start(server: ServerData, changed: () -> Unit, save: () -> Unit) {
        val session = StatusSession(server.ip)
        var stage = Stages.RESOLVING
        var address: ServerAddress? = null
        session::state.observe(this) {
            when (it) {
                StatusSessionStates.ESTABLISHING -> if (stage == Stages.RESOLVING) {
                    stage = Stages.CONNECTING
                    address = session.connection?.address
                }

                StatusSessionStates.QUERYING_STATUS -> {
                    stage = Stages.REQUESTED
                    server.motd = translate("multiplayer.status.pinging")
                    server.players = emptyList()
                    changed()
                }

                else -> Unit
            }
        }
        session::status.observe(this) {
            if (it == null) return@observe
            stage = Stages.RECEIVED
            if (apply(server, it)) save()
            changed()
        }
        session::pong.observe(this) {
            if (it == null) return@observe
            server.ping = it.latency.inWholeMilliseconds
            server.state = if (server.protocol == ServerData.PROTOCOL || ViaTranslation.supports(server.protocol)) ServerPingState.SUCCESSFUL else ServerPingState.INCOMPATIBLE
            changed()
        }
        session::error.observe(this) {
            if (it == null) return@observe
            when (stage) {
                Stages.RESOLVING -> server.status = ChatComponent.EMPTY
                Stages.CONNECTING -> if (it !is UnknownHostException && it.cause !is UnknownHostException) server.state = ServerPingState.UNREACHABLE
                Stages.REQUESTED -> {
                    server.status = ChatComponent.EMPTY
                    address?.let { resolved -> POOL.execute { legacy(server, resolved, changed) } }
                }

                Stages.RECEIVED -> return@observe
            }
            server.motd = cannotConnect()
            changed()
        }
        sessions += session
        session.ping()
    }

    private fun legacy(server: ServerData, address: ServerAddress, changed: () -> Unit) {
        val parsed = AddressBuilder.parse(server.ip)
        val status = runCatching { LegacyPing.ping(InetSocketAddress(address.hostname, address.port), AddressBuilder.ascii(parsed.host), parsed.port) }.getOrNull() ?: return
        applyLegacy(server, status)
        changed()
    }

    fun tick() {
        synchronized(sessions) {
            sessions.removeIf { it.state == StatusSessionStates.PING_DONE || it.state == StatusSessionStates.ERROR || (it.state == StatusSessionStates.WAITING && it.connection == null) }
        }
    }

    fun cancel() {
        val active = synchronized(sessions) { sessions.toList().also { sessions.clear() } }
        for (session in active) session.terminate()
    }

    private enum class Stages { RESOLVING, CONNECTING, REQUESTED, RECEIVED }

    companion object {
        private val POOL = Executors.newFixedThreadPool(5) { Thread(it, "Server Pinger").apply { isDaemon = true } }

        fun translate(key: String, vararg data: Any?): ChatComponent = ScreenText.current(key, *data)

        /** LibreBlock's own name for a new server entry, the game's names its brand. */
        fun defaultName(): String = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("selectServer.defaultName")).message

        fun cannotConnect(): ChatComponent = TextComponent(translate("multiplayer.status.cannot_connect").message).color(ChatColors.RED)

        fun playerCount(online: Int, max: Int): ChatComponent {
            return ScreenText.current("multiplayer.status.player_count", TextComponent(online).color(ChatColors.GRAY), TextComponent(max).color(ChatColors.GRAY), parent = TextComponent("").color(ChatColors.DARK_GRAY))
        }

        /** Player sample tooltip lines (section 4.4). */
        fun playerList(online: Int, sample: List<Pair<String, String>>): List<ChatComponent> {
            if (sample.isEmpty()) return emptyList()
            val lines = ArrayList<ChatComponent>()
            for ((id, name) in sample) {
                lines += if (id == ANONYMOUS_ID && name == ANONYMOUS_NAME) translate("multiplayer.status.anonymous_player") else TextComponent(name)
            }
            if (sample.size < online) lines += translate("multiplayer.status.and_more", online - sample.size)
            return lines
        }

        /** Applies a status response; returns whether a new valid icon was stored and needs saving. */
        fun apply(server: ServerData, status: ServerStatus): Boolean {
            server.motd = status.motd
            val brand = status.serverBrand
            val protocol = status.protocolId
            if (brand != null && protocol != null) {
                server.version = TextComponent(brand)
                server.protocol = protocol
            } else {
                server.version = translate("multiplayer.status.old")
                server.protocol = 0
            }
            val online = status.usedSlots
            val max = status.slots
            if (online != null && max != null) {
                server.status = playerCount(online, max)
                server.players = playerList(online, status.sample)
                server.playerCount = Pair(online, max)
            } else {
                server.status = TextComponent(translate("multiplayer.status.unknown").message).color(ChatColors.DARK_GRAY)
                server.players = emptyList()
                server.playerCount = null
            }
            server.enforcesSecureChat = status.enforcesSecureChat
            val icon = status.favicon ?: return false
            if (server.icon?.contentEquals(icon) == true) return false
            server.icon = if (ServerIcons.validHeader(icon)) icon else null
            return server.icon != null
        }

        fun applyLegacy(server: ServerData, status: LegacyPing.Status) {
            server.state = ServerPingState.INCOMPATIBLE
            server.version = TextComponent(status.version)
            server.motd = ChatComponent.of(status.motd)
            server.status = playerCount(status.online, status.max)
            server.players = emptyList()
            server.playerCount = Pair(status.online, status.max)
        }

        const val ANONYMOUS_ID = "00000000-0000-0000-0000-000000000000"
        const val ANONYMOUS_NAME = "Anonymous Player"
    }
}
