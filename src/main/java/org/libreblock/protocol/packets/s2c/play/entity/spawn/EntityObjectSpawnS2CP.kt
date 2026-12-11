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

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.world.audio.BeeSound
import org.libreblock.data.world.audio.MinecartRollingSound
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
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
    var entityUUID: UUID? = null
        private set
    val entity: Entity?
    val velocity: Vec3d

    init {
        entityUUID = buffer.readUUID()
        val type: Int = buffer.readVarInt()
        val position = buffer.readVec3d()
        velocity = buffer.readLpVec3()
        val pitch = buffer.readAngle() // yaw/pitch is swapped
        val yaw = buffer.readAngle()
        val rotation = EntityRotation(yaw, pitch)
        val headYaw = buffer.readAngle()
        val data = buffer.readVarInt()

        val entityType = buffer.session.registries.entityType.let { it.getOrNull(type) ?: it[BuiltinRegistries["entity_type"].default!!] } // direct value lookup
        entity = entityType?.build(buffer.session, position, rotation, null, entityUUID)?.also {
            it.startInit()
            it.setObjectData(data)
            it.spawnVelocity(velocity)
            it.onSpawn(headYaw)
        }
    }

    /** entity/interpolation-tracking 10. */
    override fun handle(session: PlaySession) {
        check(entityId != 0) { "Entity with id 0" }
        val entities = session.world.entities
        if (entities.formerVehicle == entityId) entities.formerVehicle = null
        val entity = entity
        if (entity == null) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Can not spawn entity $entityId ($entityUUID)" }
            return
        }
        if (!entity.canSpawn()) return
        session.world.entities.add(entityId, entityUUID, entity)
        if (entity is RemotePlayerEntity) entityUUID?.let { session.social.seen[it] = entity.additional.name }
        val audio = session.world.audio ?: return
        when (entity) {
            is AbstractMinecart -> audio.play(MinecartRollingSound(entity))
            is Bee -> audio.queueTicking(BeeSound(entity, entity.isAngry(session.world.time.age)))
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity object spawn (entityId=$entityId, entityUUID=$entityUUID, entity=$entity, velocity=$velocity)" }
    }
}
