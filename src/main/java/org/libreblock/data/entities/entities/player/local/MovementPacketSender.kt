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
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.GroundChangeC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.VehicleInputC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ToggleFlyC2SP
import org.libreblock.protocol.via.ViaTranslation

class MovementPacketSender(
    private val physics: LocalPlayerPhysics,
) {
    private val player = physics.entity
    private val session = player.session

    var flying = false
    var sprinting = false
        private set
    var inputFlags = 0
        private set

    private var position = Vec3d.EMPTY
    private var rotation = EntityRotation.EMPTY
    private var onGround = false
    private var horizontalCollision = false

    private var lastPacket = 0


    /** The last-sent state of a new local player (other/gaps-7 statements 18.1 and 19). */
    fun respawn(sprinting: Boolean, inputFlags: Int) {
        this.sprinting = sprinting
        this.inputFlags = inputFlags
    }

    private fun sendSprinting(sprinting: Boolean) {
        if (this.sprinting == sprinting) {
            return
        }
        session.connection.send(EntityActionC2SP(player.id, if(sprinting) EntityActionC2SP.EntityActions.START_SPRINTING else EntityActionC2SP.EntityActions.STOP_SPRINTING))
        this.sprinting = sprinting
    }

    private fun sendInput(keys: PlayerMovementInput) {
        val flags = VehicleInputC2SP.flagsOf(keys)
        if (flags == inputFlags) {
            return
        }
        inputFlags = flags
        session.connection.send(VehicleInputC2SP(flags))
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
            this.position = position
        }
        if (sendRotation) {
            this.rotation = rotation
        }
        this.onGround = onGround
        this.horizontalCollision = horizontalCollision
    }

    /** Whether the position is kept from the server; teleports are still confirmed. */
    @Suppress("USELESS_CAST")
    private val silent get() = (session.profiles as SelectedProfiles?)?.rendering?.movement?.packetSending == false

    /** An answer to a teleport still waits, see [org.libreblock.protocol.network.session.play.tick.TeleportAnswers]. */
    private val answering get() = session.connection.teleports.holding

    private fun sendAll() {
        sendSprinting(player.isSprinting)

        if (session.camera.entity == session.player) {
            if (!silent && !answering) sendMovement(player.physics.position, player.physics.rotation, player.physics.onGround, player.physics.horizontalCollision)
            @Suppress("USELESS_CAST")
            (session.profiles as SelectedProfiles?)?.controls?.let { physics.autoJump = it.autoJump }
        }
    }

    private fun sendVehicle(vehicle: Entity) {
        if (silent || answering) return sendSprinting(player.isSprinting)
        session.connection.send(RotationC2SP(player.physics.rotation, player.physics.onGround, player.physics.horizontalCollision))
        if (vehicle == player || !vehicle.isLocallyAuthoritative) {
            return
        }
        session.connection.send(MoveVehicleC2SP(vehicle.currentPosition, vehicle.currentRotation, vehicle.physics.onGround))
        sendSprinting(player.isSprinting)
    }

    fun sendPositionRotation() {
        session.connection.send(PositionRotationC2SP(physics.position, physics.eyeY, physics.rotation, physics.onGround, physics.horizontalCollision))
    }

    /** [keys] are the pressed ones, with the jump of an automatic one in the tick that makes it. */
    fun tick(keys: PlayerMovementInput) {
        val vehicle = player.attachment.getRootVehicle()
        if (vehicle == null && ViaTranslation.sprintsBeforeSneaking(session.connection)) sendSprinting(player.isSprinting)
        sendInput(keys)
        if (vehicle != null) {
            sendVehicle(vehicle)
        } else {
            sendAll()
        }
    }

    companion object {
        const val MIN_MOVEMENT_SQUARED = 2.0E-4 * 2.0E-4
        const val MAX_POSITION_PACKET_INTERVAL = 20
    }
}
