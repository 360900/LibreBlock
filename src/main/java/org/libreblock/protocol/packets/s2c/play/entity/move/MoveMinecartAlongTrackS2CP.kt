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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class MoveMinecartAlongTrackS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readEntityId()
    val steps: List<Step> = buffer.readArray {
        Step(
            position = buffer.readVec3d(),
            velocity = buffer.readVec3d(),
            rotation = buffer.readEntityRotation(),
            weight = buffer.readFloat(),
        )
    }.toList()

    /** entity/interpolation-tracking 16. */
    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId].nullCast<AbstractMinecart>() ?: return
        entity.addTrack(steps.map { AbstractMinecart.TrackStep(it.position, it.velocity, it.rotation.yaw, it.rotation.pitch, it.weight) })
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Minecart move (entityId=$entityId, steps=${steps.size})" }
    }

    class Step(val position: Vec3d, val velocity: Vec3d, val rotation: EntityRotation, val weight: Float)
}
