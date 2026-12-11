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

import org.libreblock.data.entities.damage.DamageSource
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.event.events.damage.DamageListener
import org.libreblock.data.entities.event.events.damage.GenericDamageEvent
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityDamageS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readVarInt()
    val type: DamageType = buffer.readRegistryItem(buffer.session.registries.damageType)
    val source: Int = buffer.readVarInt() - 1
    val direct: Int = buffer.readVarInt() - 1
    val position = buffer.readOptional { buffer.readVec3d() }


    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId] ?: return
        if (entity is LivingEntity) {
            val causing = if (source >= 0) session.world.entities[source] else null
            val directEntity = if (direct >= 0) session.world.entities[direct] else null
            entity.onDamageEvent(DamageSource(type, causing, directEntity, position))
        }
        if (entity !is DamageListener) return
        entity.onDamage(GenericDamageEvent) // TODO
    }


    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity damage (entityId=$entityId, type=$type, source=$source, direct=$direct, position=$position)" }
    }
}
