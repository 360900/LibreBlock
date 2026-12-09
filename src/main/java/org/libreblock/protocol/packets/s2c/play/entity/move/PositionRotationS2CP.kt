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
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import kotlin.math.cos
import kotlin.math.sin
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
        val entity = session.player
        val physics = entity.physics
        val position = MVec3d(this.position)
        if (flags.isBitMask(RELATIVE_X)) position.x += physics.position.x
        if (flags.isBitMask(RELATIVE_Y)) position.y += physics.position.y
        if (flags.isBitMask(RELATIVE_Z)) position.z += physics.position.z

        val yaw = if (flags.isBitMask(RELATIVE_YAW)) rotation.yaw + physics.rotation.yaw else rotation.yaw
        val pitch = if (flags.isBitMask(RELATIVE_PITCH)) rotation.pitch + physics.rotation.pitch else rotation.pitch
        val rotation = EntityRotation(yaw, pitch)

        val current = physics.velocity.unsafe.let { if (flags.isBitMask(ROTATE_VELOCITY)) rotate(it, physics.rotation, rotation) else it }
        val velocity = MVec3d(this.velocity)
        if (flags.isBitMask(RELATIVE_VELOCITY_X)) velocity.x += current.x
        if (flags.isBitMask(RELATIVE_VELOCITY_Y)) velocity.y += current.y
        if (flags.isBitMask(RELATIVE_VELOCITY_Z)) velocity.z += current.z

        physics.velocity.put(velocity.unsafe)
        entity.forceTeleport(position.unsafe)
        entity.forceRotate(rotation)

        session.connection.send(ConfirmTeleportC2SP(teleportId, position.unsafe, rotation))
        session.connection.send(PositionRotationC2SP(position.unsafe, position.y + physics.eyeHeight, rotation, false))

        if (session.state == PlaySessionStates.SPAWNING) {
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

        /** Turns [velocity] with the view: into the [from] look frame, then out of the [to] one. */
        fun rotate(velocity: Vec3d, from: EntityRotation, to: EntityRotation): Vec3d {
            var (x, y, z) = Triple(velocity.x, velocity.y, velocity.z)
            fun yaw(degrees: Float) { val r = Math.toRadians(degrees.toDouble()); val (c, s) = cos(r) to sin(r); val nx = x * c - z * s; z = x * s + z * c; x = nx }
            fun pitch(degrees: Float) { val r = Math.toRadians(degrees.toDouble()); val (c, s) = cos(r) to sin(r); val ny = y * c - z * s; z = y * s + z * c; y = ny }
            yaw(-from.yaw)
            pitch(to.pitch - from.pitch)
            yaw(to.yaw)
            return Vec3d(x, y, z)
        }
    }
}
