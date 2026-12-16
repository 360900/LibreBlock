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

import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.modding.event.events.CollectItemAnimationEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityCollectS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val itemEntityId: Int = buffer.readEntityId()
    var collectorEntityId: Int = buffer.readVarInt()
    var count = buffer.readVarInt()

    /** other/gaps-7 Part 4. */
    override fun handle(session: PlaySession) {
        val collector = session.world.entities[collectorEntityId]
        check(collector == null || collector is LivingEntity) { "Item collector $collectorEntityId is not living" } // entity/interpolation-tracking, edge case 1
        val entity = session.world.entities[itemEntityId] ?: return
        if (!entity.isSilent && collector?.isSilent != true) {
            val orb = entity is ExperienceOrb
            val pitch = pitch(orb, session.random.nextFloat(), session.random.nextFloat())
            val seed = session.world.random.nextLong()
            session.world.audio?.playLevel(if (orb) ORB_PICKUP else ITEM_PICKUP, entity.physics.position, SoundCategories.PLAYER, if (orb) 0.1f else 0.2f, pitch, seed = seed)
        }
        if (collector != null) session.events.fire(CollectItemAnimationEvent(session, (entity as? ItemEntity)?.copy() ?: entity, collector, count, entity))
        when (entity) {
            is ItemEntity -> {
                val stack = entity.stack
                val remaining = if (stack == null || stack.count <= 0) 0 else stack.count - count
                if (remaining <= 0) session.world.entities.remove(entity) else entity.data[ItemEntity.ITEM_DATA] = stack!!.with(count = remaining)
            }
            is ExperienceOrb -> Unit
            else -> session.world.entities.remove(entity)
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity collect animation (itemEntityId=$itemEntityId, collectorEntityId=$collectorEntityId, count=$count)" }
    }

    companion object {
        private val ITEM_PICKUP = minecraft("entity.item.pickup")
        private val ORB_PICKUP = minecraft("entity.experience_orb.pickup")

        /** Statement 24, in single precision before the engine's clamp. */
        fun pitch(orb: Boolean, u1: Float, u2: Float) = if (orb) (u1 - u2) * 0.35f + 0.9f else (u1 - u2) * 1.4f + 2.0f
    }
}
