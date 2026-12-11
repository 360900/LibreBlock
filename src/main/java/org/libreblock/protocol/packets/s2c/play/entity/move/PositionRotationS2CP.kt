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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.data.entities.EntityRotation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class PositionRotationS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val teleportId = buffer.readVarInt()
    val position = Vec3d(buffer.readDoubleArray(3))
    val velocity = Vec3d(buffer.readDoubleArray(3))
    val rotation = EntityRotation(buffer.readFloat(), buffer.readFloat())
    private val flags = buffer.readInt()

    override fun handle(session: PlaySession) {
        session.predictions.teleport()
        session.camera.interactions.breaking.stop()
        val entity = session.player
        val physics = entity.physics
        val position = relativePosition(physics.position, this.position, flags)
        val rotation = relativeRotation(physics.rotation, rotation.yaw, flags.isBitMask(RELATIVE_YAW), rotation.pitch, flags.isBitMask(RELATIVE_PITCH))

        val base = if (flags.isBitMask(ROTATE_VELOCITY)) rotate(physics.velocity.unsafe, physics.rotation, rotation) else physics.velocity.unsafe
        val velocity = MVec3d(this.velocity)
        if (flags.isBitMask(RELATIVE_VELOCITY_X)) velocity.x += base.x
        if (flags.isBitMask(RELATIVE_VELOCITY_Y)) velocity.y += base.y
        if (flags.isBitMask(RELATIVE_VELOCITY_Z)) velocity.z += base.z

        if (entity.attachment.vehicle == null) {
            physics.velocity.put(velocity.unsafe)
            entity.forceTeleport(position)
            entity.forceRotate(rotation)
        }

        session.connection.send(ConfirmTeleportC2SP(teleportId, physics.position, physics.rotation))

        if (session.state == PlaySessionStates.SPAWNING) {
            @Suppress("SENSELESS_COMPARISON")
            if (entity.renderInfo != null) entity.renderInfo.reset()
            session.state = PlaySessionStates.PLAYING
            session.connection.send(PlayerLoadedC2SP())
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Position + rotation (teleportId=$teleportId, position=$position, velocity=$velocity, rotation=$rotation, flags=$flags)" }
    }

    companion object {
        const val RELATIVE_X = 0x01
        const val RELATIVE_Y = 0x02
        const val RELATIVE_Z = 0x04
        const val RELATIVE_YAW = 0x08
        const val RELATIVE_PITCH = 0x10
        const val RELATIVE_VELOCITY_X = 0x20
        const val RELATIVE_VELOCITY_Y = 0x40
        const val RELATIVE_VELOCITY_Z = 0x80
        const val ROTATE_VELOCITY = 0x100

        fun relativePosition(current: Vec3d, position: Vec3d, flags: Int) = Vec3d(
            if (flags.isBitMask(RELATIVE_X)) current.x + position.x else position.x,
            if (flags.isBitMask(RELATIVE_Y)) current.y + position.y else position.y,
            if (flags.isBitMask(RELATIVE_Z)) current.z + position.z else position.z,
        )

        fun relativeRotation(current: EntityRotation, yaw: Float, relativeYaw: Boolean, pitch: Float, relativePitch: Boolean): EntityRotation {
            val nextYaw = if (relativeYaw) current.yaw + yaw else yaw
            val nextPitch = if (relativePitch) current.pitch + pitch else pitch
            return EntityRotation(nextYaw, nextPitch.coerceIn(-90.0f, 90.0f))
        }

        fun rotate(velocity: Vec3d, from: EntityRotation, to: EntityRotation): Vec3d {
            val pitch = ((from.pitch - to.pitch).toDouble() * (Math.PI / 180.0)).toFloat()
            val yaw = ((from.yaw - to.yaw).toDouble() * (Math.PI / 180.0)).toFloat()
            var sin = VanillaMath.sin(pitch).toDouble()
            var cos = VanillaMath.cos(pitch).toDouble()
            val y = velocity.y * cos + velocity.z * sin
            var z = velocity.z * cos - velocity.y * sin
            sin = VanillaMath.sin(yaw).toDouble()
            cos = VanillaMath.cos(yaw).toDouble()
            val x = velocity.x * cos + z * sin
            z = z * cos - velocity.x * sin
            return Vec3d(x, y, z)
        }
    }
}
