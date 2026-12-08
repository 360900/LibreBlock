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
package org.libreblock.protocol.packets.s2c.play.entity.spawn

import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.KUtil.startInit
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityMobSpawnS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId = buffer.readVarInt()
    val entityUUID = if (buffer.versionId >= ProtocolVersions.V_15W31A) buffer.readUUID() else null
    val entity: Entity

    init {
        val typeId = if (buffer.versionId < ProtocolVersions.V_16W32A) buffer.readUnsignedByte() else buffer.readVarInt()
        val position = buffer.readVec3d()
        val rotation = buffer.readEntityRotation()
        val headYaw = buffer.readAngle()
        val velocity = buffer.readVelocity()

        val rawData = if (buffer.versionId < ProtocolVersions.V_19W34A) buffer.readEntityData() else null
        val entityType = buffer.session.registries.entityType[typeId]
        val data = EntityData(buffer.session, rawData)

        entity = entityType.build(buffer.session, position, rotation, data, entityUUID, buffer.versionId)!!
        entity.startInit()
        entity.setHeadRotation(headYaw)
        entity.physics.velocity.put(velocity)

        if (rawData != null) {
            entity.data.merge(rawData)
        }
    }

    override fun handle(session: PlaySession) {
        session.world.entities.add(entityId, entityUUID, entity)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Mob spawn (entityId=$entityId, entityUUID=$entityUUID, entity=$entity)" }
    }
}
