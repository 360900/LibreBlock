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

package org.libreblock.data.entities.entities.player.local

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Tickable
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.GroundChangeC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.VehicleInputC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ToggleFlyC2SP

class MovementPacketSender(
    private val physics: LocalPlayerPhysics,
) : Tickable {
    private val player = physics.entity
    private val session = player.session

    var flying = false
    private var sprinting = false
    private var sneaking = false

    private var position = Vec3d.EMPTY
    private var rotation = EntityRotation.EMPTY
    private var onGround = false
    private var horizontalCollision = false

    private var lastPacket = 0


    private fun sendSprinting(sprinting: Boolean) {
        if (this.sprinting == sprinting) {
            return
        }
        session.connection.send(EntityActionC2SP(player.id, if(sprinting) EntityActionC2SP.EntityActions.START_SPRINTING else EntityActionC2SP.EntityActions.STOP_SPRINTING))
        this.sprinting = sprinting
    }

    private fun sendSneaking(sneaking: Boolean) {
        if (this.sneaking == sneaking) {
            return
        }
        session.connection.send(EntityActionC2SP(player.id, if(sneaking) EntityActionC2SP.EntityActions.START_SNEAKING else EntityActionC2SP.EntityActions.STOP_SNEAKING))
        this.sneaking = sneaking
    }


    fun sendFly() {
        val abilities = player.abilities
        val flying = abilities.flying
        if (this.flying == flying) {
            return
        }
        this.flying = flying
        session.connection.send(ToggleFlyC2SP(abilities))
    }

    private fun sendMovement(position: Vec3d, rotation: EntityRotation, onGround: Boolean, horizontalCollision: Boolean) {
        this.lastPacket++

        val positionChange = Vec3dUtil.distance2(position, this.position) > MIN_MOVEMENT_SQUARED
        val sendPosition = positionChange || this.lastPacket >= MAX_POSITION_PACKET_INTERVAL
        val sendRotation = rotation != this.rotation

        val packet = when {
            sendPosition && sendRotation -> PositionRotationC2SP(position, physics.eyeY, rotation, onGround, horizontalCollision)
            sendPosition -> PositionC2SP(position, physics.eyeY, onGround, horizontalCollision)
            sendRotation -> RotationC2SP(rotation, onGround, horizontalCollision)
            onGround != this.onGround || horizontalCollision != this.horizontalCollision -> GroundChangeC2SP(onGround, horizontalCollision)
            else -> null
        }
        packet?.let { session.connection.send(it) }

        if (sendPosition) {
            this.lastPacket = 0
            if (positionChange) {
                this.position = position
            }
        }
        if (sendRotation) {
            this.rotation = rotation
        }
        this.onGround = onGround
        this.horizontalCollision = horizontalCollision
    }

    private fun sendAll() {
        sendSprinting(player.isSprinting)
        sendSneaking(player.isSneaking)

        if (session.camera.entity == session.player) {
            sendMovement(player.physics.position, player.physics.rotation, player.physics.onGround, player.physics.horizontalCollision)
        }
    }

    private fun sendVehicle(vehicle: Entity) {
        session.connection.send(RotationC2SP(player.physics.rotation, player.physics.onGround, player.physics.horizontalCollision))
        session.connection.send(VehicleInputC2SP(physics.input.sideways, physics.input.forwards, player.input.jump, player.input.sneak))
        if (vehicle == player || !vehicle.clientControlled) {
            return
        }
        session.connection.send(MoveVehicleC2SP(vehicle.physics.position, vehicle.physics.rotation))
        sendSprinting(player.isSprinting)
    }

    fun sendPositionRotation() {
        session.connection.send(PositionRotationC2SP(physics.position, physics.eyeY, physics.rotation, physics.onGround, physics.horizontalCollision))
    }

    override fun tick() {
        val vehicle = player.attachment.getRootVehicle()
        if (vehicle != null) {
            sendVehicle(vehicle)
        } else {
            sendAll()
        }
    }

    companion object {
        const val MIN_MOVEMENT_SQUARED = 0.0002
        const val MAX_POSITION_PACKET_INTERVAL = 20
    }
}
