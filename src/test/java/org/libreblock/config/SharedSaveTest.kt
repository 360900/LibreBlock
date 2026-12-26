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

package org.libreblock.config

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.storage.ProfileIOManager
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.container.creative.SavedHotbars
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.test.FailingDisk
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** What another client wrote is merged when a save is written, not when it was asked for. */
class SharedSaveTest {
    @TempDir
    lateinit var home: Path
    private val previous = ProfileOptions.path
    private val hotReloading = ProfileOptions.hotReloading
    private val saving = ProfileOptions.saving
    private val queue = SaveQueue.instance
    private val disk = KeptFiles.disk
    private val file get() = home / "options.txt"

    @BeforeEach
    fun use() {
        ProfileOptions.path = home / "profiles"
        ProfileOptions.hotReloading = false
        ProfileOptions.saving = true
        forget()
    }

    @AfterEach
    fun reset() {
        SaveQueue.instance.stop()
        SaveQueue.instance = queue
        KeptFiles.disk = disk
        ProfileOptions.path = previous
        ProfileOptions.hotReloading = hotReloading
        ProfileOptions.saving = saving
    }

    private fun forget() {
        for (name in listOf("known", "waiting")) (SettingsNotices::class.java.getDeclaredField(name).apply { isAccessible = true }.get(SettingsNotices) as MutableCollection<*>).clear()
    }

    private fun notices(action: () -> Unit): List<SettingsNotices.Notice> {
        val shown = CopyOnWriteArrayList<SettingsNotices.Notice>()
        SettingsNotices.attach { shown += it }
        try {
            action()
        } finally {
            SettingsNotices.attach(null)
        }
        return shown
    }

    private fun options() = SharedHomeChild.options(home).apply { load() }
    private fun servers() = ServerList(home).apply { load() }
    private fun accounts() = SharedHomeChild.Accounts().apply { load() }
    private fun hotbars() = SavedHotbars(home / "hotbar.nbt").apply { raw(0) }

    /** Holds the queue until the block is through, but none of the locks, so that what [action] saves waits while [other] writes. */
    private fun meanwhile(action: () -> Unit, other: () -> Unit) {
        val real = SaveQueue().start()
        val go = CountDownLatch(1)
        real.save(home / "first", ByteArray(0), done = { go.await() })
        SaveQueue.instance = real
        action()
        SaveQueue.instance = SaveQueue() // another client has a queue of its own
        other()
        SaveQueue.instance = real
        go.countDown()
        assertTrue(real.flush(10_000))
    }

    @Test
    fun `what another client writes while a save waits is kept`() {
        SharedHomeChild.options(home).save()
        ServerList(home).apply { add(ServerData("Both", "both"), false) }.save()
        accounts().run { save(selected) }
        hotbars().set(5, SharedHomeChild.hotbar(5))
        val options = options()
        val servers = servers()
        val accounts = accounts()
        val hotbars = hotbars()
        meanwhile({
            options.fov.set(80)
            options.save()
            options.gamma.set(0.25)
            options.save()
            servers.add(ServerData("Here", "here"), false)
            servers["both"]!!.acceptedCodeOfConduct = 7
            servers.save()
            accounts.selected.entries["Here"] = OfflineAccount("Here", null)
            accounts.save(accounts.selected)
            hotbars.set(1, SharedHomeChild.hotbar(1))
            // who reads meanwhile gets what waits
            assertEquals(80, options().fov.value)
            assertEquals(listOf("Both", "Here"), servers().visible.map { it.name })
            assertEquals(SharedHomeChild.hotbar(1), hotbars().raw(1))
        }) {
            options().apply { renderDistance.set(7); fov.set(90) }.save()
            servers().apply { add(ServerData("There", "there"), false); get("both")!!.icon = byteArrayOf(1) }.save()
            accounts().run { selected.entries["There"] = OfflineAccount("There", null); save(selected) }
            hotbars().set(2, SharedHomeChild.hotbar(2))
        }
        val saved = options()
        assertEquals(listOf<Any>(80, 0.25, 7), listOf(saved.fov.value, saved.gamma.value, saved.renderDistance.value))
        assertEquals(setOf("Both", "Here", "There"), servers().visible.map { it.name }.toSet())
        assertEquals(7, servers()["both"]!!.acceptedCodeOfConduct)
        assertEquals(listOf<Byte>(1), servers()["both"]!!.icon!!.toList())
        assertEquals(setOf("Here", "There"), accounts().selected.entries.keys.toSet())
        assertEquals(listOf(1, 2, 5), (1..8).filter { hotbars().raw(it) == SharedHomeChild.hotbar(it) })
    }

    @Test
    fun `an unchanged value never replaces what another client saved, also much later`() {
        SharedHomeChild.options(home).save()
        val here = options()
        options().apply { fov.set(90); lang.set("de_de") }.save()
        for (distance in 5..8) { // each merges the other one's and still has the old value itself
            here.renderDistance.set(distance)
            here.save()
            assertEquals(70, here.fov.value)
            assertEquals(90, options().fov.value)
        }
        SaveQueue.instance = SaveQueue().start()
        here.gamma.set(0.75)
        here.save()
        assertTrue(SaveQueue.instance.flush())
        assertEquals(listOf<Any>(90, "de_de", 8, 0.75), options().run { listOf(fov.value, lang.value, renderDistance.value, gamma.value) })
        here.fov.set(100) // a change of its own counts
        here.save()
        assertTrue(SaveQueue.instance.flush())
        assertEquals(100, options().fov.value)
    }

    @Test
    fun `a value set back while its save waits is set back in the file`() {
        SharedHomeChild.options(home).save()
        val here = options()
        meanwhile({
            here.fov.set(80)
            here.save()
            here.fov.set(70)
            here.gamma.set(0.25)
            here.save()
        }) {
            options().apply { renderDistance.set(7) }.save()
        }
        here.gamma.set(0.5)
        here.save()
        assertTrue(SaveQueue.instance.flush())
        assertEquals(listOf<Any>(70, 0.5, 7), options().run { listOf(fov.value, gamma.value, renderDistance.value) })
    }

    @Test
    fun `a failed save is merged when it is repeated`() {
        SharedHomeChild.options(home).save()
        val here = options()
        val other = options()
        val queue = SaveQueue().start()
        SaveQueue.instance = queue
        here.fov.set(80)
        FailingDisk(home).use {
            it.left = 3
            here.save()
            assertTrue(queue.flush())
        }
        SaveQueue.instance = SaveQueue()
        other.renderDistance.set(7)
        other.save()
        SaveQueue.instance = queue
        queue.stop()
        assertEquals(listOf(80, 7), options().run { listOf(fov.value, renderDistance.value) })
    }

    @Test
    fun `clients that both upgrade an older file keep each other's changes`() {
        Files.write(file, listOf("version:4000", "fov:0.5", "renderDistance:9"))
        val first = options()
        val second = options()
        first.fov.set(80)
        first.save()
        second.gamma.set(0.25)
        second.save()
        assertEquals(listOf<Any>(80, 0.25, 9), options().run { listOf(fov.value, gamma.value, renderDistance.value) })
    }

    @Test
    fun `clients that both start in an empty home keep each other's changes`() {
        val first = options()
        val second = options()
        val firstAccounts = accounts()
        val secondAccounts = accounts()
        first.fov.set(80)
        first.save()
        second.gamma.set(0.25)
        second.save()
        assertEquals(listOf<Any>(80, 0.25), options().run { listOf(fov.value, gamma.value) })
        for ((name, manager) in listOf("A" to firstAccounts, "B" to secondAccounts)) manager.run { selected.entries[name] = OfflineAccount(name, null); save(selected) }
        assertEquals(setOf("A", "B"), accounts().selected.entries.keys.toSet())
    }

    private fun StorageProfileManager<*>.names() = map { it.storage!!.name }.toSet()

    private fun two(): List<SharedHomeChild.Accounts> {
        accounts().create("Work")
        ProfileIOManager.flush()
        return List(2) { accounts() }
    }

    @Test
    fun `a profile that another client deleted does not come back`() {
        val (first, second) = two()
        first.delete("Work")
        ProfileIOManager.flush()
        second["Work"]!!.run { entries["Late"] = OfflineAccount("Late", null) }
        ProfileIOManager.flush()
        assertEquals(setOf("Default"), accounts().names())
        second.selected.entries["Here"] = OfflineAccount("Here", null)
        ProfileIOManager.flush()
        assertEquals(setOf("Here"), accounts().selected.entries.keys.toSet())
    }

    @Test
    fun `a profile is deleted for good while another client's save of it waits`() {
        val (first, second) = two()
        val work = second["Work"]!!
        meanwhile({
            work.entries["Late"] = OfflineAccount("Late", null)
            second.save(work)
        }) {
            first.delete("Work")
            ProfileIOManager.flush()
        }
        assertEquals(setOf("Default"), accounts().names())
    }

    @Test
    fun `a deleted profile that this client selects is there again`() {
        val (first, second) = two()
        second["Work"]!!.entries["Kept"] = OfflineAccount("Kept", null)
        ProfileIOManager.flush()
        first.delete("Work")
        ProfileIOManager.flush()
        second.select(second["Work"]!!)
        ProfileIOManager.flush()
        assertEquals("Work", accounts().selected.storage!!.name)
        assertEquals(setOf("Kept"), accounts().selected.entries.keys.toSet())
    }

    @Test
    fun `a new profile takes nothing from the deleted one of its name`() {
        val (first, _) = two()
        first["Work"]!!.entries["Old"] = OfflineAccount("Old", null)
        ProfileIOManager.flush()
        SaveQueue.instance = SaveQueue().start()
        val go = CountDownLatch(1)
        SaveQueue.instance.save(home / "first", ByteArray(0), done = { go.await() })
        first.delete("Work")
        ProfileIOManager.flush()
        first.create("Work").entries["New"] = OfflineAccount("New", null)
        ProfileIOManager.flush()
        go.countDown()
        assertTrue(SaveQueue.instance.flush())
        assertEquals(setOf("New"), accounts()["Work"]!!.entries.keys.toSet())
    }

    @Test
    fun `the selection of another client stays until this one selects something`() {
        val (first, second) = two()
        first.select(first["Work"]!!)
        ProfileIOManager.flush()
        second.saveSelected()
        assertEquals("Work", accounts().selected.storage!!.name)
        second.create("Third")
        second.select(second["Third"]!!)
        ProfileIOManager.flush()
        assertEquals("Third", accounts().selected.storage!!.name)
    }

    @Test
    fun `the default selection of a first start never replaces a choice`() {
        val name = ProfileOptions.path / "libreblock" / "account" / StorageProfileManager.SELECTED
        val (first, _) = two()
        Files.delete(name)
        meanwhile({ accounts() }) {
            first.select(first["Work"]!!)
            ProfileIOManager.flush()
        }
        assertEquals("Work", name.readText())
    }

    /** What a save under [problem] leaves: whole files, and one notice for the player until it works again. */
    private fun problem(expected: Int, problem: (() -> Unit) -> Unit) {
        for (name in FailingDisk.names(home)) Files.delete(home / name)
        SharedHomeChild.options(home).save()
        ServerList(home).apply { add(ServerData("Old", "old"), false) }.save()
        val options = options()
        val servers = servers()
        val queue = SaveQueue().start()
        SaveQueue.instance = queue
        val shown = notices {
            problem {
                for (number in 1..3) {
                    options.fov.set(80 + number)
                    options.save()
                    servers.add(ServerData("New$number", "new$number"), false)
                    servers.save()
                    assertTrue(queue.flush())
                    Thread.sleep(20) // the notice comes after the write
                }
            }
        }
        assertEquals(expected, shown.size, "$shown")
        assertTrue(file.readLines().let { it.first().startsWith("version:") && it.size > 100 })
        queue.stop() // repeats what failed
        SaveQueue.instance = SaveQueue()
        assertEquals(83, options().fov.value)
        assertEquals(listOf("Old", "New1", "New2", "New3"), servers().visible.map { it.name })
        assertEquals(emptyList<String>(), FailingDisk.names(home).filter { it.endsWith(".tmp") || ".corrupt" in it || ".unsaved" in it })
    }

    @Test
    fun `without a lock the saves work and nobody is told`() = problem(0) { action ->
        KeptFiles.disk = object : KeptFiles.Disk() {
            override fun lock(channel: FileChannel) = throw IOException("No locks available")
        }
        action()
        KeptFiles.disk = disk
    }

    @Test
    fun `a full disk is told once, and again after it worked`() {
        problem(1) { action -> FailingDisk(home).use { it.left = 3; action() } }
        problem(1) { action -> FailingDisk(home).use { it.left = 3; action() } }
    }

    @Test
    fun `a read-only folder is written in place without a notice`() {
        val open = Files.getPosixFilePermissions(home)
        problem(0) { action ->
            Files.write(home / ServerList.BACKUP, Files.readAllBytes(home / ServerList.FILE))
            Files.setPosixFilePermissions(home, PosixFilePermissions.fromString("r-x------"))
            try {
                assumeFalse(Files.isWritable(home))
                action()
            } finally {
                Files.setPosixFilePermissions(home, open)
            }
        }
    }

    @Test
    fun `whoever saves never waits for a client that keeps the lock`() {
        SharedHomeChild.options(home).save()
        val options = options()
        val servers = servers()
        val hotbars = SavedHotbars(home / "hotbar.nbt")
        val client = SharedHomeChild.start(home, SharedHomeChild.HOLD, 0)
        try {
            while (client.isAlive && !SharedHomeChild.said(home, SharedHomeChild.HOLD, "ready")) Thread.sleep(10)
            SaveQueue.instance = SaveQueue().start()
            assertTrue(measureTime { hotbars.raw(0) } < 500.milliseconds)
            val saves = measureTime {
                options.fov.set(80)
                options.save()
                servers.add(ServerData("Here", "here"), false)
                servers.save()
                assertTrue(hotbars.set(1, SharedHomeChild.hotbar(1)))
            }
            assertTrue(saves < 500.milliseconds, "$saves")
            val writes = measureTime { assertTrue(SaveQueue.instance.flush()) }
            assertTrue(writes in 1.seconds..4.seconds, "$writes") // once for all of them
        } finally {
            client.destroyForcibly().waitFor()
        }
        assertEquals(80, options().fov.value)
        assertEquals(listOf("Here"), servers().visible.map { it.name })
        assertEquals(SharedHomeChild.hotbar(1), hotbars().raw(1))
    }

    @Test
    fun `the first look at the hotbars does not wait for a slow disk`() {
        hotbars().set(1, SharedHomeChild.hotbar(1))
        val writing = CountDownLatch(1)
        val go = CountDownLatch(1)
        val disk = thread { KeptFiles.exclusive(home / "hotbar.nbt") { writing.countDown(); go.await() } }
        try {
            writing.await()
            val hotbars = SavedHotbars(home / "hotbar.nbt")
            assertTimeoutPreemptively(Duration.ofSeconds(10)) { assertTrue(measureTime { assertEquals(SharedHomeChild.hotbar(1), hotbars.raw(1)) } < 500.milliseconds) }
        } finally {
            go.countDown()
            disk.join()
        }
    }

    @Test
    fun `a damaged hotbar file can be read without waiting for its repair lock`() {
        val path = home / "hotbar.nbt"
        val backup = home / "hotbar.nbt.bak"
        val valid = SharedHomeChild.hotbar(1)
        val original = OutByteBuffer().apply { writeNBT(mapOf("DataVersion" to SavedHotbars.VERSION, "1" to valid, "2" to "damaged"), false, true) }.toArray()
        Files.write(path, original)
        val locked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writer = thread { KeptFiles.shared(path) { locked.countDown(); release.await() } }
        val hotbars = SavedHotbars(path)
        try {
            locked.await()
            assertTimeoutPreemptively(Duration.ofSeconds(1)) { assertEquals(valid, hotbars.raw(1)) }
            assertTrue(Files.readAllBytes(path).contentEquals(original))
            assertFalse(backup.exists())
        } finally {
            release.countDown()
            writer.join()
        }
        assertEquals(valid, hotbars.raw(1))
        assertTrue(Files.readAllBytes(backup).contentEquals(original))
        assertEquals(valid, SavedHotbars(path).raw(1))
    }

    @Test
    fun `debug profile saves merge different changes to the default preset even when the file did not exist`() {
        val file = (home / "debug-profile.json").toFile()
        val first = DebugEntryOptions(file)
        val second = DebugEntryOptions(file)
        meanwhile(
            { first[DebugEntries.FPS] = DebugEntryStatus.ALWAYS_ON; first[DebugEntries.TPS] = DebugEntryStatus.NEVER },
            { second[DebugEntries.MEMORY] = DebugEntryStatus.NEVER },
        )
        val merged = DebugEntryOptions(file)
        assertNull(merged.profile)
        assertEquals(DebugEntryStatus.ALWAYS_ON, merged[DebugEntries.FPS])
        assertEquals(DebugEntryStatus.NEVER, merged[DebugEntries.TPS])
        assertEquals(DebugEntryStatus.NEVER, merged[DebugEntries.MEMORY])
        assertEquals(DebugEntryStatus.IN_OVERLAY, merged[DebugEntries.GAME_VERSION])
    }

    @Test
    fun `a saved debug preset replaces the custom profile without mixing their json forms`() {
        val file = (home / "debug-profile.json").toFile()
        val first = DebugEntryOptions(file)
        val second = DebugEntryOptions(file)
        meanwhile(
            { first.load("performance") },
            { second[DebugEntries.ENTITY_HITBOXES] = DebugEntryStatus.ALWAYS_ON },
        )
        val saved = DebugEntryOptions(file)
        assertEquals("performance", saved.profile)
        assertNull(saved[DebugEntries.ENTITY_HITBOXES])
        assertFalse(file.readText().contains("\"custom\""))
    }

    @Test
    fun `a queued deletion hides the file and is undone by nothing older`() {
        val queue = SaveQueue().start()
        val go = CountDownLatch(1)
        val target = home / "file"
        Files.write(target, byteArrayOf(1))
        queue.save(home / "first", ByteArray(0), done = { go.await() })
        queue.save(target, byteArrayOf(2))
        queue.delete(target)
        assertNull(queue.waiting(target))
        assertTrue(runCatching { queue.read(target) }.exceptionOrNull() is IOException)
        go.countDown()
        assertTrue(queue.flush())
        assertFalse(target.exists())
        queue.stop()
    }
}
