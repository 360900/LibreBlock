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

package org.libreblock.client.quickplay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.client.quickplay.QuickPlay.Variant
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.util.DNSUtil
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Test vectors of spec ui/world-options-remote part D. */
class QuickPlayTest {

    @Test
    fun variants() {
        assertEquals(Variant.Off, QuickPlay.variant(emptyList(), emptyList(), emptyList(), emptyList()))
        assertEquals(Variant.Multiplayer("play.example.net"), QuickPlay.variant(emptyList(), emptyList(), listOf("play.example.net"), emptyList()))
        assertEquals(Variant.Multiplayer("abc.net"), QuickPlay.variant(emptyList(), emptyList(), listOf("abc.net"), emptyList()))
        assertEquals(Variant.Off, QuickPlay.variant(emptyList(), emptyList(), listOf("   "), emptyList()))
        assertEquals(Variant.Off, QuickPlay.variant(emptyList(), emptyList(), emptyList(), listOf("")))
        assertEquals(Variant.Singleplayer(""), QuickPlay.variant(emptyList(), listOf(""), emptyList(), emptyList()))
        assertEquals(Variant.Singleplayer("Missing"), QuickPlay.variant(listOf("log.json"), listOf("Missing"), emptyList(), emptyList()))
    }

    @Test
    fun `too many options`() {
        assertThrows(QuickPlay.QuickPlayException::class.java) { QuickPlay.variant(emptyList(), listOf(""), listOf("a"), emptyList()) }
        assertThrows(QuickPlay.QuickPlayException::class.java) { QuickPlay.variant(emptyList(), emptyList(), listOf("a", "b"), emptyList()) }
        assertThrows(QuickPlay.QuickPlayException::class.java) { QuickPlay.variant(listOf("a", "b"), emptyList(), emptyList(), emptyList()) }
        assertThrows(QuickPlay.QuickPlayException::class.java) { QuickPlay.variant(emptyList(), listOf("a", "b"), emptyList(), emptyList()) }
    }

    @Test
    fun blank() {
        assertTrue(QuickPlay.blank(""))
        assertTrue(QuickPlay.blank(" \t  "))
        assertFalse(QuickPlay.blank(" a "))
    }

    @Test
    fun unescape() {
        assertEquals("A", QuickPlay.unescape("\\u0041"))
        assertEquals("A", QuickPlay.unescape("\\uu0041"))
        assertEquals("a\"b\\c\nd", QuickPlay.unescape("a\\\"b\\\\c\\nd"))
        assertEquals("\u0007!", QuickPlay.unescape("\\7!"))
        assertEquals("S", QuickPlay.unescape("\\123"))
        assertEquals("\\q", QuickPlay.unescape("\\q"))
    }

    @Test
    fun `unparsable quick play address becomes the invalid server sentinel`() {
        for (address in listOf("a:", "a:x", "a:99999", "[::1", "a?x=%zz")) {
            val parsed = DNSUtil.parseQuickPlay(address)
            assertEquals("server.invalid", parsed.host, address)
            assertEquals(25565, parsed.port, address)
        }
        val literal = DNSUtil.parseQuickPlay("server.invalid")
        assertEquals("server.invalid", literal.host)
        assertEquals(25565, literal.port)
        assertNotSame(DNSUtil.parseQuickPlay("a:"), literal)
    }

    @Test
    fun `most recent world`() {
        assertEquals("B", QuickPlay.mostRecent(listOf("A" to 100L, "B" to 200L)))
        assertEquals("A", QuickPlay.mostRecent(listOf("B" to 100L, "A" to 100L)))
        assertNull(QuickPlay.mostRecent(emptyList()))
    }

    @Test
    fun `log json`() {
        val world = QuickPlayLog.WorldData(QuickPlayLog.Type.MULTIPLAYER, "mc.example.org:25570", "A&B")
        assertEquals("[{\"type\":\"multiplayer\",\"id\":\"mc.example.org:25570\",\"name\":\"A\\u0026B\",\"lastPlayedTime\":\"2026-12-12T09:30:00.500Z\",\"gamemode\":\"creative\"}]", QuickPlayLog.json(world, Instant.parse("2026-12-12T09:30:00.5Z"), Gamemodes.CREATIVE))
        val name = QuickPlayLog.string("<a='b'>")
        assertEquals(34, name.length)
        assertEquals("\"\\u003ca\\u003d\\u0027b\\u0027\\u003e\"", name)
        assertEquals("caf\\u00E9 \\\"x\\\"", QuickPlayLog.escapeJava("café \"x\""))
    }

    @Test
    fun `log instant`() {
        val world = QuickPlayLog.WorldData(QuickPlayLog.Type.SINGLEPLAYER, "w", "W")
        for ((instant, text) in listOf("2026-12-12T09:30:00Z" to "2026-12-12T09:30:00Z", "2026-12-12T09:30:00.000120Z" to "2026-12-12T09:30:00.000120Z", "2026-12-12T09:30:00.123456789Z" to "2026-12-12T09:30:00.123456789Z")) {
            assertTrue(QuickPlayLog.json(world, Instant.parse(instant), Gamemodes.SURVIVAL).contains("\"lastPlayedTime\":\"$text\""))
        }
    }

    @Test
    fun `log file`() {
        val directory = Files.createTempDirectory("quickplay")
        val path = directory.resolve("quickplay/log.json")
        val previous = QuickPlayLog.world
        try {
            QuickPlayLog.world = QuickPlayLog.WorldData(QuickPlayLog.Type.MULTIPLAYER, "mc.example.org:25570", "A&B")
            QuickPlayLog.login({ Gamemodes.CREATIVE }, path) { Instant.parse("2026-12-12T09:30:00.5Z") }!!.get(10, TimeUnit.SECONDS)
            assertEquals("[{\"type\":\"multiplayer\",\"id\":\"mc.example.org:25570\",\"name\":\"A\\u0026B\",\"lastPlayedTime\":\"2026-12-12T09:30:00.500Z\",\"gamemode\":\"creative\"}]", Files.readString(path))
            assertNull(QuickPlayLog.login({ Gamemodes.CREATIVE }, null))
        } finally {
            QuickPlayLog.world = previous
            directory.toFile().deleteRecursively()
        }
    }
}
