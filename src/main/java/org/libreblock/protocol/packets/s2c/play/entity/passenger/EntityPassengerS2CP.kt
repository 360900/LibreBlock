/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.entity.passenger

import org.libreblock.data.container.creative.CreativeTooltip
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Cushion
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityPassengerS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val vehicle: Int = buffer.readVarInt()
    val passengers: IntArray = buffer.readVarIntArray()

    /** entity/interpolation-tracking 19. */
    override fun handle(session: PlaySession) {
        val entities = session.world.entities
        val vehicle = entities[vehicle]
        if (vehicle == null) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Received passengers for unknown entity" }
            return
        }
        session.player.reseat { seat(session, vehicle) }
    }

    private fun seat(session: PlaySession, vehicle: Entity) {
        val entities = session.world.entities
        val player = session.player
        val riding = player.isPassengerOf(vehicle)
        vehicle.attachment.eject()
        for (id in passengers) {
            val passenger = entities[id] ?: continue
            val mounted = passenger.attachment.mount(vehicle)
            if (passenger !== player) continue
            entities.formerVehicle = null
            if (mounted) player.sounds.startRiding(vehicle)
            if (!riding) board(session, player, vehicle)
        }
    }

    private fun board(session: PlaySession, player: LocalPlayerEntity, vehicle: Entity) {
        if (vehicle is Boat) {
            val physics = player.physics
            val yaw = vehicle.physics.rotation.yaw
            physics.forceSetRotation(EntityRotation(yaw, physics.rotation.pitch))
            physics.setOld(physics.oldPosition, EntityRotation(yaw, physics.oldRotation.pitch))
            physics.forceSetHeadYaw(yaw)
        }
        val key = KeyDisplayNames.of(session, BindingsManager.SNEAK)
        session.chat.overlay(CreativeTooltip.translate(session, if (vehicle is Cushion) "mount.sit" else "mount.onboard", key), true, now = true)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity passenger (vehicle=$vehicle, passengers=${passengers.contentToString()})" }
    }
}
