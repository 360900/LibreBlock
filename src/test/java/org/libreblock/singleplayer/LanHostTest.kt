/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.client.server.LANServerListener
import org.libreblock.singleplayer.server.ServerConfig
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** Test vectors of spec ui/lan-host statements 27, 37 to 39 and 57, and the server properties of a hosted world (protocol/server-management statement 70). */
class LanHostTest {

    @Test
    fun `broadcast payload`() {
        val payload = LanHost.payload(LanHost.motd("Alex", "New World"), 51234)
        assertEquals("[MOTD]Alex - New World[/MOTD][AD]51234[/AD]", String(payload, Charsets.UTF_8))
        assertEquals(43, payload.size)
        assertEquals(37, LanHost.payload(LanHost.motd("Bo", "Café"), 25565).size)
        assertEquals("New World", LanHost.motd(null, "New World"))
        val text = String(payload, Charsets.UTF_8)
        assertEquals("Alex - New World", LANServerListener.parseMotd(text))
        assertEquals("51234", LANServerListener.parseAddress(text))
    }

    @Test
    fun `free port and availability`() {
        assertEquals(25564, LanHost.freePort { throw IOException("refused") })
        assertTrue(LanHost.freePort() in 1..65535)
        ServerSocket(0).use { assertFalse(LanHost.available(it.localPort)) }
        assertFalse(LanHost.available(-1))
        assertFalse(LanHost.available(65536))
    }

    private class Recording(private val fail: Int = Int.MAX_VALUE) : DatagramSocket() {
        val times = CopyOnWriteArrayList<Long>()
        val packets = CopyOnWriteArrayList<DatagramPacket>()

        override fun send(packet: DatagramPacket) {
            if (times.size >= fail) throw IOException("unreachable")
            times += System.nanoTime() / 1_000_000
            packets += packet
        }
    }

    @Test
    fun `broadcast times`() {
        val socket = Recording()
        val start = System.nanoTime() / 1_000_000
        val broadcast = LanHost.Broadcast("Alex - New World", 51234, socket).start()
        while (socket.times.size < 3) Thread.sleep(10)
        broadcast.stop()
        val offsets = socket.times.take(3).map { it - start }
        assertTrue(offsets[0] < 200, "$offsets")
        assertTrue(offsets[1] in 1500..1800, "$offsets")
        assertTrue(offsets[2] in 3000..3400, "$offsets")
        val packet = socket.packets.first()
        assertEquals("224.0.2.60", packet.address.hostAddress)
        assertEquals(4445, packet.port)
        Thread.sleep(100)
        assertFalse(broadcast.alive)
    }

    @Test
    fun `stop does not wait for the interval and a send error ends the broadcast`() {
        val socket = Recording()
        val broadcast = LanHost.Broadcast("World", 25565, socket).start()
        while (socket.times.isEmpty()) Thread.sleep(5)
        val stopped = System.nanoTime()
        broadcast.stop()
        while (broadcast.alive) Thread.sleep(5)
        assertTrue(System.nanoTime() - stopped < 1_000_000_000L)

        val failing = Recording(fail = 1)
        val ended = LanHost.Broadcast("World", 25565, failing).start()
        Thread.sleep(1700)
        assertFalse(ended.alive)
        assertEquals(1, failing.times.size)
    }

    @Test
    fun `a published world listens on every interface, an unpublished one on the loopback address`() {
        assertEquals("", LanHost.bindAddress(true))
        assertEquals("127.0.0.1", LanHost.bindAddress(false))
    }

    @Test
    fun `server properties of a hosted world`() {
        val id = UUID.fromString("4566e69f-c907-48ee-8d71-d7ba5aa00d20")
        val local = ServerConfig(port = 25600, managementPort = 25601, player = "Player").properties()
        assertEquals("127.0.0.1", local["server-ip"])
        assertEquals("false", local["online-mode"])
        assertEquals("8", local["max-players"])
        assertNull(local["force-gamemode"])
        assertEquals("100", local["entity-broadcast-range-percentage"])
        assertEquals("false", local["sync-chunk-writes"])
        assertEquals("true", local["use-native-transport"])
        assertEquals("false", local["broadcast-console-to-ops"])
        val options = ServerConfig(port = 25600, managementPort = 25601, player = "Player", syncWrites = true, nativeTransport = false).properties()
        assertEquals("true", options["sync-chunk-writes"])
        assertEquals("false", options["use-native-transport"])
        val published = ServerConfig(port = 51234, managementPort = 25601, player = "Player", host = LanHost.bindAddress(true), onlineMode = true, playerId = id, entityRange = ServerConfig.entityRange(0.75)).properties()
        assertEquals("", published["server-ip"])
        assertEquals("51234", published["server-port"])
        assertEquals("true", published["online-mode"])
        assertEquals("127.0.0.1", published["management-server-host"])
        assertEquals("75", published["entity-broadcast-range-percentage"])
        assertEquals(60, 75 * 80 / 100)
        assertEquals(125, ServerConfig.entityRange(1.25))
        assertEquals(12, 125 * 10 / 100)
        assertEquals(50, ServerConfig.entityRange(0.5))
        assertEquals(0, 50 * 1 / 100)
        assertEquals(99, ServerConfig.entityRange(0.999))
    }
}
