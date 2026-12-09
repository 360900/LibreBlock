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

package org.libreblock.protocol.packets.s2c.play.entity.move

import org.libreblock.data.entities.EntityRotation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class PlayerRotationS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val yaw = buffer.readFloat()
    val relativeYaw = buffer.readBoolean()
    val pitch = buffer.readFloat()
    val relativePitch = buffer.readBoolean()

    override fun handle(session: PlaySession) {
        val current = session.player.physics.rotation
        session.player.forceRotate(EntityRotation(if (relativeYaw) current.yaw + yaw else yaw, if (relativePitch) current.pitch + pitch else pitch))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Player rotation (yaw=$yaw, relativeYaw=$relativeYaw, pitch=$pitch, relativePitch=$relativePitch)" }
    }
}
