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
package org.libreblock.protocol.packets.c2s.login

import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.ProtocolVersions.V_23W31A
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class StartC2SP(
    val username: String,
    val sessionId: UUID,
    val publicKey: PlayerPublicKey?,
    val profileUUID: UUID? = null,
) : PlayC2SPacket {

    constructor(player: LocalPlayerEntity, sessionId: UUID) : this(player.session.account.username, sessionId, player.keyManagement.key?.playerKey, player.uuid)

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeString(username)
        if (buffer.versionId < ProtocolVersions.V_22W43A) {
            if (buffer.versionId >= ProtocolVersions.V_22W42A) {
                buffer.writeUUID(sessionId)
            }
            if (buffer.versionId >= ProtocolVersions.V_22W17A) {
                buffer.writeOptional(publicKey) { buffer.writePublicKey(it) }
            }
        }
        if (buffer.versionId >= ProtocolVersions.V_1_19_1_PRE2) {
            if (buffer.versionId >= V_23W31A) {
                buffer.writeUUID(profileUUID!!)
            } else {
                buffer.writeOptional(profileUUID) { buffer.writeUUID(it) }
            }
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Login start (username=$username, publicKey=$publicKey)" }
    }
}
