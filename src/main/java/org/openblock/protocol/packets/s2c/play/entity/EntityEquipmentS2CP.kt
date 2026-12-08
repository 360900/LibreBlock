/*
 * OpenBlock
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
package org.openblock.protocol.packets.s2c.play.entity

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.openblock.data.container.equipment.EquipmentSlots
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.entities.entities.LivingEntity
import org.openblock.protocol.network.session.play.PlaySession
import org.openblock.protocol.packets.s2c.PlayS2CPacket
import org.openblock.protocol.protocol.ProtocolVersions
import org.openblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.openblock.util.logging.Log
import org.openblock.util.logging.LogLevels
import org.openblock.util.logging.LogMessageType

class EntityEquipmentS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readEntityId()
    val equipment: Map<EquipmentSlots, ItemStack?>

    init {
        val equipment: MutableMap<EquipmentSlots, ItemStack?> = mutableMapOf()
        if (buffer.versionId < ProtocolVersions.V_1_16_PRE7) {
            val slotId = if (buffer.versionId < ProtocolVersions.V_15W31A) {
                buffer.readUnsignedShort()
            } else {
                buffer.readVarInt()
            }
            buffer.readItemStack()?.let {
                equipment[buffer.session.registries.equipmentSlot[slotId]!!] = it
            }
        } else {
            while (true) {
                val slotId = buffer.readByte().toInt()
                equipment[buffer.session.registries.equipmentSlot[slotId and 0x7F]!!] = buffer.readItemStack()
                if (slotId >= 0) {
                    break
                }
            }
        }
        this.equipment = equipment
    }

    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId]?.nullCast<LivingEntity>() ?: return

        for ((slot, stack) in equipment) {
            if (stack == null) {
                entity.equipment -= slot
            } else {
                entity.equipment[slot] = stack
            }
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Entity equipment (entityId=$entityId, equipment=$equipment)" }
    }
}
