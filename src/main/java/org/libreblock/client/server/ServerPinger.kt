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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.status.ServerStatus
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.DNSUtil
import java.net.InetSocketAddress
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.Executors

/** Pings saved servers (spec ui/multiplayer-realms section 4) and writes the results into their [ServerData]. */
class ServerPinger {
    private val pings: MutableList<Ping> = synchronizedListOf()

    /** Marks [server] as pinging and pings it on the 5-thread pool; [changed] runs after every update, [save] when a new icon is stored. */
    fun ping(server: ServerData, changed: () -> Unit = {}, save: () -> Unit = {}) {
        server.state = ServerPingState.PINGING
        server.motd = ChatComponent.EMPTY
        server.status = ChatComponent.EMPTY
        val ping = Ping(server, changed)
        pings += ping
        POOL.execute { start(ping, save) }
    }

    private fun start(ping: Ping, save: () -> Unit) {
        val server = ping.server
        val session = StatusSession(server.ip)
        if (!ping.open(session)) return
        session::state.observe(this) {
            when (it) {
                StatusSessionStates.ESTABLISHING -> ping.update {
                    if (stage == Stages.RESOLVING) {
                        address = session.connection?.address
                        stage = Stages.CONNECTING
                    }
                    false
                }

                StatusSessionStates.QUERYING_STATUS -> ping.update {
                    stage = Stages.REQUESTED
                    server.motd = translate("multiplayer.status.pinging")
                    server.players = emptyList()
                    true
                }

                else -> Unit
            }
        }
        var stored = false
        session::status.observe(this) {
            if (it == null) return@observe
            ping.update {
                stage = Stages.RECEIVED
                stored = apply(server, it)
                true
            }
            if (stored) save()
        }
        session::pong.observe(this) {
            if (it == null) return@observe
            ping.update {
                server.ping = it.latency.inWholeMilliseconds
                server.state = if (server.protocol == ServerData.PROTOCOL || ViaTranslation.supports(server.protocol)) ServerPingState.SUCCESSFUL else ServerPingState.INCOMPATIBLE
                true
            }
        }
        session::error.observe(this) {
            if (it == null) return@observe
            var fallback: ServerAddress? = null
            ping.update {
                if (ended) return@update false
                ended = true
                when (stage) {
                    Stages.RESOLVING -> server.status = ChatComponent.EMPTY
                    Stages.CONNECTING -> if (it !is UnknownHostException && it.cause !is UnknownHostException) server.state = ServerPingState.UNREACHABLE
                    Stages.REQUESTED -> {
                        server.status = ChatComponent.EMPTY
                        fallback = address
                        legacyRunning = fallback != null
                    }

                    Stages.RECEIVED -> return@update false
                }
                server.motd = cannotConnect()
                true
            }
            fallback?.let { resolved -> POOL.execute { legacy(ping, resolved) } }
        }
        session.ping()
        ping.started = true
    }

    private fun legacy(ping: Ping, address: ServerAddress) {
        val socket = ping.legacySocket() ?: return
        val parsed = AddressBuilder.parse(DNSUtil.fixAddress(ping.server.ip))
        val status = try {
            runCatching { LegacyPing.ping(InetSocketAddress(address.hostname, address.port), AddressBuilder.ascii(parsed.host), parsed.port, socket) }.getOrNull()
        } finally {
            ping.legacyDone()
        }
        if (status != null) ping.update { applyLegacy(server, status); true }
    }

    fun tick() {
        pings.removeIf { it.done }
    }

    /**
     * Closes every ping, also those still connecting or waiting for the pool; one without a status reply shows that it cannot connect.
     * Nothing a cancelled ping receives later reaches its entry, and no legacy ping follows.
     */
    fun cancel() {
        val active = synchronized(pings) { pings.toList().also { pings.clear() } }
        for (ping in active) ping.cancel()
    }

    private enum class Stages { RESOLVING, CONNECTING, REQUESTED, RECEIVED }

    /** One ping of [server]: the session's threads write the entry only through [update], which does nothing once [cancel] ran. */
    private class Ping(val server: ServerData, private val changed: () -> Unit) {
        var stage = Stages.RESOLVING
        var address: ServerAddress? = null

        /** The entry got the outcome of a failed ping. */
        var ended = false
        private var cancelled = false
        private var session: StatusSession? = null
        private var legacy: Socket? = null

        /** A legacy ping was chosen and has not finished, so the ping stays listed for [cancel] until it has. */
        var legacyRunning = false

        @Volatile
        var started = false

        /** Finished and nothing left to close. */
        val done: Boolean
            @Synchronized get() {
                if (cancelled) return true
                if (!started || legacyRunning) return false
                val session = session ?: return false
                return session.state == StatusSessionStates.PING_DONE || session.state == StatusSessionStates.ERROR || (session.state == StatusSessionStates.WAITING && session.connection == null)
            }

        /** Takes [session]; false when the ping was cancelled before it started. */
        @Synchronized
        fun open(session: StatusSession): Boolean {
            if (cancelled) return false
            this.session = session
            return true
        }

        /** Runs [change] unless cancelled; [changed] follows when it returns true. */
        fun update(change: Ping.() -> Boolean) {
            val notify = synchronized(this) { !cancelled && change() }
            if (notify) changed()
        }

        /** The socket of a legacy ping, or null when cancelled. */
        @Synchronized
        fun legacySocket(): Socket? {
            if (cancelled) {
                legacyRunning = false
                return null
            }
            return Socket().also { legacy = it }
        }

        @Synchronized
        fun legacyDone() {
            legacyRunning = false
            legacy = null
        }

        fun cancel() {
            val session: StatusSession?
            val legacy: Socket?
            val notify = synchronized(this) {
                if (cancelled) return
                val shown = stage != Stages.RECEIVED && !ended
                if (shown) {
                    server.status = ChatComponent.EMPTY
                    server.motd = cannotConnect()
                }
                cancelled = true
                session = this.session
                legacy = this.legacy
                shown
            }
            session?.cancel()
            legacy?.let { runCatching { it.close() } }
            if (notify) changed()
        }
    }

    companion object {
        private val POOL = Executors.newFixedThreadPool(5) { Thread(it, "Server Pinger").apply { isDaemon = true } }

        fun translate(key: String, vararg data: Any?): ChatComponent = ScreenText.current(key, *data)

        /** LibreBlock's own name for a new server entry, the game's names its brand. */
        fun defaultName(): String = IntegratedLanguage.LANGUAGE.forceTranslate(minecraft("selectServer.defaultName")).message

        fun cannotConnect(): ChatComponent = TextComponent(translate("multiplayer.status.cannot_connect").message).color(CANNOT_CONNECT)

        fun playerCount(online: Int, max: Int): ChatComponent {
            return ScreenText.current("multiplayer.status.player_count", TextComponent(online).color(ChatColors.GRAY), TextComponent(max).color(ChatColors.GRAY), parent = TextComponent("").color(ChatColors.DARK_GRAY))
        }

        /** Player sample tooltip lines (section 4.4). */
        fun playerList(online: Int, sample: List<Pair<String, String>>): List<ChatComponent> {
            if (sample.isEmpty()) return emptyList()
            val lines = ArrayList<ChatComponent>()
            for ((id, name) in sample) {
                lines += if (id == ANONYMOUS_ID && name == ANONYMOUS_NAME) translate("multiplayer.status.anonymous_player") else ChatComponent.plain(name, null, restricted = true)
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
                server.version = ChatComponent.plain(brand, null, restricted = true)
                server.answered(protocol)
            } else {
                server.version = translate("multiplayer.status.old")
                server.answered(0)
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
            val icon = status.favicon ?: return false
            if (server.icon?.contentEquals(icon) == true) return false
            server.icon = if (ServerIcons.validHeader(icon)) icon else null
            return server.icon != null
        }

        fun applyLegacy(server: ServerData, status: LegacyPing.Status) {
            server.iconPending = true // before the state: a frame drawn in between must not show the icon of the new state
            server.state = ServerPingState.INCOMPATIBLE
            server.version = ChatComponent.plain(status.version, null, restricted = true)
            server.motd = ChatComponent.of(status.motd)
            server.status = playerCount(status.online, status.max)
            server.players = emptyList()
            server.playerCount = Pair(status.online, status.max)
        }

        private val CANNOT_CONNECT = RGBAColor(255, 0, 0)
        const val ANONYMOUS_ID = "00000000-0000-0000-0000-000000000000"
        const val ANONYMOUS_NAME = "Anonymous Player"
    }
}
