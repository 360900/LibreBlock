/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.c2s.play.entity.move

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ConfirmTeleportC2SP(
    val teleportId: Int,
    val position: Vec3d,
    val rotation: EntityRotation,
) : PlayC2SPacket {

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeVarInt(teleportId)
        buffer.writeDouble(position.x)
        buffer.writeDouble(position.y)
        buffer.writeDouble(position.z)
        buffer.writeFloat(rotation.yaw)
        buffer.writeFloat(rotation.pitch)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Confirm teleport (teleportId=$teleportId, position=$position, rotation=$rotation)" }
    }
}
