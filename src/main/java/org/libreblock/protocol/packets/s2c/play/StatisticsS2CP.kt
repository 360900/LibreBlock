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

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.registries.statistics.Statistic
import org.libreblock.data.registries.statistics.StatisticUnits
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readValue
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readValueId
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class StatisticsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val statistics: Map<Statistic, Map<Any, Int>>

    init {
        val statistics: MutableMap<Statistic, MutableMap<Any, Int>> = mutableMapOf()

        val registries = buffer.session.registries
        val count = buffer.readVarInt()
        check(count >= 0) { "Negative statistic count: $count" }
        for (i in 0 until count) {
            val type = buffer.readValue(registries.statistic)
            val key: Any = when (type.unit) {
                StatisticUnits.BLOCK -> buffer.readValue(registries.block, registries.block[default("block")])
                StatisticUnits.ITEM -> buffer.readValue(registries.item, registries.item[default("item")])
                StatisticUnits.ENTITY_TYPE -> buffer.readValue(registries.entityType, registries.entityType[default("entity_type")])
                StatisticUnits.CUSTOM -> buffer.readValueId(registries.customStatistic)
            }
            val value = buffer.readVarInt()
            statistics.getOrPut(type) { mutableMapOf() }[key] = value
        }

        this.statistics = statistics
    }

    private fun default(registry: String) = BuiltinRegistries[registry].default!!

    override fun handle(session: PlaySession) {
        val statistics = session.player.statistics ?: throw IllegalStateException("Statistics before login")
        statistics.update(this.statistics)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Statistics (statistics=$statistics)" }
    }
}
