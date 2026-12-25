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

package org.libreblock.client.resourcepack

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.protocol.ServerConnection
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Sends the pack statuses of [connection]; those of kept packs may come before its login ended, which has no packet for them, and wait. */
class PackStatuses(private val connection: ServerConnection) {
    private val network = connection.nullCast<NetworkConnection>()
    private val waiting = ArrayDeque<ResourcepackC2SP>()

    init {
        network?.let { it::state.observe(this) { flush() } }
    }

    private val ready get() = network == null || network.state == ProtocolStates.CONFIGURATION || network.state == ProtocolStates.PLAY

    fun send(packet: ResourcepackC2SP) {
        synchronized(waiting) { waiting += packet }
        flush()
    }

    private fun flush() {
        synchronized(waiting) {
            while (ready) {
                val packet = waiting.removeFirstOrNull() ?: break
                try {
                    connection.send(packet)
                } catch (error: Throwable) {
                    Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "Can not send server pack response: $error" }
                }
            }
        }
    }
}
