/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.world

import org.libreblock.data.Trade
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.MerchantMenu
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readTradeItem
import org.libreblock.protocol.via.ItemTranslation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class VillagerTradesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val containerId: Int = buffer.readVarInt()
    val trades: List<Trade> = buffer.readArray {
        val input1 = buffer.readTradeItem()
        val output = buffer.readItemStack()?.let { ItemTranslation.offered(it, buffer.session) }
        val input2: ItemStack? = buffer.readOptional { buffer.readTradeItem() }
        val enabled = !buffer.readBoolean()
        val usages = buffer.readInt()
        val maxUsages = buffer.readInt()
        val xp = buffer.readInt()
        val specialPrice = buffer.readInt()
        val priceMultiplier = buffer.readFloat()
        val demand = buffer.readInt()

        Trade(input1, output, input2, enabled, usages, maxUsages, xp, specialPrice, priceMultiplier, demand)
    }.toList()
    val level = buffer.readVarInt()
    val experience = buffer.readVarInt()
    val regularVillager = buffer.readBoolean()
    var canRestock = buffer.readBoolean()
        private set

    override fun handle(session: PlaySession) {
        val menu = session.player.items.containers[containerId] as? MerchantMenu ?: return
        menu.update(trades, level, experience, regularVillager, canRestock)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Villager trades (containerId=$containerId, trades=$trades, level=$level, experience=$experience, regularVillager=$regularVillager, canRestock=$canRestock)" }
    }
}
