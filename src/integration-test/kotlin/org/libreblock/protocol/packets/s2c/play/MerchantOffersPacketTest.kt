/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.world.VillagerTradesS2CP
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** merchant_offers: the two costs are trade items (item id, count, exact components), the result is a slot. */
@Test(groups = ["protocol"])
class MerchantOffersPacketTest {
    private val session: PlaySession by lazy {
        createSession().also { session -> ItemComponentCodecs.COMPONENT_IDS.forEach { (name, id) -> session.registries.dataComponentType.addItem(ResourceLocation.of(name), id) } }
    }

    private fun varInt(value: Int) = PlayOutByteBuffer(session).apply { writeVarInt(value) }.toArray().joinToString(" ") { "%02x".format(it) }
    private fun item(name: String) = varInt(session.registries.item.getId(session.registries.item[ResourceLocation.of(name)]!!))
    private fun type(name: String) = varInt(session.registries.dataComponentType.getId(ResourceLocation.of(name)))

    fun `one cost without components`() {
        val offer = "${item("minecraft:paper")} 04 00  01 ${item("minecraft:emerald")} 00 00  00  00  00000000 0000000c 0000000a 00000000 3d4ccccd 00000000"
        val packet = read(session, "03 01 $offer 02 00 01 01", ::VillagerTradesS2CP)
        val trade = packet.trades.single()
        assertEquals(trade.input1!!.item.identifier.toString(), "minecraft:paper")
        assertEquals(trade.input1!!.count, 4)
        assertEquals(trade.output!!.item.identifier.toString(), "minecraft:emerald")
        assertNull(trade.input2)
        assertEquals(trade.maxUsages, 12)
        assertEquals(trade.xp, 10)
        assertEquals(trade.priceMultiplier, 0.05f)
        assertEquals(packet.level, 2)
        assertEquals(packet.canRestock, true)
    }

    fun `second cost with exact components`() {
        val offer = "${item("minecraft:emerald")} 0b 00  01 ${item("minecraft:book")} 00 00  01 ${item("minecraft:book")} 01 01 ${type("minecraft:repair_cost")} 05  01  00000003 0000000c 00000005 fffffffe 3e4ccccd 00000002"
        val trade = read(session, "03 01 $offer 01 00 01 00", ::VillagerTradesS2CP).trades.single()
        assertEquals(trade.input1!!.count, 11)
        assertEquals(trade.input2!!.item.identifier.toString(), "minecraft:book")
        assertEquals(trade.input2!!.components[ResourceLocation.of("minecraft:repair_cost")], 5)
        assertEquals(trade.isEnabled, false)
        assertEquals(trade.usages, 3)
        assertEquals(trade.specialPrice, -2)
        assertEquals(trade.demand, 2)
    }
}
