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

package org.libreblock.protocol

import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.tick.TeleportAnswers
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.via.ViaTranslation
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

interface ServerConnection {
    val identifier: String

    /** The protocol the server announced; an older one than ours is joined through [org.libreblock.protocol.via.ViaTranslation]. */
    val serverProtocol: Int get() = ProtocolDefinition.PROTOCOL_VERSION

    /** The older release the server speaks, null for the one of this client. */
    val release: ProtocolVersion? get() = ViaTranslation.release(serverProtocol)

    val active: Boolean

    fun connect(session: Session)
    fun disconnect()
    fun detach()

    /** Closes the connection for a server transfer: nothing more is read or dispatched, and packets already sent leave first, in the current phase. */
    fun handOff() = disconnect()

    /** Holds back what is sent while the answer to a teleport waits. */
    val teleports: TeleportAnswers

    fun send(packet: C2SPacket) = teleports.send(packet)

    /** Writes [packet] at once, before those held back. */
    fun write(packet: C2SPacket)

    /** What the translation keeps of this connection, null without one. */
    val translation: UserConnection? get() = null

    /** Makes an item this client worked out itself known to the translation, for the clicks sent from now on. */
    fun know(item: ViaItem) = Unit

    operator fun plusAssign(packet: C2SPacket) = send(packet)
}
