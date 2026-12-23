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

package org.libreblock.client.server

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.packets.s2c.status.StatusS2CP
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.status.ServerStatus
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.util.Base64
import javax.imageio.ImageIO

class ServerStatusTest {

    private fun png(width: Int, height: Int, depth: Int = 8, color: Int = 6): ByteArray {
        val buffer = ByteBuffer.allocate(33)
        buffer.put(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        buffer.putInt(13).putInt(0x49484452).putInt(width).putInt(height).put(depth.toByte()).put(color.toByte())
        return buffer.array()
    }

    @Test
    fun `player sample tooltip`() {
        val sample = listOf(ServerPinger.ANONYMOUS_ID to "Anonymous Player", "11111111-1111-1111-1111-111111111111" to "Mia")
        val lines = ServerPinger.playerList(5, sample)
        assertEquals(3, lines.size)
        assertEquals(ServerPinger.translate("multiplayer.status.anonymous_player").message, lines[0].message)
        assertEquals("Mia", lines[1].message)
        assertEquals(ServerPinger.translate("multiplayer.status.and_more", 3).message, lines[2].message)
    }

    @Test
    fun `legacy codes in the sample and version label apply`() {
        val line = ServerPinger.playerList(1, listOf("11111111-1111-1111-1111-111111111111" to "§aMi§la")).single()
        assertEquals("Mia", line.message)
        assertEquals(ChatColors.GREEN, line.getTextAt(0).color)
        assertTrue(FormattingCodes.BOLD in line.getTextAt(3).formatting)

        val server = ServerData("A", "a")
        ServerPinger.apply(server, ServerStatus(mapOf("version" to mapOf("name" to "§bProxy", "protocol" to 777))))
        assertEquals("Proxy", server.version.message)
        assertEquals(ChatColors.AQUA, server.version.getTextAt(0).color)
        ServerPinger.applyLegacy(server, LegacyPing.Status("§b1.6.4", "Hello", 3, 20))
        assertEquals("1.6.4", server.version.message)
    }

    @Test
    fun `an invalid player head empties the description`() {
        fun motd(player: Any) = ServerStatus(mapOf("description" to mapOf("text" to "Hi ", "extra" to listOf(mapOf("object" to "player", "player" to player))))).motd.message
        assertEquals("Hi [Mia head]", motd("Mia"))
        assertEquals("", motd("not a name"))
        assertEquals("", motd(5))
    }

    @Test
    fun `an unregistered id in a hover event empties the description`() {
        fun motd(id: String) = ServerStatus(mapOf("description" to mapOf("text" to "Hi", "hover_event" to mapOf("action" to "show_item", "id" to id)))).motd.message
        assertEquals("Hi", motd("minecraft:stone"))
        assertEquals("", motd("minecraft:nope"))
    }

    @Test
    fun `a reply without an icon keeps the stored one`() {
        val icon = byteArrayOf(1, 2, 3)
        val server = ServerData("A", "a").apply { this.icon = icon }
        ServerPinger.applyLegacy(server, LegacyPing.Status("1.6.4", "Hello", 3, 20))
        assertSame(icon, server.icon)
        assertFalse(ServerPinger.apply(server, ServerStatus(mapOf("description" to "Hi"))))
        assertSame(icon, server.icon)
    }

    @Test
    fun `a player head is replaced by its fallback in the head's style`() {
        val head = mapOf("object" to "player", "player" to "Mia", "color" to "red", "fallback" to mapOf("text" to "A", "bold" to true, "color" to "blue"), "extra" to listOf("B"))
        val motd = ServerStatus(mapOf("description" to head)).motd
        assertEquals("AB", motd.message)
        for (index in 0..1) {
            val text = motd.getTextAt(index)
            assertEquals(ChatColors.RED, text.color)
            assertTrue(FormattingCodes.BOLD in text.formatting)
        }
    }

    @Test
    fun `children of the fallback come before those of the head, and nested heads resolve`() {
        val inner = mapOf("object" to "player", "player" to "Kai", "italic" to true)
        val fallback = mapOf("text" to "A", "extra" to listOf(inner))
        assertEquals(
            mapOf("text" to "A", "color" to "red", "extra" to listOf(mapOf("text" to "[Kai head]", "italic" to true), "B", mapOf("text" to "[Kai head]", "italic" to true))),
            ServerStatus.sanitize(mapOf("object" to "player", "player" to "Mia", "color" to "red", "hat" to false, "fallback" to fallback, "extra" to listOf("B", inner))),
        )
        assertEquals("[Kai head]", ServerStatus.sanitize(mapOf("object" to "player", "player" to "Mia", "fallback" to mapOf("object" to "player", "player" to "Kai"))))
    }

    @Test
    fun `empty sample has no and more line`() {
        assertTrue(ServerPinger.playerList(5, emptyList()).isEmpty())
    }

    @Test
    fun `players and sample are parsed`() {
        val status = ServerStatus(mapOf("players" to mapOf("max" to 20, "online" to 5, "sample" to listOf(mapOf("id" to ServerPinger.ANONYMOUS_ID, "name" to "Anonymous Player")))))
        assertEquals(5, status.usedSlots)
        assertEquals(20, status.slots)
        assertEquals(listOf(ServerPinger.ANONYMOUS_ID to "Anonymous Player"), status.sample)
    }

    @Test
    fun `an invalid sample id empties the sample`() {
        fun sample(id: String) = ServerStatus(mapOf("players" to mapOf("max" to 20, "online" to 5, "sample" to listOf(mapOf("id" to "11111111-1111-1111-1111-111111111111", "name" to "Mia"), mapOf("id" to id, "name" to "Kai")))))
        assertEquals(2, sample("22222222-2222-2222-2222-222222222222").sample.size)
        for (id in listOf("", "Kai", "22222222222222222222222222222222")) {
            val status = sample(id)
            assertEquals(emptyList<Pair<String, String>>(), status.sample)
            assertEquals(5, status.usedSlots)
        }
    }

    @Test
    fun `absent version reads as old with protocol zero`() {
        val server = ServerData("A", "a")
        ServerPinger.apply(server, ServerStatus(emptyMap()))
        assertEquals(ServerPinger.translate("multiplayer.status.old").message, server.version.message)
        assertEquals(0, server.protocol)
        assertEquals(ServerPinger.translate("multiplayer.status.unknown").message, server.status.message)
    }

    @Test
    fun `version and lenient optional fields`() {
        val status = ServerStatus(mapOf("version" to mapOf("name" to "26.3", "protocol" to 777), "players" to "broken", "enforcesSecureChat" to true, "contact" to "admin@example.org", "description" to "Hi"))
        assertEquals(777, status.protocolId)
        assertEquals("26.3", status.serverBrand)
        assertNull(status.usedSlots)
        assertTrue(status.enforcesSecureChat)
        assertEquals("admin@example.org", status.contact)
        assertEquals("Hi", status.motd.message)
    }

    @Test
    fun `favicon prefix and line feeds`() {
        val bytes = png(64, 64)
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val wrapped = encoded.chunked(10).joinToString("\n")
        assertArrayEquals(bytes, ServerStatus.decodeFavicon(ServerStatus.FAVICON_PREFIX + wrapped))
        assertNull(ServerStatus.decodeFavicon("data:image/jpeg;base64,$encoded"))
    }

    @Test
    fun `png header validation`() {
        assertTrue(ServerIcons.validHeader(png(64, 64)))
        assertTrue(ServerIcons.validHeader(png(1024, 1024)))
        assertFalse(ServerIcons.validHeader(png(1025, 64)))
        assertFalse(ServerIcons.validHeader(png(64, 64, depth = 3)))
        assertFalse(ServerIcons.validHeader(png(64, 64, color = 5)))
        assertFalse(ServerIcons.validHeader(png(64, 64).also { it[0] = 0 }))
        assertFalse(ServerIcons.validHeader(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `icons must be 64 by 64 and the fallback is scaled down`() {
        fun image(size: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()
        val small = image(64)
        assertTrue(ServerIcons.uploadable(small))
        assertFalse(ServerIcons.uploadable(image(128)))
        assertFalse(ServerIcons.uploadable(byteArrayOf(1, 2, 3)))
        assertArrayEquals(small, ServerIcons.fit(small))
        assertTrue(ServerIcons.uploadable(ServerIcons.fit(image(128))))
    }

    @Test
    fun `new valid icon is stored and invalid icon is dropped`() {
        val server = ServerData("A", "a")
        val icon = png(64, 64)
        assertTrue(ServerPinger.apply(server, ServerStatus(mapOf("favicon" to ServerStatus.FAVICON_PREFIX + Base64.getEncoder().encodeToString(icon)))))
        assertArrayEquals(icon, server.icon)
        assertFalse(ServerPinger.apply(server, ServerStatus(mapOf("favicon" to ServerStatus.FAVICON_PREFIX + Base64.getEncoder().encodeToString(icon)))))
        assertFalse(ServerPinger.apply(server, ServerStatus(mapOf("favicon" to ServerStatus.FAVICON_PREFIX + Base64.getEncoder().encodeToString(png(2000, 64))))))
        assertNull(server.icon)
    }

    @Test
    fun `motd sanitizing`() {
        fun deep(levels: Int, leaf: Any = "x") = (0 until levels).fold(leaf) { child, _ -> mapOf("text" to "", "extra" to listOf(child)) }
        var node: Any? = ServerStatus.sanitize(deep(20))
        var maps = 0
        while (node is Map<*, *>) {
            maps++
            node = (node["extra"] as? List<*>)?.get(0) ?: node["extra"]
        }
        assertEquals("...", node)
        assertEquals(17, maps)

        assertEquals(deep(16), ServerStatus.sanitize(deep(16)))
        assertEquals(deep(17, "..."), ServerStatus.sanitize(deep(17)))
        assertEquals(deep(17, "..."), ServerStatus.sanitize(deep(17, listOf("x", "y"))))
        fun hover(value: Any) = mapOf("text" to "", "hover_event" to mapOf("action" to "show_text", "value" to value))
        assertEquals(deep(15, hover("x")), ServerStatus.sanitize(deep(15, hover("x"))))
        assertEquals(deep(16, hover("...")), ServerStatus.sanitize(deep(16, hover("x"))))
        val translated = mapOf("translate" to "a.b", "fallback" to "x", "with" to listOf("y"))
        assertEquals(deep(16, translated + ("with" to listOf("..."))), ServerStatus.sanitize(deep(16, translated)))
        val sprite = mapOf("object" to "atlas", "sprite" to "a", "fallback" to "x")
        assertEquals(deep(16, sprite + ("fallback" to "...")), ServerStatus.sanitize(deep(16, sprite)))

        assertEquals(listOf("a", deep(15)), ServerStatus.sanitize(listOf("a", deep(15))))
        assertEquals(listOf("a", deep(16, "...")), ServerStatus.sanitize(listOf("a", deep(16))))
        val wide = mapOf("text" to "", "extra" to List(65535) { "a" })
        assertEquals(wide, ServerStatus.sanitize(wide))

        assertEquals("[Tom head]", ServerStatus.sanitize(mapOf("object" to "player", "player" to mapOf("name" to "Tom"))))
        assertEquals("[unknown player head]", ServerStatus.sanitize(mapOf("object" to "player", "player" to mapOf("id" to listOf(1, 2, 3, 4)))))
        assertEquals("fb", ServerStatus.sanitize(mapOf("object" to "player", "player" to "Mia", "fallback" to "fb")))
    }

    @Test
    fun `legacy ping request`() {
        val request = LegacyPing.request("a", 25565)
        assertEquals(38, request.size)
        val end = byteArrayOf(0x00, 0x09, 0x7F, 0x00, 0x01, 0x00, 0x61, 0x00, 0x00, 0x63, 0xDD.toByte())
        assertArrayEquals(end, request.copyOfRange(request.size - end.size, request.size))
        assertArrayEquals(byteArrayOf(0xFE.toByte(), 0x01, 0xFA.toByte(), 0x00, 0x0B), request.copyOfRange(0, 5))
    }

    @Test
    fun `legacy ping reply`() {
        val text = "§1\u0000127\u00001.6.4\u0000Hello\u00003\u000020"
        val bytes = byteArrayOf(0x00, text.length.toByte()) + text.toByteArray(Charsets.UTF_16BE)
        assertEquals(0x17, text.length)
        val status = LegacyPing.parse(DataInputStream(ByteArrayInputStream(bytes)))!!
        assertEquals(LegacyPing.Status("1.6.4", "Hello", 3, 20), status)

        val server = ServerData("A", "a")
        ServerPinger.applyLegacy(server, status)
        assertEquals(ServerPingState.INCOMPATIBLE, server.state)
        assertEquals("1.6.4", server.version.message)
        assertEquals("Hello", server.motd.message)
        assertTrue(server.players.isEmpty())
    }

    @Test
    fun `malformed legacy reply is ignored`() {
        val text = "§1\u0000127\u00001.6.4"
        val bytes = byteArrayOf(0x00, text.length.toByte()) + text.toByteArray(Charsets.UTF_16BE)
        assertNull(LegacyPing.parse(DataInputStream(ByteArrayInputStream(bytes))))
    }

    @Test
    fun `status response json is parsed leniently`() {
        val buffer = OutByteBuffer(); buffer.writeString("{version:{name:'Lenient',protocol:778},description:{text:'Hi'}}"); val packet = StatusS2CP(InByteBuffer(buffer.toArray()))
        assertEquals("Lenient", packet.status.serverBrand); assertEquals(778, packet.status.protocolId); assertEquals("Hi", packet.status.motd.message)
    }
}
