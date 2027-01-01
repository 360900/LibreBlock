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

package org.libreblock.protocol.network

import com.viaversion.viaversion.api.connection.UserConnection
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.protocol.ServerConnection
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.network.client.ClientNetwork
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.tick.TeleportAnswers
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

class NetworkConnection(
    val address: ServerAddress,
    val native: Boolean,
    val serverAddress: String = address.toString(),
    val transferProperties: Map<String, String> = emptyMap(),
    val transfer: Boolean = false,
    val transferPort: Int = address.port,
    override val serverProtocol: Int = ProtocolDefinition.PROTOCOL_VERSION,
    /** To this client's own singleplayer server, which never times out a read. */
    val local: Boolean = false,
) : ServerConnection {
    /** Decided once: the look up takes a lock. */
    override val release by lazy { ViaTranslation.release(serverProtocol) }
    override val teleports = TeleportAnswers(::write)
    var client: ClientNetwork? = null
        private set
    override val identifier = address.toString()
    override var active by observed(false)
        private set
    var state: ProtocolStates? by DataObserver(null, RWLock.rwlock())

    /** The state before the connection closed: a transfer is handled after its server hung up (ui/multiplayer-realms 2, protocol/cookies-transfers-links 2). */
    @Volatile
    var lastState: ProtocolStates? = null
        private set

    /** The error that ended this connection, as its session got it; other errors of the session are not the connection's. */
    @Volatile
    var failure: Throwable? = null
        internal set

    /** The server ended the stream, not this client. */
    @Volatile
    var ended = false

    init {
        this::state.observe(this) {
            if (it != null) lastState = it
            active = it != null
        }
    }

    override fun connect(session: Session) {
        Log.log(LogMessageType.NETWORK, level = LogLevels.INFO) { "Connecting to server: $address" }
        if (client != null) throw IllegalStateException("Already connected???")
        val netty = NettyClient(this, session)
        this.client = netty
        netty.connect()
    }

    override fun disconnect() {
        client?.disconnect()
    }

    override fun detach() {
        client?.detach()
    }

    override fun handOff() {
        teleports.flush()
        client?.handOff()
    }

    override fun write(packet: C2SPacket) {
        client?.send(packet)
    }

    override val translation: UserConnection? get() = client?.translation

    override fun know(item: ViaItem) {
        client?.know(item)
    }
}
