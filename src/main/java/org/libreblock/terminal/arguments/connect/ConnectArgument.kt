/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.terminal.arguments.connect

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.client.Client
import org.libreblock.client.JoinPreload
import org.libreblock.client.server.ServerData
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.accounts.Account
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.network.session.status.StatusPingException
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.DNSUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ConnectArgument : OptionGroup(), AutoConnectFactory {
    val address by option("--address", help = "Address of the server, with an optional port").required()

    /** The world loads while the server is looked up and asked. */
    private fun preloading(create: (Version, SelectedProfiles, SessionPreload?) -> PlaySession): PlaySession {
        val version = Versions[VersionLoader.VANILLA]!!
        val profiles = SelectedProfiles()
        return JoinPreload.join(Client.active?.preload, profiles, version) { create(version, profiles, it) }
    }

    private fun create(account: Account): PlaySession = preloading { version, profiles, preload ->
        val latch = SimpleLatch(1)

        Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "Pinging server $address to get version..." }
        val ping = StatusSession(address)
        ping::state.observe(this) { if (it == StatusSessionStates.PING_DONE || it == StatusSessionStates.ERROR) latch.dec() }
        ping.ping()

        latch.await()
        ping.error?.let { throw StatusPingException(address, it) }

        val protocol = ping.status?.protocolId ?: ProtocolDefinition.PROTOCOL_VERSION
        PlaySession(
            connection = NetworkConnection(ping.address!!, true, DNSUtil.fixAddress(address), serverProtocol = protocol), // TODO: native network (from config)
            account = account,
            version = version,
            profiles = profiles,
            preload = preload,
        ).apply { server = ServerData(address, address).also { it.answered(protocol) } }
    }

    override fun version(name: String) = ViaTranslation.version(name)

    override fun create(version: Version, account: Account): PlaySession {
        if (version == Versions.AUTOMATIC) {
            return create(account)
        }
        Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "Connecting to $address, with version $version using account $account..." }
        return preloading { vanilla, profiles, preload -> PlaySession(
            connection = NetworkConnection(DNSUtil.resolve(address).first(), true, DNSUtil.fixAddress(address), serverProtocol = version.protocolId), // TODO: native network (from config)
            account = account,
            version = vanilla,
            profiles = profiles,
            preload = preload,
        ).apply { server = ServerData(address, address).also { it.answered(version.protocolId) } } }
    }
}
