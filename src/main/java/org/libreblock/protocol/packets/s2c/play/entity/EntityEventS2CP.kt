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

import org.libreblock.data.world.audio.SnifferDiggingSound
import org.libreblock.data.world.audio.GuardianAttackSound
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.monster.Guardian
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.event.EntityEvent
import org.libreblock.data.entities.event.EntityEvents
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityEventS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    private val entityId: Int = buffer.readInt()
    private val eventId: Int = buffer.readUnsignedByte()

    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId] ?: return
        if (entity === session.player) {
            when (eventId) {
                9 -> session.camera.interactions.use.complete()
                in 24..28 -> {
                    session.player.permissionLevel = eventId - 24
                    return
                }
            }
        }
        if (eventId == 2 && entity is LivingEntity) session.camera.interactions.use.kineticHit(entity)
        when (eventId) {
            21 -> return session.world.audio?.play(GuardianAttackSound(entity as? Guardian ?: throw IllegalArgumentException("Entity event 21 for $entity"))) ?: Unit
            REDUCED_DEBUG_INFO, FULL_DEBUG_INFO -> if (entity is LocalPlayerEntity) {
                entity.reducedDebugInfo = eventId == REDUCED_DEBUG_INFO
                return
            }
            63 -> return session.world.audio?.play(SnifferDiggingSound(entity as? Sniffer ?: throw IllegalArgumentException("Entity event 63 for $entity"))) ?: Unit
        }
        val event = EntityEvents.get(session.version, entity, eventId)
        if (event == null) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Unknown entity event (entity=${entity.type.identifier}, id=$eventId)" }
            return
        }
        event.unsafeCast<EntityEvent<Entity>>().handle(entity)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity event (entityId=$entityId, event=$eventId)" }
    }

    private companion object {
        const val REDUCED_DEBUG_INFO = 22
        const val FULL_DEBUG_INFO = 23
    }
}
