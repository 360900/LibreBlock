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

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.protocol.network.network.client.netty.exceptions.ciritical.InvalidPacketDataError
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityEquipmentS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readEntityId()
    val equipment: List<Pair<EquipmentSlots, ItemStack?>>

    init {
        val equipment: MutableList<Pair<EquipmentSlots, ItemStack?>> = mutableListOf()
        while (true) {
            val slotId = buffer.readByte().toInt()
            val slot = EquipmentSlots.VALUES.getOrNull(slotId and 0x7F) ?: throw InvalidPacketDataError("Unknown equipment slot ${slotId and 0x7F}")
            equipment += slot to buffer.readItemStack()
            if (slotId >= 0) {
                break
            }
        }
        this.equipment = equipment
    }

    /** inventory/player-slots rule 13: the local player's equipment is its backing inventory. */
    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId]?.nullCast<LivingEntity>() ?: return
        for ((slot, stack) in equipment) {
            if (entity is LocalPlayerEntity) entity.items.inventory[slot] = stack else entity.equipment[slot] = stack
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Entity equipment (entityId=$entityId, equipment=$equipment)" }
    }
}
