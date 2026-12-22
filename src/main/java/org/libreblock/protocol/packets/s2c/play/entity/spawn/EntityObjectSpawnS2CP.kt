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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.world.audio.BeeSound
import org.libreblock.data.world.audio.MinecartRollingSound
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.KUtil.startInit
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class EntityObjectSpawnS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readVarInt()
    val entityUUID: UUID = buffer.readUUID()
    private val typeId = buffer.readVarInt()
    private val position = buffer.readVec3d()
    val velocity: Vec3d = buffer.readLpVec3()
    private val pitch = buffer.readAngle()
    private val yaw = buffer.readAngle()
    private val headYaw = buffer.readAngle()
    private val data = buffer.readVarInt()

    override fun handle(session: PlaySession) {
        check(entityId != 0) { "Entity with id 0" }
        val entities = session.world.entities
        if (entities.formerVehicle == entityId) entities.formerVehicle = null

        val types = session.registries.entityType
        val type = types.getOrNull(typeId) ?: types[BuiltinRegistries["entity_type"].default!!]
        val entity = type?.build(session, position, EntityRotation(yaw, pitch), null, entityUUID)
        if (entity == null) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Can not spawn entity $entityId ($entityUUID)" }
            return
        }
        entity.startInit()
        entity.setObjectData(data)
        entity.spawnVelocity(velocity)
        entity.onSpawn(headYaw)
        if (!entity.canSpawn()) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.ERROR) { "Discarding $entity $entityId ($entityUUID): invalid owner $data" }
            return
        }
        entities.add(entityId, entityUUID, entity)
        if (entity is RemotePlayerEntity) session.social.seen[entityUUID] = entity.additional.name
        val audio = session.world.audio ?: return
        when (entity) {
            is AbstractMinecart -> audio.play(MinecartRollingSound(entity))
            is Bee -> audio.queueTicking(BeeSound(entity, entity.isAngry(session.world.time.age)))
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity object spawn (entityId=$entityId, entityUUID=$entityUUID, typeId=$typeId, velocity=$velocity)" }
    }
}
