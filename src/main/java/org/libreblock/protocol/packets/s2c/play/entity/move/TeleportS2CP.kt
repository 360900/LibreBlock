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
package org.libreblock.protocol.packets.s2c.play.entity.move

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class TeleportS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readEntityId()
    val position: Vec3d = buffer.readVec3d()
    val velocity: Vec3d = buffer.readVec3d()
    val rotation: EntityRotation = EntityRotation(buffer.readFloat(), buffer.readFloat())
    val flags: Int = buffer.readInt()
    val onGround: Boolean = buffer.readBoolean()

    /** entity/interpolation-tracking 14. */
    override fun handle(session: PlaySession) {
        val entities = session.world.entities
        val entity = entities[entityId]
        if (entity == null) {
            if (entities.formerVehicle != entityId) return
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Teleporting the player with its former vehicle $entityId" }
            PositionRotationS2CP.teleport(session.player, position, velocity, rotation, flags)
            return
        }
        val source = Triple(entity.currentPosition, entity.knownMovement, entity.currentRotation)
        val (target, velocity, rotation) = PositionRotationS2CP.resolve(source.first, source.second, source.third, position, velocity, rotation, flags)
        val interpolate = (entity.isTicking || !entity.isLocallyAuthoritative || flags and RELATIVE_POSITION != 0) && Vec3dUtil.distance2(source.first, target) <= EntityPositionSyncS2CP.SNAP_DISTANCE
        if (interpolate) {
            entity.moveOrInterpolate(InterpolationPath.linear(target), rotation.yaw, rotation.pitch)
            entity.setVelocity(velocity)
        } else {
            PositionRotationS2CP.teleport(entity, position, this.velocity, this.rotation, flags, source)
        }
        entity.setOnGround(onGround)
        if (interpolate || !session.player.isPassengerOf(entity)) return
        entity.repositionPlayer()
        if (entity.isLocallyAuthoritative) session.connection.send(MoveVehicleC2SP(entity.physics.position, entity.physics.rotation, entity.physics.onGround))
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity teleport (entityId=$entityId, position=$position, velocity=$velocity, rotation=$rotation, flags=$flags, onGround=$onGround)" }
    }

    private companion object {
        const val RELATIVE_POSITION = PositionRotationS2CP.RELATIVE_X or PositionRotationS2CP.RELATIVE_Y or PositionRotationS2CP.RELATIVE_Z
    }
}
