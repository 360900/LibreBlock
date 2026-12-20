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

package org.libreblock.protocol.network.session.status

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.modding.event.events.session.status.StatusSessionCreateEvent
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.protocol.AddressResolver
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.status.StatusRequestC2SP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.status.ServerStatus
import org.libreblock.protocol.status.StatusPing
import org.libreblock.protocol.status.StatusPong
import org.libreblock.protocol.versions.Version
import org.libreblock.util.DNSUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogMessageType

class StatusSession(
    var hostname: String,
    var forcedVersion: Version? = null,
) : Session() {
    var connection: NetworkConnection? = null
    var address: ServerAddress? = null
    private var resolver: AddressResolver? = null

    var status: ServerStatus? by observed(null)
    var ping: StatusPing? by observed(null)
    var pong: StatusPong? by observed(null)

    var serverVersion: Version? = null

    var state by observed(StatusSessionStates.WAITING)

    val timeout = TimeoutHandler(this)

    init {
        this::error.observe(this) {
            if (it == null) return@observe
            terminate()
            status = null
            ping = null
            pong = null
            serverVersion = null
            state = StatusSessionStates.ERROR
        }
        GlobalEventMaster.fire(StatusSessionCreateEvent(this))

        this::error.observe(this) {
            if (it == null) return@observe
            tryNext()
        }
    }

    private fun NetworkConnection.register() {
        this::state.observe(this) {
            if (this@StatusSession.connection != this) return@observe
            when (it) {
                ProtocolStates.HANDSHAKE -> {
                    // send handshake
                    val handshake = AddressBuilder.typed(DNSUtil.fixAddress(hostname), this.address.reportedHostname, this.address.port)
                    send(HandshakeC2SP(handshake.host, handshake.port, HandshakeC2SP.Actions.STATUS, forcedVersion?.protocolId ?: ProtocolDefinition.PROTOCOL_VERSION))
                    state = ProtocolStates.STATUS
                }

                ProtocolStates.STATUS -> {
                    this@StatusSession.state = StatusSessionStates.QUERYING_STATUS
                    send(StatusRequestC2SP())
                }

                null -> if (this@StatusSession.state != StatusSessionStates.PING_DONE && error == null) error = IllegalStateException("Connection closed")

                else -> throw IllegalStateException("Illegal status state: $it")
            }
        }
    }

    override fun terminate() {
        timeout.cancel()
        val connection = this.connection
        this.connection = null
        connection?.disconnect()
        state = StatusSessionStates.WAITING
    }

    /** Set by [cancel]: no further connection is opened. */
    @Volatile
    private var cancelled = false

    /** Ends this ping for good: closes the connection, also one still connecting, and tries no other address. */
    @Synchronized
    fun cancel() {
        cancelled = true
        terminate()
    }

    fun reset() {
        status = null
        ping = null
        pong = null
        serverVersion = null
        error = null
        address = null
    }

    @Synchronized
    private fun tryNext(): Boolean {
        if (cancelled) return false
        val network = resolver?.tryNext() ?: return false
        this.connection = network

        if (state == StatusSessionStates.ESTABLISHING) {
            error("Already connecting!")
        }

        timeout.register()
        Log.log(LogMessageType.NETWORK) { "Pinging ${network.address} (from ${this.hostname})" }

        state = StatusSessionStates.ESTABLISHING
        network.register()
        network.connect(this)

        return true
    }

    fun ping() {
        if (cancelled) return
        if (state == StatusSessionStates.RESOLVING || state == StatusSessionStates.ESTABLISHING) {
            error("Already connecting!")
        }
        terminate()
        reset()

        state = StatusSessionStates.RESOLVING
        try {
            val resolver = AddressResolver(hostname)
            this.resolver = resolver
        } catch (error: Exception) {
            Log.log(LogMessageType.NETWORK) { "Can not resolve ${this.hostname}" }
            this.error = error
            return
        }
        tryNext()
    }
}
