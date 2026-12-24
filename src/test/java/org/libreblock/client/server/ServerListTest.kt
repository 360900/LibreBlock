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
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.libreblock.config.SettingsNotices
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.test.FailingDisk
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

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

    /** Each notice is shown once, also over several tests. */
    @BeforeEach
    fun forget() {
        for (name in listOf("known", "waiting")) (SettingsNotices::class.java.getDeclaredField(name).apply { isAccessible = true }.get(SettingsNotices) as MutableCollection<*>).clear()
    }

    /** The notices [action] gives, also those given before. */
    private fun notices(action: () -> Unit): List<SettingsNotices.Notice> {
        forget()
        val shown = ArrayList<SettingsNotices.Notice>()
        SettingsNotices.attach { shown += it }
        try {
            action()
        } finally {
            SettingsNotices.attach(null)
        }
        return shown
    }

    private fun write(name: String, root: Map<String, Any>): ByteArray {
        val buffer = OutByteBuffer()
        buffer.writeNBT(root, compressed = false, named = true)
        return buffer.toArray().also { Files.write(directory.resolve(name), it) }
    }

    @Test
    fun `a list whose replacement was cut off is read from the backup`() {
        list().apply { add(ServerData("A", "a"), false); save() }
        val content = Files.readAllBytes(directory.resolve("servers.dat"))
        Files.move(directory.resolve("servers.dat"), directory.resolve("servers.dat_old"))
        val list = list()
        assertEquals(listOf("A"), list.visible.map { it.name })
        repeat(2) { list.save() }
        assertEquals(listOf("A"), list().visible.map { it.name })
        assertArrayEquals(content, Files.readAllBytes(directory.resolve("servers.dat_old")))
    }

    @Test
    fun `the file is there at every moment of a save`() {
        val list = list().apply { add(ServerData("A", "a"), false); save() }
        val file = directory.resolve("servers.dat")
        val saving = AtomicBoolean(true)
        val missing = AtomicInteger()
        val reader = Thread { while (saving.get()) if (!Files.exists(file)) missing.incrementAndGet() }.apply { start() }
        repeat(1000) { list.save() }
        saving.set(false)
        reader.join()
        assertEquals(0, missing.get())
    }

    @Test
    fun `a damaged list falls back to the backup and does not replace it`() {
        list().apply { add(ServerData("A", "a"), false); repeat(2) { save() } }
        val backup = Files.readAllBytes(directory.resolve("servers.dat_old"))
        Files.write(directory.resolve("servers.dat"), byteArrayOf(10, 0, 0, 9))
        val shown = notices {
            val list = list()
            assertEquals(listOf("A"), list.visible.map { it.name })
            list.save()
        }
        assertArrayEquals(backup, Files.readAllBytes(directory.resolve("servers.dat_old")))
        assertEquals(listOf("A"), list().visible.map { it.name })
        assertEquals(listOf("servers.dat.corrupt"), shown.map { it.detail })
    }

    @Test
    fun `a file whose servers are no list is kept`() {
        val damaged = write("servers.dat", mapOf("servers" to "x"))
        val shown = notices { list().apply { repeat(3) { save() } } }
        assertArrayEquals(damaged, Files.readAllBytes(directory.resolve("servers.dat.corrupt")))
        assertEquals(listOf("servers.dat.corrupt"), shown.map { it.detail })
    }

    @Test
    fun `two clients keep each other's servers`() {
        list().apply { add(ServerData("A", "a"), false); add(ServerData("B", "b"), false); save() }
        val first = list()
        val second = list()
        first.add(ServerData("C", "c"), false)
        first["b"]!!.acceptedCodeOfConduct = 5
        first.save()
        second.remove(second["a"]!!)
        second.add(ServerData("D", "d"), false)
        second.save()
        val loaded = list()
        assertEquals(setOf("B", "C", "D"), loaded.visible.map { it.name }.toSet())
        assertEquals(5, loaded["b"]!!.acceptedCodeOfConduct)
    }

    @Test
    fun `a read-only list is not replaced`() {
        list().apply { add(ServerData("A", "a"), false); save() }
        val file = directory.resolve("servers.dat")
        assumeTrue(file.toFile().setWritable(false) && !Files.isWritable(file))
        val before = Files.readAllBytes(file)
        val shown = notices { list().apply { add(ServerData("B", "b"), false); save() } }
        assertArrayEquals(before, Files.readAllBytes(file))
        assertEquals(listOf(SettingsNotices.Notice(SettingsNotices.DENIED, "servers.dat")), shown)
    }

    private fun names() = list().run { visible.map { it.name } to hiddenServers.map { it.name } }

    /** Two clients that loaded A, B and C, and hidden H: [change] and [other] are saved in either order, and the result is the same. */
    private fun both(change: ServerList.() -> Unit, other: ServerList.() -> Unit = { this["b"]!!.icon = byteArrayOf(1) }): Pair<List<String>, List<String>> {
        val results = listOf(true, false).map { first ->
            Files.list(directory).use { files -> files.toList() }.forEach(Files::delete)
            list().apply { for (name in listOf("A", "B", "C")) add(ServerData(name, name.lowercase()), false); add(ServerData("H", "h"), true); save() }
            val changing = list().apply(change)
            val pinging = list().apply(other)
            for (list in if (first) listOf(changing, pinging) else listOf(pinging, changing)) list.save()
            names()
        }
        assertEquals(results[0], results[1])
        return results[0]
    }

    @Test
    fun `a server another client deleted stays deleted`() {
        assertEquals(listOf("A", "C") to listOf("H"), both({ remove(this["b"]!!) }, { this["a"]!!.icon = byteArrayOf(1) }))
        // also when a ping changed only its icon
        assertEquals(listOf("A", "C") to listOf("H"), both({ remove(this["b"]!!) }))
        assertEquals(listOf("A", "B", "C") to emptyList<String>(), both({ remove(this["h"]!!) }))
    }

    @Test
    fun `a server that was changed here is kept when another client deleted it`() {
        list().apply { add(ServerData("A", "a"), false); save() }
        val here = list().apply { this["a"]!!.acceptedCodeOfConduct = 5 }
        list().apply { remove(this["a"]!!); save() }
        here.save()
        assertEquals(5, list()["a"]!!.acceptedCodeOfConduct)
    }

    @Test
    fun `a renamed server is there once and at its place`() {
        assertEquals(listOf("A", "New", "C") to listOf("H"), both({ this["b"]!!.name = "New" }))
        assertEquals(listOf("New", "B", "C") to listOf("H"), both({ this["a"]!!.name = "New" }))
    }

    @Test
    fun `another order stays`() {
        assertEquals(listOf("C", "B", "A") to listOf("H"), both({ swap(0, 2) }))
        assertEquals(listOf("B", "A", "C", "D") to listOf("H"), both({ swap(0, 1) }, { add(ServerData("D", "d"), false) }))
    }

    @Test
    fun `a server another client hid, showed or added as hidden stays so`() {
        assertEquals(listOf("A", "C") to listOf("B", "H"), both({ val server = this["b"]!!; remove(server); add(server, true) }))
        assertEquals(listOf("A", "B", "C", "H") to emptyList<String>(), both({ unhide("h") }))
        assertEquals(listOf("A", "B", "C") to listOf("D", "H"), both({ add(ServerData("D", "d"), true) }))
    }

    @Test
    fun `a server taken over in a save that failed can be deleted by the other client`() {
        val here = list().apply { add(ServerData("A", "a"), false); save() }
        val there = list().apply { add(ServerData("B", "b"), false); save() }
        FailingDisk(directory).use { it.left = 3; here.save() }
        there.remove(there["b"]!!)
        there.save()
        here.save()
        assertEquals(listOf("A"), list().visible.map { it.name })
    }

    @Test
    fun `two servers with one name and address both stay`() {
        repeat(2) { number -> list().apply { add(ServerData("A", "a").apply { acceptedCodeOfConduct = number + 1 }, false); save() } }
        val here = list().apply { add(ServerData("B", "b"), false) }
        list().apply { add(ServerData("C", "c"), false); save() }
        here.save()
        assertEquals(listOf("A", "A", "C", "B"), list().visible.map { it.name })
        assertEquals(listOf(1, 2), list().visible.take(2).map { it.acceptedCodeOfConduct })
    }

    @Test
    fun `each field changed by one client stays`() {
        list().apply { add(ServerData("A", "a"), false); save() }
        val here = list()
        val server = here["a"]!!.apply { icon = byteArrayOf(1) }
        ServerList.saveSingle(ServerData("A", "a").apply { acceptedCodeOfConduct = 5 }, directory).get(10, TimeUnit.SECONDS)
        here.save()
        assertSame(server, here["a"])
        val loaded = list()["a"]!!
        assertArrayEquals(byteArrayOf(1), loaded.icon)
        assertEquals(5, loaded.acceptedCodeOfConduct)
    }

    @Test
    fun `saves of two threads at once lose nothing`() {
        list().apply { add(ServerData("A", "a"), false); save() }
        val screen = list()
        for (number in 1..200) {
            val single = ServerList.saveSingle(ServerData("A", "a").apply { acceptedCodeOfConduct = number }, directory)
            screen.add(ServerData("S$number", "s$number"), false)
            screen.save()
            single.get(10, TimeUnit.SECONDS)
            assertEquals(number, list()["a"]!!.acceptedCodeOfConduct)
        }
        assertEquals(201, list().size)
        assertEquals(listOf("servers.dat", "servers.dat_old"), FailingDisk.names(directory))
    }

    @Test
    fun `a list cut off while it was written in place is read from the unfinished file`() {
        val list = list().apply { add(ServerData("A", "a"), false); save(); add(ServerData("B", "b"), false) }
        FailingDisk(directory).use {
            it.mounted = directory.resolve("servers.dat")
            it.killed = it.mounted
            list.save()
        }
        assertEquals(emptyList<Any>(), notices { assertEquals(listOf("A", "B"), list().visible.map { it.name }) })
    }

    @Test
    fun `the backup is closed to others like the list`() {
        val file = directory.resolve("servers.dat")
        list().apply { add(ServerData("A", "a"), false); save() }
        val closed = PosixFilePermissions.fromString("rw-------")
        Files.setPosixFilePermissions(file, closed)
        list().save()
        assertEquals(closed, Files.getPosixFilePermissions(file))
        assertEquals(closed, Files.getPosixFilePermissions(directory.resolve("servers.dat_old")))
    }

    @Test
    fun `damage is reported at the first start only`() {
        list().apply { add(ServerData("A", "a"), false); repeat(2) { save() } }
        val backup = Files.readAllBytes(directory.resolve("servers.dat_old"))
        val file = directory.resolve("servers.dat")
        Files.write(file, byteArrayOf(10, 0, 0, 9))
        assertEquals(listOf("servers.dat.corrupt"), notices { list() }.map { it.detail })
        assertArrayEquals(backup, Files.readAllBytes(directory.resolve("servers.dat_old")))
        assertEquals(emptyList<Any>(), notices { assertEquals(listOf("A"), list().visible.map { it.name }) })

        write("servers.dat", mapOf("servers" to listOf("x", "y")))
        assertEquals(listOf("servers.dat.corrupt.1"), notices { list() }.map { it.detail })
        assertEquals(emptyList<Any>(), notices { list() })
    }

    @Test
    fun `a server both clients added is hidden only when both hid it`() {
        fun added(first: Boolean, second: Boolean): Pair<List<String>, List<String>> {
            Files.list(directory).use { files -> files.toList() }.forEach(Files::delete)
            val lists = List(2) { list() }
            for ((list, hidden) in lists zip listOf(first, second)) list.add(ServerData("X", "x"), hidden)
            lists.forEach { it.save() }
            return names()
        }
        assertEquals(listOf("X") to emptyList<String>(), added(first = true, second = false))
        assertEquals(listOf("X") to emptyList<String>(), added(first = false, second = true))
        assertEquals(listOf("X") to emptyList<String>(), added(first = false, second = false))
        assertEquals(emptyList<String>() to listOf("X"), added(first = true, second = true))
    }

    @Test
    fun `a list the disk could not read is neither damaged nor lost`() {
        list().apply { add(ServerData("A", "a"), false); repeat(2) { save() } }
        val file = directory.resolve("servers.dat")
        val permissions = Files.getPosixFilePermissions(file)
        Files.setPosixFilePermissions(file, emptySet())
        assumeFalse(Files.isReadable(file)) // root
        val list = list()
        Files.setPosixFilePermissions(file, permissions)
        list().apply { add(ServerData("B", "b"), false); save() }
        list.add(ServerData("C", "c"), false)
        list.save()
        assertEquals(setOf("A", "B", "C"), list().visible.map { it.name }.toSet())
        assertEquals(listOf("servers.dat", "servers.dat_old"), FailingDisk.names(directory))
    }
}
