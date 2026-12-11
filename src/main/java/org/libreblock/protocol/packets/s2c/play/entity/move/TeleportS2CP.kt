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
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.RELATIVE_PITCH
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.RELATIVE_VELOCITY_X
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.RELATIVE_VELOCITY_Y
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.RELATIVE_VELOCITY_Z
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.RELATIVE_X
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.RELATIVE_Y
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.RELATIVE_YAW
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.RELATIVE_Z
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP.Companion.ROTATE_VELOCITY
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

    private fun relative(value: Double, current: Double, flag: Int) = if (flags and flag != 0) current + value else value
    private fun relative(value: Float, current: Float, flag: Int) = if (flags and flag != 0) current + value else value

    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId] ?: return
        val physics = entity.physics
        val target = Vec3d(relative(position.x, physics.position.x, RELATIVE_X), relative(position.y, physics.position.y, RELATIVE_Y), relative(position.z, physics.position.z, RELATIVE_Z))

        if (entity.clientControlled) return entity.forceTeleport(target)

        val rotation = EntityRotation(relative(rotation.yaw, physics.rotation.yaw, RELATIVE_YAW), relative(rotation.pitch, physics.rotation.pitch, RELATIVE_PITCH))
        val current = physics.velocity.unsafe.let { if (flags and ROTATE_VELOCITY != 0) PositionRotationS2CP.rotate(it, physics.rotation, rotation) else it }
        physics.velocity.put(Vec3d(relative(velocity.x, current.x, RELATIVE_VELOCITY_X), relative(velocity.y, current.y, RELATIVE_VELOCITY_Y), relative(velocity.z, current.z, RELATIVE_VELOCITY_Z)))
        if (Vec3dUtil.distance2(physics.position, target) <= EntityPositionSyncS2CP.SNAP_DISTANCE) {
            entity.moveOrInterpolate(InterpolationPath.linear(target), rotation.yaw, rotation.pitch)
        } else {
            entity.snap(target, rotation.yaw, rotation.pitch)
        }
        physics.onGround = onGround
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity teleport (entityId=$entityId, position=$position, velocity=$velocity, rotation=$rotation, flags=$flags, onGround=$onGround)" }
    }
}
