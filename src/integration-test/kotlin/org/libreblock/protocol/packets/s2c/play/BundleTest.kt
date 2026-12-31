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

import org.libreblock.protocol.network.network.client.netty.packet.receiver.PlayPacketBundles
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class BundleTest {
    private val delimiter = PacketType(PlayPacketBundles.DELIMITER, null, null)
    private val packetType = PacketType("chunk_batch_start", null, null)
    private val startConfiguration = PacketType(PlayPacketBundles.START_CONFIGURATION, null, null)
    private val packet = object : PlayS2CPacket {
        override fun log(reducedLog: Boolean) = Unit
    }

    fun `bundle delimits packets`() {
        var applied = 0
        var closed = 0
        val bundles = PlayPacketBundles(apply = { applied += it.size }, close = { closed++ })
        bundles.receive(delimiter, packet)
        repeat(4096) { bundles.receive(packetType, packet) }
        assertEquals(applied, 0)
        bundles.receive(delimiter, packet)
        assertEquals(applied, 4096)
        assertEquals(closed, 0)
    }

    fun `bundle limit`() {
        var applied = 0
        val closed = ArrayList<String>()
        val bundles = PlayPacketBundles(apply = { applied += it.size }, close = { closed += it.message })
        bundles.receive(delimiter, packet)
        repeat(4097) { bundles.receive(packetType, packet) }
        assertEquals(applied, 0)
        assertEquals(closed, listOf("java.lang.IllegalStateException: Too many packets in a bundle"))
    }

    fun `start configuration in bundle`() {
        var applied = 0
        val closed = ArrayList<String>()
        val bundles = PlayPacketBundles(apply = { applied += it.size }, close = { closed += it.message })
        bundles.receive(delimiter, packet)
        bundles.receive(startConfiguration, packet)
        assertEquals(applied, 0)
        assertEquals(closed, listOf("Terminal message received in bundle"))
    }

    fun `empty bundle`() {
        var applied = 0
        val bundles = PlayPacketBundles(apply = { applied += it.size }, close = {})
        bundles.receive(delimiter, packet)
        bundles.receive(delimiter, packet)
        assertEquals(applied, 0)
    }
}
