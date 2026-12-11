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
import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.math.SineTable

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
        if (entity.attachment.vehicle == null) teleport(entity, position, velocity, rotation, flags)

        session.connection.send(ConfirmTeleportC2SP(teleportId, entity.physics.position, entity.physics.rotation))

        if (session.state == PlaySessionStates.SPAWNING) {
            @Suppress("SENSELESS_COMPARISON")
            if (entity.renderInfo != null) entity.renderInfo.reset()
        }
        session.load.positioned = true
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

        /** Teleport relative resolution (entity/interpolation-tracking, Constants and formulas): position, velocity and rotation. */
        fun resolve(position: Vec3d, velocity: Vec3d, rotation: EntityRotation, change: Vec3d, changeVelocity: Vec3d, changeRotation: EntityRotation, flags: Int, exact: Boolean = false): Triple<Vec3d, Vec3d, EntityRotation> {
            val next = relativeRotation(rotation, changeRotation.yaw, flags.isBitMask(RELATIVE_YAW), changeRotation.pitch, flags.isBitMask(RELATIVE_PITCH))
            val base = if (flags.isBitMask(ROTATE_VELOCITY)) rotate(velocity, rotation, next, exact) else velocity
            val resolved = Vec3d(
                if (flags.isBitMask(RELATIVE_VELOCITY_X)) base.x + changeVelocity.x else changeVelocity.x,
                if (flags.isBitMask(RELATIVE_VELOCITY_Y)) base.y + changeVelocity.y else changeVelocity.y,
                if (flags.isBitMask(RELATIVE_VELOCITY_Z)) base.z + changeVelocity.z else changeVelocity.z,
            )
            return Triple(relativePosition(position, change, flags), resolved, next)
        }

        /** Snaps [entity] to the change; the old position and rotation move by the same arithmetic (entity/interpolation-tracking 14c). */
        fun teleport(entity: Entity, change: Vec3d, changeVelocity: Vec3d, changeRotation: EntityRotation, flags: Int, source: Triple<Vec3d, Vec3d, EntityRotation> = Triple(entity.physics.position, entity.physics.velocity.unsafe, entity.physics.rotation), exact: Boolean = false) {
            val physics = entity.physics
            val (position, velocity, rotation) = resolve(source.first, source.second, source.third, change, changeVelocity, changeRotation, flags, exact)
            val (oldPosition, _, oldRotation) = resolve(physics.oldPosition, Vec3d.EMPTY, physics.oldRotation, change, changeVelocity, changeRotation, flags)
            entity.forceTeleport(position)
            entity.setVelocity(velocity)
            entity.forceRotate(rotation)
            physics.setOld(oldPosition, oldRotation)
            @Suppress("SENSELESS_COMPARISON")
            if (entity.renderInfo != null) entity.renderInfo.sync()
        }

        /** [exact] takes the table with exact quarter turns of entity/interpolation-tracking 36, else the one of physics/movement 17a. */
        fun rotate(velocity: Vec3d, from: EntityRotation, to: EntityRotation, exact: Boolean = false): Vec3d {
            val pitch = ((from.pitch - to.pitch).toDouble() * (Math.PI / 180.0)).toFloat()
            val yaw = ((from.yaw - to.yaw).toDouble() * (Math.PI / 180.0)).toFloat()
            var sin = sin(pitch, exact)
            var cos = cos(pitch, exact)
            val y = velocity.y * cos + velocity.z * sin
            var z = velocity.z * cos - velocity.y * sin
            sin = sin(yaw, exact)
            cos = cos(yaw, exact)
            val x = velocity.x * cos + z * sin
            z = z * cos - velocity.x * sin
            return Vec3d(x, y, z)
        }

        private fun sin(radians: Float, exact: Boolean) = (if (exact) SineTable.sin(radians.toDouble()) else VanillaMath.sin(radians)).toDouble()
        private fun cos(radians: Float, exact: Boolean) = (if (exact) SineTable.cos(radians.toDouble()) else VanillaMath.cos(radians)).toDouble()
    }
}
