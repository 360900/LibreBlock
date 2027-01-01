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

package org.libreblock.protocol.network.network.client.test

import com.viaversion.viaversion.api.connection.UserConnection
import org.libreblock.protocol.ServerConnection
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.tick.TeleportAnswers
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.protocol.ProtocolDefinition
import java.util.concurrent.ConcurrentLinkedQueue
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

class TestNetwork(
    session: Session,
) : ServerConnection {
    override val identifier: String
        get() = "test"
    override var active = false
    override var serverProtocol = ProtocolDefinition.PROTOCOL_VERSION
    override val teleports = TeleportAnswers(::write)
    private var queue = ConcurrentLinkedQueue<C2SPacket>()

    /** Gets what [know] is told, null forgets it. */
    var known: ((ViaItem) -> Unit)? = null

    override var translation: UserConnection? = null

    override fun connect(session: Session) {
        active = true
    }

    override fun disconnect() {
        active = false
    }

    override fun detach() = Unit


    override fun write(packet: C2SPacket) {
        if (queue.size > 15) {
            // leaking
            return
        }
        queue += packet
    }

    override fun know(item: ViaItem) {
        known?.invoke(item)
    }

    fun take(): C2SPacket? {
        if (queue.isEmpty()) {
            return null
        }
        return queue.remove()
    }
}
