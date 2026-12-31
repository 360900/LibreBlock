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
import org.libreblock.data.entities.entities.Entity
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.sqrt

class MoveVehicleS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val position: Vec3d = buffer.readVec3d()
    val yaw: Float = buffer.readFloat()
    val pitch: Float = buffer.readFloat()

    /** entity/interpolation-tracking 15; the reply carries an active interpolation target (physics/vehicles 45). */
    override fun handle(session: PlaySession) {
        val vehicle = session.player.attachment.getRootVehicle() ?: return
        if (!vehicle.isLocallyAuthoritative) return
        if (sqrt(Vec3dUtil.distance2(vehicle.currentPosition, position)) > SNAP_DISTANCE) {
            vehicle.interpolator?.cancel()
            vehicle.clampSnap(position, yaw, pitch, keepOldPosition = true)
        }
        answer(session, vehicle) { MoveVehicleC2SP(vehicle.currentPosition, vehicle.currentRotation, vehicle.physics.onGround) }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Vehicle move (position=$position, yaw=$yaw, pitch=$pitch)" }
    }

    companion object {
        const val SNAP_DISTANCE = 1.0E-5f.toDouble()

        /** Sends the [packet] of [vehicle] once no teleport waits, unless the player rides something else or lost control by then: it does not name the vehicle. */
        fun answer(session: PlaySession, vehicle: Entity, packet: () -> MoveVehicleC2SP) {
            val root = session.player.attachment.getRootVehicle()
            session.connection.teleports.follow {
                val same = session.player.attachment.getRootVehicle() === root && session.player.isPassengerOf(vehicle)
                if (same && vehicle.isLocallyAuthoritative) packet() else null
            }
        }
    }
}
