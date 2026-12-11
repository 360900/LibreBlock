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
package org.libreblock.protocol.packets.s2c.play.entity

import org.libreblock.data.entities.EntityAnimations
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.types.TrackingEmitter
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityAnimationS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readVarInt()
    val actionId: Int = buffer.readUnsignedByte()
    val animation: EntityAnimations? = when (actionId) {
        0 -> EntityAnimations.LEAVE_BED
        1 -> EntityAnimations.CRITICAL_HIT
        2 -> EntityAnimations.ENCHANTED_HIT
        else -> null
    }


    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity animation (entityId=$entityId, animation=$animation)" }
    }

    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId] ?: return
        val animation = animation ?: return
        when (animation) {
            EntityAnimations.LEAVE_BED -> (entity as? PlayerEntity ?: throw PacketHandleException(ClassCastException("Animate action 0 requires a player entity, got ${entity.type.identifier}"))).stopSleepingWithoutWakeUpdate()
            EntityAnimations.CRITICAL_HIT -> session.world.particle?.add(TrackingEmitter(session, entity, CRIT))
            EntityAnimations.ENCHANTED_HIT -> session.world.particle?.add(TrackingEmitter(session, entity, ENCHANTED_HIT))
            else -> Unit
        }
        entity.handleAnimation(animation)
    }

    private companion object {
        val CRIT = minecraft("crit")
        val ENCHANTED_HIT = minecraft("enchanted_hit")
    }
}
