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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.registries.statistics.Statistic
import org.libreblock.data.registries.statistics.StatisticUnits
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolDefinition.FLATTENING_VERSION
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class StatisticsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val statistics: Map<Statistic, Map<Any, Int>>

    init {
        val statistics: MutableMap<Statistic, MutableMap<Any, Int>> = mutableMapOf()

        for (i in 0 until buffer.readVarInt()) {
            if (buffer.versionId < FLATTENING_VERSION) { // ToDo: See https://wiki.vg/index.php?title=Protocol&oldid=14204
                val name = buffer.readResourceLocation()
                val value = buffer.readVarInt()
            } else {
                val type = buffer.readRegistryItem(buffer.session.registries.statistic)
                val keyId = buffer.readVarInt()
                val key: Any = when (type.unit) {
                    StatisticUnits.BLOCK -> buffer.session.registries.block[keyId]
                    StatisticUnits.ITEM -> buffer.session.registries.item[keyId]
                    StatisticUnits.ENTITY_TYPE -> buffer.session.registries.entityType[keyId]
                    StatisticUnits.CUSTOM -> keyId
                }
                val value = buffer.readVarInt()
                statistics.getOrPut(type) { mutableMapOf() }[key] = value
            }
        }

        this.statistics = statistics
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Statistics (statistics=$statistics)" }
    }
}
