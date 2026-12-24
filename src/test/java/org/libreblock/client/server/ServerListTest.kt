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

import org.junit.jupiter.api.Assumptions.assumeFalse
import org.libreblock.config.SettingsNotices
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

class ServerListTest {
    @TempDir
    lateinit var directory: Path

    private fun list() = ServerList(directory).apply { load() }

    @Suppress("UNCHECKED_CAST")
    private fun entries(): List<Map<String, Any>> {
        val root = InByteBuffer(Files.readAllBytes(directory.resolve("servers.dat"))).readNBTTag(false, true) as Map<String, Any>
        return root["servers"] as List<Map<String, Any>>
    }

    @Test
    fun `missing file starts empty`() {
        val list = list()
        assertEquals(0, list.size)
        assertTrue(list.hiddenServers.isEmpty())
    }

    @Test
    fun `round trip keeps fields and splits hidden entries`() {
        val list = list()
        list.add(ServerData("A", "a.example").apply { icon = byteArrayOf(1, 2, 3); resourcePackPolicy = ServerData.ResourcePackPolicy.ENABLED; acceptedCodeOfConduct = 96354 }, false)
        list.add(ServerData("B", "b.example").apply { resourcePackPolicy = ServerData.ResourcePackPolicy.DISABLED }, true)
        list.add(ServerData("C", "c.example"), false)
        list.save()

        val loaded = list()
        assertEquals(listOf("A", "C"), loaded.visible.map { it.name })
        assertEquals(listOf("B"), loaded.hiddenServers.map { it.name })
        val a = loaded[0]
        assertArrayEquals(byteArrayOf(1, 2, 3), a.icon)
        assertEquals(ServerData.ResourcePackPolicy.ENABLED, a.resourcePackPolicy)
        assertEquals(96354, a.acceptedCodeOfConduct)
        assertEquals(ServerData.Kinds.OTHER, a.kind)
        assertEquals(ServerData.ResourcePackPolicy.DISABLED, loaded.hiddenServers[0].resourcePackPolicy)
        assertEquals(ServerData.ResourcePackPolicy.PROMPT, loaded[1].resourcePackPolicy)
    }

    @Test
    fun `written entries list visible first and omit defaults`() {
        val list = list()
        list.add(ServerData("H", "h.example"), true)
        list.add(ServerData("V", "v.example"), false)
        list.save()

        val entries = entries()
        assertEquals(listOf("V", "H"), entries.map { it["name"] })
        assertEquals(0.toByte(), entries[0]["hidden"])
        assertEquals(1.toByte(), entries[1]["hidden"])
        assertEquals(setOf("name", "ip", "hidden"), entries[0].keys)
    }

    @Test
    fun `missing keys read as defaults and malformed icons as absent`() {
        val entry = mapOf("icon" to "%%%not base64", "hidden" to 0.toByte())
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("servers" to listOf(entry)), compressed = false, named = true)
        Files.write(directory.resolve("servers.dat"), buffer.toArray())

        val server = list()[0]
        assertEquals("", server.name)
        assertEquals("", server.ip)
        assertNull(server.icon)
        assertEquals(0, server.acceptedCodeOfConduct)
        assertEquals(ServerData.ResourcePackPolicy.PROMPT, server.resourcePackPolicy)
    }

    @Test
    fun `corrupt file leaves the lists empty`() {
        Files.write(directory.resolve("servers.dat"), byteArrayOf(10, 0, 0, 9, 0, 7, 's'.code.toByte()))
        assertEquals(0, list().size)
    }

    @Test
    fun `a damaged file is still there after several saves`() {
        for (damaged in listOf(byteArrayOf(10, 0, 0, 9, 0, 7, 's'.code.toByte()), ByteArray(0), byteArrayOf(1, 0, 0, 5))) {
            val file = directory.resolve("servers.dat")
            Files.write(file, damaged)
            val list = list()
            list.load() // read again: kept once
            repeat(3) { list.save() }
            val kept = Files.list(directory).use { files -> files.filter { ".corrupt" in it.fileName.toString() }.toList() }
            assertEquals(1, kept.count { Files.readAllBytes(it).contentEquals(damaged) })
        }
    }

    @Test
    fun `a list that can neither be read nor kept is not replaced until it can be read`() {
        list().apply { add(ServerData("A", "a"), false); save(); save() }
        val file = directory.resolve("servers.dat")
        val healthy = Files.readAllBytes(file)
        val shown = ArrayList<SettingsNotices.Notice>()
        val permissions = Files.getPosixFilePermissions(file)
        Files.setPosixFilePermissions(file, emptySet())
        assumeFalse(Files.isReadable(file)) // root
        SettingsNotices.attach { shown += it }
        shown.clear() // of earlier tests
        val list = try {
            list().apply { add(ServerData("B", "b"), false); repeat(3) { save() } }
        } finally {
            SettingsNotices.attach(null)
            Files.setPosixFilePermissions(file, permissions)
        }
        assertArrayEquals(healthy, Files.readAllBytes(file))
        assertTrue(SettingsNotices.Notice(SettingsNotices.UNREADABLE, "servers.dat") in shown, "$shown")
        assertFalse(shown.any { it.key == SettingsNotices.BROKEN }, "$shown")

        list.load()
        list.add(ServerData("C", "c"), false)
        list.save()
        assertEquals(listOf("A", "C"), list().visible.map { it.name })
    }

    @Test
    fun `hidden list keeps the newest sixteen`() {
        val list = list()
        for (index in 1..17) list.add(ServerData("LibreBlock Server", "s$index"), true)
        list.save()

        assertEquals((17 downTo 2).map { "s$it" }, list().hiddenServers.map { it.ip })
    }

    @Test
    fun `lookup unhide remove and swap`() {
        val list = list()
        val hidden = ServerData("hidden", "same")
        val visible = ServerData("visible", "same")
        list.add(hidden, true)
        list.add(visible, false)
        list.add(ServerData("other", "other"), false)
        assertSame(visible, list["same"])

        list.remove(visible)
        assertSame(hidden, list["same"])
        assertSame(hidden, list.unhide("same"))
        assertEquals(listOf("other", "hidden"), list.visible.map { it.name })
        assertNull(list.unhide("same"))

        list.swap(0, 1)
        assertEquals(listOf("hidden", "other"), list().visible.map { it.name })
    }

    @Test
    fun `saving twice keeps a backup`() {
        val list = list()
        list.add(ServerData("A", "a"), false)
        list.save()
        assertFalse(Files.exists(directory.resolve("servers.dat_old")))
        list.save()
        assertTrue(Files.exists(directory.resolve("servers.dat_old")))
        assertEquals(1, list().size)
    }

    @Test
    fun `single save replaces the matching entry only`() {
        val list = list()
        list.add(ServerData("A", "a"), false)
        list.add(ServerData("B", "b"), true)
        list.save()

        ServerList.saveSingle(ServerData("B", "b").apply { acceptedCodeOfConduct = 5 }, directory).get(10, TimeUnit.SECONDS)
        ServerList.saveSingle(ServerData("missing", "a").apply { acceptedCodeOfConduct = 7 }, directory).get(10, TimeUnit.SECONDS)

        val loaded = list()
        assertEquals(1, loaded.size)
        assertEquals(0, loaded[0].acceptedCodeOfConduct)
        assertEquals(5, loaded.hiddenServers[0].acceptedCodeOfConduct)
    }

    @Test
    fun `code of conduct hash`() {
        assertEquals(96354, ServerData.codeOfConductHash("abc"))
        assertEquals(0, ServerData.codeOfConductHash(""))
    }

    @Test
    fun `address validation`() {
        for (valid in listOf("localhost", "server.invalid", "127.0.0.1:25700", "[::1]:25565", "example.org?a=b%20c", "id@example.org")) assertTrue(ServerData.validAddress(valid), valid)
        for (invalid in listOf("", ":25565", "a:", "a:x", "a:99999", "a?x=%zz", "${"a".repeat(64)}.example")) assertFalse(ServerData.validAddress(invalid), invalid)
    }

    @Test
    fun `zero hash is not persisted`() {
        val server = ServerData("A", "a").apply { acceptedCodeOfConduct = ServerData.codeOfConductHash("") }
        assertFalse(ServerData.CODE_OF_CONDUCT in server.toNbt())
    }
}
