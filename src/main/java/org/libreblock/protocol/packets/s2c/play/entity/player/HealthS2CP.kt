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
package org.libreblock.protocol.packets.s2c.play.entity.player

import de.bixilon.kutil.math.simple.FloatMath.clamp
import de.bixilon.kutil.math.simple.IntMath.clamp
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class HealthS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val hp: Float = buffer.readFloat()
    val hunger = if (buffer.versionId < ProtocolVersions.V_14W04A) {
        buffer.readUnsignedShort()
    } else {
        buffer.readVarInt()
    }
    val saturation: Float = buffer.readFloat()

    override fun handle(session: PlaySession) {
        session.player.healthCondition = HealthCondition(
            hp = maxOf(0.0f, hp),
            hunger = hunger.clamp(0, 20),
            saturation = saturation.clamp(0.0f, 20.0f),
        )


        if (hp == 0.0f) {
            if (session.state == PlaySessionStates.PLAYING) {
                session.state = PlaySessionStates.DEAD
            }

            if (session.profiles.session.autoRespawn) {
                session.connection.send(ClientActionC2SP(ClientActionC2SP.ClientActions.PERFORM_RESPAWN))
            }
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Health set (hp=$hp, hunger=$hunger, saturation=$saturation)" }
    }
}
