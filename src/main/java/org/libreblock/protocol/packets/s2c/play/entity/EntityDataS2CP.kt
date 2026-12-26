/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.EntityDataEntry
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

class EntityDataS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId = buffer.readEntityId()
    val entries: List<EntityDataEntry> = buffer.readEntityDataEntries()
    val data: Int2ObjectOpenHashMap<Any?> = Int2ObjectOpenHashMap<Any?>().apply {
        for (entry in this@EntityDataS2CP.entries) put(entry.index, entry.value)
    }

    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId] ?: return
        val serializers = EntityDataLayout.serializers(entity.type.identifier)
        for (entry in entries) {
            if (serializers != null) {
                require(entry.index >= 0 && entry.index < serializers.size) { "Entity data index ${entry.index} out of range for ${entity.type}" }
                require(entry.serializer == serializers[entry.index]) { "Entity data serializer ${entry.serializer} does not match index ${entry.index} of ${entity.type}" }
            }
            if (entity is LocalPlayerEntity) entity.applyEntityData(entry.index, entry.value) else entity.data[entry.index] = entry.value
        }
        if (entity is LocalPlayerEntity) return
        // the other fields that change the size of a living entity are observed by its class
        val poseIndex = session.registries.getEntityDataIndex(Entity.POSE_DATA)
        if (entity !is LivingEntity || poseIndex == null || entries.any { it.index == poseIndex }) entity.refreshDimensions()
    }


    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity data (entityId=$entityId, data=$data)" }
    }
}
