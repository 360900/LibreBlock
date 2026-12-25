/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.client.JoinPreload
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.DNSUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

object ServerConnector {
    /** A server that keeps silent must not hold up the join for long. */
    private const val ASK_SECONDS = 10L
    private const val TRANSFER_ASK_SECONDS = 3L

    /** [fromList]: the join is made from the server list on the screen stack, which a return reopens as it was. */
    fun connect(guiRenderer: GUIRenderer, server: ServerData, starter: (PlaySession) -> Unit = { it.connect() }, quickPlay: Boolean = false, fromList: Boolean = false, create: (ServerData) -> PlaySession = { createSession(guiRenderer.environment.profiles, it, quickPlay, guiRenderer.context.rendering.client?.preload) }) {
        val client = guiRenderer.context.rendering.client ?: run {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not join ${server.ip}: the client is not running" }
            return
        }
        client.connect({ create(server).also { it.server = server } }, starter, quickPlay, serverList = quickPlay, fromList = fromList)
    }

    private fun createSession(profiles: SelectedProfiles, server: ServerData, quickPlay: Boolean, preloads: JoinPreload?): PlaySession {
        val account = requireNotNull(profiles.account.selected) { "No account selected" }
        val version = Versions[VersionLoader.VANILLA] ?: throw IllegalStateException("Version ${VersionLoader.VANILLA} is not loaded")
        val overridden = profiles.overriding(overrides(profiles.eros.general.profileOverrides))
        return JoinPreload.join(preloads, overridden, version) { preload ->
            PlaySession(
                connection = connection(server.ip, profiles.other.nativeNetwork, protocol(server), quickPlay),
                account = account,
                version = version,
                profiles = overridden,
                preload = preload,
            )
        }
    }

    /** The protocol of [server]; one that the list has not pinged yet, or never does (direct connect, LAN, quick play), is asked now. Without an answer the join itself reports the failure. */
    fun protocol(server: ServerData): Int {
        if (!server.protocolKnown) ask(server.ip)?.let { server.answered(it) }
        return server.protocol
    }

    /** The protocol of the server at [host], where another one of [previous] sends the player; without an answer it speaks the same. */
    fun transferProtocol(host: String, port: Int, previous: Int): Int {
        val bare = host.removeSurrounding("[", "]")
        return ask(if (':' in bare) "[$bare]:$port" else "$bare:$port", TRANSFER_ASK_SECONDS) ?: previous
    }

    /** The answer counts even when the server hangs up right after it; an address that fails leaves the others their turn. */
    private fun ask(address: String, seconds: Long = ASK_SECONDS): Int? {
        val done = CountDownLatch(1)
        val protocol = AtomicReference<Int?>()
        val session = StatusSession(address)
        session::status.observe(this) { if (it != null) { protocol.set(it.protocolId); done.countDown() } }
        session::error.observe(this) { if (it != null && session.state == StatusSessionStates.ERROR) done.countDown() }
        session.ping()
        done.await(seconds, TimeUnit.SECONDS)
        session.cancel()
        return protocol.get()
    }

    /** The handshake is built from the same text that was resolved, so a cleaned up address (a scheme, spaces, a trailing slash) gets no stray `_o`. */
    fun connection(ip: String, native: Boolean, protocol: Int, quickPlay: Boolean = false): NetworkConnection {
        val typed = if (quickPlay) ip else DNSUtil.fixAddress(ip)
        val addresses = if (quickPlay) DNSUtil.resolveQuickPlay(typed) else DNSUtil.resolve(typed)
        val address = addresses.firstOrNull() ?: throw UnknownHostException(ip)
        return NetworkConnection(address, native, typed, serverProtocol = protocol)
    }

    private fun overrides(profiles: Map<ResourceLocation, String>): Map<ProfileType<*>, String> {
        val overrides: MutableMap<ProfileType<*>, String> = mutableMapOf()
        for ((type, name) in profiles) {
            overrides[ProfileManagers[type]?.type ?: continue] = name
        }
        return overrides
    }
}
