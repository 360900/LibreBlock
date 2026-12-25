/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.storage

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.BooleanNode
import com.fasterxml.jackson.databind.node.ObjectNode
import kotlin.reflect.KVisibility
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.isAccessible
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.seconds
import de.bixilon.kutil.file.watcher.FileWatcherService
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import org.libreblock.config.SettingsNotices
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.manager.ProfileLayoutMigration
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.test.TestProfile
import org.libreblock.config.profile.test.TestProfileManager
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.singleplayer.SingleplayerProfileManager
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.test.Damages
import org.libreblock.test.FailingDisk
import org.libreblock.test.LogCapture
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.SkipException
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NotDirectoryException
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

@Test(groups = ["profiles"])
class ProfileStorageRecoveryTest {
    private lateinit var previousPath: Path
    private var previousHotReloading = false
    private var previousSaving = false
    private lateinit var temp: Path

    private val testRoot get() = temp.resolve("libreblock/test")
    private val singleplayerRoot get() = temp.resolve("libreblock/singleplayer")

    @BeforeMethod
    fun setup() {
        previousPath = ProfileOptions.path
        previousHotReloading = ProfileOptions.hotReloading
        previousSaving = ProfileOptions.saving
        temp = Files.createTempDirectory("libreblock-profile-storage")
        ProfileOptions.path = temp
        ProfileOptions.hotReloading = false
        ProfileOptions.saving = true
        restart()
    }

    private fun restart() {
        for (name in listOf("known", "waiting")) { // each is shown once, also over several tests
            (SettingsNotices::class.java.getDeclaredField(name).apply { isAccessible = true }.get(SettingsNotices) as MutableCollection<*>).clear()
        }
    }

    @AfterMethod
    fun teardown() {
        if (::temp.isInitialized) {
            flushProfileIO()
            temp.toFile().deleteRecursively()
        }
        ProfileOptions.path = previousPath
        ProfileOptions.hotReloading = previousHotReloading
        ProfileOptions.saving = previousSaving
    }

    private fun write(path: Path, content: String) {
        Files.createDirectories(path.parent)
        Files.write(path, content.encodeNetwork())
    }

    private fun writeBytes(path: Path, content: ByteArray) {
        Files.createDirectories(path.parent)
        Files.write(path, content)
    }

    private fun writeSelected(root: Path, name: String) {
        write(root.resolve(StorageProfileManager.SELECTED), name)
    }

    private fun bytes(path: Path): ByteArray = Files.readAllBytes(path)

    private fun assertBytes(expected: ByteArray, path: Path) {
        assertTrue(bytes(path).contentEquals(expected), "$path changed")
    }

    /** Runs [block] with [directory] listable by nobody; skipped where permissions are not enforced (root). */
    private fun unlisted(directory: Path, block: () -> Unit) {
        val previous = Files.getPosixFilePermissions(directory)
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("-wx------"))
        try {
            if (runCatching { Files.newDirectoryStream(directory).close() }.isSuccess) throw SkipException("Directory permissions are not enforced")
            block()
        } finally {
            Files.setPosixFilePermissions(directory, previous)
        }
    }

    /** Open descriptors of this process on [file]. */
    private fun handles(file: Path): Int {
        val fds = Path.of("/proc/self/fd")
        if (!Files.isDirectory(fds)) throw SkipException("No /proc/self/fd")
        val target = file.toRealPath()
        return Files.list(fds).use { links -> links.toList() }.count { runCatching { Files.readSymbolicLink(it) == target }.getOrDefault(false) }
    }

    private fun flushProfileIO() {
        for (name in listOf("save", "selected")) {
            val method = ProfileIOManager::class.java.getDeclaredMethod(name)
            method.isAccessible = true
            method.invoke(ProfileIOManager)
        }
    }

    private fun flushProfileIOReload() {
        val method = ProfileIOManager::class.java.getDeclaredMethod("reload")
        method.isAccessible = true
        method.invoke(ProfileIOManager)
    }

    fun `loads profiles from an existing directory`() {
        val default = testRoot.resolve("Default.json")
        val work = testRoot.resolve("Work.json")
        write(default, """{"version": 2, "key": 11}""")
        write(work, """{"version": 2, "key": 22}""")
        writeSelected(testRoot, "Work")
        val originalDefault = bytes(default)
        val originalWork = bytes(work)
        val originalSelected = bytes(testRoot.resolve("selected"))

        val manager = TestProfileManager()
        manager.load()

        assertEquals(manager.selected.storage?.name, "Work")
        assertEquals(manager["Default"]!!.key, 11)
        assertEquals(manager["Work"]!!.key, 22)
        flushProfileIO()
        assertBytes(originalDefault, default)
        assertBytes(originalWork, work)
        assertBytes(originalSelected, testRoot.resolve("selected"))
    }

    fun `creates first profile when directory is absent`() {
        assertFalse(Files.exists(testRoot))

        val manager = TestProfileManager()
        manager.load()

        assertTrue(Files.isDirectory(testRoot))
        assertEquals(manager.selected.storage?.name, "Default")
        assertEquals(manager["Default"]!!.key, 1)
        assertFalse(Files.exists(testRoot.resolve("selected")))
        flushProfileIO()
        assertTrue(Files.isRegularFile(testRoot.resolve("Default.json")))
    }

    fun `fails when profile directory cannot be created`() {
        val blocker = temp.resolve("libreblock")
        Files.writeString(blocker, "blocked")
        val manager = TestProfileManager()

        expectThrows(IOException::class.java) { manager.load() }
        flushProfileIO()

        assertFalse(Files.exists(testRoot))
        assertNull(manager["Default"])
        assertTrue(manager.profiles.isEmpty())
        assertEquals(Files.readString(blocker), "blocked")
    }

    fun `fails when profile path is a regular file`() {
        val content = "not a directory".encodeNetwork()
        writeBytes(testRoot, content)
        val manager = TestProfileManager()

        expectThrows(NotDirectoryException::class.java) { manager.load() }
        flushProfileIO()

        assertBytes(content, testRoot)
        assertTrue(Files.isRegularFile(testRoot))
        assertFalse(Files.exists(testRoot.resolve("Default.json")))
        assertFalse(Files.exists(testRoot.resolve(StorageProfileManager.SELECTED)))
        assertNull(manager["Default"])
        assertNull(manager.selected)
        assertTrue(manager.profiles.isEmpty())
    }

    fun `null listing keeps a selected default profile`() {
        val default = testRoot.resolve("Default.json")
        val selected = testRoot.resolve("selected")
        write(default, """{"version": 2, "key": 4242}""")
        writeSelected(testRoot, "Default")
        val originalDefault = bytes(default)
        val originalSelected = bytes(selected)
        assertTrue(Files.isDirectory(testRoot))

        val manager = TestProfileManager()
        unlisted(testRoot) { expectThrows(IOException::class.java) { manager.load() } }
        flushProfileIO()

        assertBytes(originalDefault, default)
        assertBytes(originalSelected, selected)
        assertNull(manager["Default"])
        assertTrue(manager.profiles.isEmpty())
    }

    fun `null listing keeps a selected work profile and the default profile`() {
        val default = testRoot.resolve("Default.json")
        val work = testRoot.resolve("Work.json")
        val selected = testRoot.resolve("selected")
        write(default, """{"version": 2, "key": 4242}""")
        write(work, """{"version": 2, "key": 99}""")
        writeSelected(testRoot, "Work")
        val originalDefault = bytes(default)
        val originalWork = bytes(work)
        val originalSelected = bytes(selected)
        assertTrue(Files.isDirectory(testRoot))

        val manager = TestProfileManager()
        unlisted(testRoot) { expectThrows(IOException::class.java) { manager.load() } }
        flushProfileIO()

        assertBytes(originalDefault, default)
        assertBytes(originalWork, work)
        assertBytes(originalSelected, selected)
        assertNull(manager["Default"])
        assertNull(manager["Work"])
        assertTrue(manager.profiles.isEmpty())
    }

    fun `a profile created in a folder that could not be listed never replaces the one there`() {
        val work = testRoot.resolve("Work.json")
        write(work, """{"version": 2, "key": 99}""")
        write(testRoot.resolve("Gone.json"), """{"version": 2, "key": 98}""")
        writeSelected(testRoot, "Work")
        val before = Files.list(testRoot).use { files -> files.toList().associateWith { bytes(it).toList() } }

        val manager = TestProfileManager()
        unlisted(testRoot) { manager.start() }
        assertEquals(manager.selected.storage?.name, "Default")
        manager.create("Work").key = 5
        manager.selected.key = 6
        manager.delete(manager.create("Gone"))
        manager.saveSelected()
        flushProfileIO()
        assertEquals(Files.list(testRoot).use { files -> files.toList().associateWith { bytes(it).toList() } }, before)

        val next = TestProfileManager() // the next start can list it again
        next.start()
        assertEquals(next["Work"]!!.key, 99)
        next.create("New").key = 7
        flushProfileIO()
        assertTrue(Files.isRegularFile(testRoot.resolve("New.json")))
    }

    fun `empty existing directory creates the default profile`() {
        Files.createDirectories(testRoot)

        val manager = TestProfileManager()
        manager.load()

        assertEquals(manager.selected.storage?.name, "Default")
        assertEquals(manager["Default"]!!.key, 1)
        assertEquals(String(bytes(testRoot.resolve("selected")), Charsets.UTF_8), "Default")
        flushProfileIO()
        assertTrue(Files.isRegularFile(testRoot.resolve("Default.json")))

        val reloaded = TestProfileManager()
        reloaded.load()
        assertEquals(reloaded.selected.storage?.name, "Default")
        assertEquals(reloaded["Default"]!!.key, 1)
    }

    /** Loads the test profile from [content]; the defaults are used and [content] is kept under [kept]. */
    private fun replaced(content: ByteArray, kept: String) {
        val default = testRoot.resolve("Default.json")
        writeBytes(default, content)
        writeSelected(testRoot, "Default")
        val manager = TestProfileManager()

        manager.load()
        flushProfileIO()

        assertEquals(manager.selected.storage?.name, "Default")
        assertEquals(manager["Default"]!!.key, 1)
        assertBytes(content, testRoot.resolve(kept))
        assertTrue(String(bytes(default)).contains("\"key\""))
        assertEquals(String(bytes(testRoot.resolve("selected"))), "Default")
    }

    fun `a damaged profile is kept and replaced by the defaults`() {
        replaced("""{"version": 2, "key": """.encodeNetwork(), "Default.json.corrupt")
        replaced(ByteArray(0), "Default.json.corrupt.1")
        replaced("[]".encodeNetwork(), "Default.json.corrupt.2")
        assertBytes("""{"version": 2, "key": """.encodeNetwork(), testRoot.resolve("Default.json.corrupt"))
    }

    fun `a profile of a newer version is kept and replaced by the defaults`() {
        replaced("""{"version": 99, "key": 7}""".encodeNetwork(), "Default.json.newer")
    }

    fun `the player is told about a damaged profile`() {
        writeBytes(testRoot.resolve("Default.json"), "{".encodeNetwork())
        val shown = ArrayList<SettingsNotices.Notice>()
        TestProfileManager().load()
        SettingsNotices.attach { shown += it }
        try {
            assertTrue(SettingsNotices.Notice(SettingsNotices.BROKEN, "test/Default.json.corrupt") in shown, "$shown")
        } finally {
            SettingsNotices.attach(null)
        }
    }

    fun `a damaged profile that can not be renamed is never overwritten`() {
        val default = testRoot.resolve("Default.json")
        val corrupt = "{".encodeNetwork()
        writeBytes(default, corrupt)
        writeSelected(testRoot, "Default")
        val previous = Files.getPosixFilePermissions(testRoot)
        Files.setPosixFilePermissions(testRoot, PosixFilePermissions.fromString("r-x------"))
        val manager = TestProfileManager()
        try {
            if (Files.isWritable(testRoot)) throw SkipException("Directory permissions are not enforced")
            manager.load()
        } finally {
            Files.setPosixFilePermissions(testRoot, previous)
        }
        manager.selected.key = 5
        flushProfileIO()
        assertBytes(corrupt, default)
        assertEquals(shown().filter { it.detail == "test/Default.json" }.map { it.key }, listOf(SettingsNotices.UNREADABLE)) // nothing was kept
    }

    fun `defaults never take the place of older settings that could not be moved`() {
        write(temp.resolve(ProfileLayoutMigration.MARKER), "{}")
        write(temp.resolve("libreblock/Default/test.json"), """{"version": 2, "key": 123}""")
        fun start(held: Boolean): TestProfileManager {
            StorageProfileManager.unmoved = ProfileLayoutMigration(temp, listOf(TestProfile.identifier), pause = {}) { from, to ->
                if (held && from.endsWith("Default/test.json")) throw IOException("busy")
                if (to == null) Files.delete(from) else Files.move(from, to)
            }.migrate()
            return TestProfileManager().apply { load() }
        }
        try {
            start(held = true).selected.key = 999
            flushProfileIO()
            assertFalse(Files.exists(testRoot.resolve("Default.json")))
            assertEquals(shown().map { it.key }, listOf(SettingsNotices.UNMOVED))

            val manager = start(held = false)
            assertEquals(manager.selected.key, 123)
            manager.selected.key = 124
            flushProfileIO()
            assertTrue("124" in String(bytes(testRoot.resolve("Default.json"))))
        } finally {
            StorageProfileManager.unmoved = emptySet()
        }
    }

    fun `a file of the old layout that looks like a profile is not loaded while it can not be moved`() {
        val file = testRoot.resolve("Other.json")
        write(file, """{"version": 1, "key_old": 5}""")
        StorageProfileManager.unmoved = setOf(file)
        try {
            val manager = TestProfileManager().apply { load() }
            assertNull(manager["Other"])
            flushProfileIO()
            assertBytes("""{"version": 1, "key_old": 5}""".encodeNetwork(), file)
        } finally {
            StorageProfileManager.unmoved = emptySet()
        }
    }

    private fun shown(): List<SettingsNotices.Notice> {
        val shown = ArrayList<SettingsNotices.Notice>()
        SettingsNotices.attach { shown += it }
        SettingsNotices.attach(null)
        return shown
    }

    fun `a healthy profile that can not be read stays where it is`() {
        val file = testRoot.resolve("Closed.json")
        write(file, """{"version": 2, "key": 11}""")
        writeSelected(testRoot, "Closed")
        val healthy = bytes(file)
        val previous = Files.getPosixFilePermissions(file)
        Files.setPosixFilePermissions(file, emptySet())
        if (Files.isReadable(file)) throw SkipException("File permissions are not enforced")
        val manager = TestProfileManager()
        manager.load()
        manager.selected.key = 5
        flushProfileIO()
        Files.setPosixFilePermissions(file, previous)
        assertBytes(healthy, file)
        assertFalse(Files.exists(testRoot.resolve("Closed.json.corrupt")))
        assertTrue(SettingsNotices.Notice(SettingsNotices.UNREADABLE, "test/Closed.json") in shown())

        // once it can be read again, its values are back and changes are saved
        ProfileIOManager.reload(manager.selected.storage as FileStorage)
        flushProfileIOReload()
        assertEquals(manager.selected.key, 11)
        manager.selected.key = 12
        flushProfileIO()
        assertEquals(TestProfileManager().apply { load() }.selected.key, 12)
    }

    fun `the name of the selected profile can not be read`() {
        write(testRoot.resolve("Default.json"), """{"version": 2, "key": 11}""")
        writeSelected(testRoot, "Default")
        val selected = testRoot.resolve("selected")
        Files.setPosixFilePermissions(selected, emptySet())
        if (Files.isReadable(selected)) throw SkipException("File permissions are not enforced")
        assertEquals(TestProfileManager().apply { load() }.selected.key, 11)
    }

    fun `a profile deleted after its save failed does not stop the other saves`() {
        val manager = TestProfileManager()
        manager.load()
        val other = manager.create("Other")
        flushProfileIO()
        other.key = 5
        FailingDisk(temp).use { it.left = 3; flushProfileIO() }
        manager.delete(other)
        val delete = ProfileIOManager::class.java.getDeclaredMethod("delete").apply { isAccessible = true }
        delete.invoke(ProfileIOManager)

        manager.selected.key = 6
        flushProfileIO()
        assertFalse(Files.exists(testRoot.resolve("Other.json")))
        assertEquals(TestProfileManager().apply { load() }.selected.key, 6)
    }

    fun `a profile deleted right before the end is gone`() {
        val manager = TestProfileManager()
        manager.load()
        val other = manager.create("Other")
        flushProfileIO()
        assertTrue(Files.exists(testRoot.resolve("Other.json")))
        manager.delete(other)
        ProfileIOManager.flush()
        assertFalse(Files.exists(testRoot.resolve("Other.json")))
    }

    fun `a profile that could not be saved is saved with the next change and at exit`() {
        val manager = TestProfileManager()
        manager.load()
        flushProfileIO()
        val default = testRoot.resolve("Default.json")
        manager.selected.key = 5
        FailingDisk(temp).use { it.left = 3; flushProfileIO() }
        assertFalse(String(bytes(default)).contains("5"))

        manager.selected.key = 6
        flushProfileIO()
        assertEquals(TestProfileManager().apply { load() }.selected.key, 6)

        manager.selected.key = 7
        FailingDisk(temp).use { it.left = 3; flushProfileIO() }
        ProfileIOManager.flush()
        assertEquals(TestProfileManager().apply { load() }.selected.key, 7)
    }

    fun `reload closes stream when profile json is malformed and keeps the loaded profile`() {
        val default = testRoot.resolve("Default.json")
        write(default, """{"version": 2, "key": 11}""")
        val manager = TestProfileManager()
        manager.load()
        val profile = manager["Default"]!!
        val storage = profile.storage as FileStorage
        val corrupt = """{"version": 2, "key": """.encodeNetwork()
        writeBytes(default, corrupt)

        ProfileIOManager.reload(storage)
        flushProfileIOReload()

        assertEquals(handles(default), 0, "Profile stream was not closed after parse failure")
        assertEquals(profile.key, 11)
        assertBytes(corrupt, default)
    }

    fun `reload closes stream and updates the profile for valid json`() {
        val default = testRoot.resolve("Default.json")
        write(default, """{"version": 2, "key": 11}""")
        val manager = TestProfileManager()
        manager.load()
        val profile = manager["Default"]!!
        val storage = profile.storage as FileStorage
        write(default, """{"version": 2, "key": 42}""")

        ProfileIOManager.reload(storage)
        flushProfileIOReload()

        assertEquals(handles(default), 0, "Profile stream was not closed after reload")
        assertEquals(profile.key, 42)
    }

    fun `moves a corrupt singleplayer profile aside and recovers`() {
        val default = singleplayerRoot.resolve("Default.json")
        val selected = singleplayerRoot.resolve("selected")
        val corrupt = """{"version": 1, "worlds": [""".encodeNetwork()
        writeBytes(default, corrupt)
        writeSelected(singleplayerRoot, "Default")
        val originalSelected = bytes(selected)

        val manager = SingleplayerProfileManager()
        manager.load()

        assertEquals(manager.selected.storage?.name, "Default")
        assertTrue(manager.profiles.containsKey("Default"))
        assertBytes(corrupt, singleplayerRoot.resolve("Default.json.corrupt"))
        flushProfileIO()
        assertTrue(Files.isRegularFile(default))
        assertFalse(bytes(default).contentEquals(corrupt))
        assertBytes(originalSelected, selected)
    }

    fun `a save leaves the unfinished file of a second client alone`() {
        val other = testRoot.resolve("Default.json.tmp")
        write(other, "other")
        TestProfileManager().load()
        flushProfileIO()
        assertEquals(Files.readString(other), "other")
        assertTrue(Files.isRegularFile(testRoot.resolve("Default.json")))
    }

    fun `an earlier kept file is not replaced`() {
        val default = singleplayerRoot.resolve("Default.json")
        val corrupt = """{"version": 1, "worlds": [""".encodeNetwork()
        writeBytes(default, corrupt)
        writeSelected(singleplayerRoot, "Default")
        val quarantine = singleplayerRoot.resolve("Default.json.corrupt")
        Files.createDirectories(quarantine)
        Files.writeString(quarantine.resolve("keep"), "keep")

        SingleplayerProfileManager().load()
        flushProfileIO()

        assertBytes(corrupt, singleplayerRoot.resolve("Default.json.corrupt.1"))
        assertEquals(Files.readString(quarantine.resolve("keep")), "keep")
    }

    fun `a change during the first launch is picked up`() {
        ProfileOptions.hotReloading = true
        DefaultThreadPool += { runCatching { FileWatcherService.start() } }
        val manager = TestProfileManager()
        manager.load()
        flushProfileIO()
        val file = testRoot.resolve("Default.json")
        assertTrue(Files.isRegularFile(file))
        val start = TimeSource.Monotonic.markNow()
        while (manager.selected.key != 42 && start.elapsedNow() < 20.seconds) {
            write(file, """{"version": 2, "key": 42}""")
            Thread.sleep(200)
            flushProfileIOReload()
        }
        assertEquals(manager.selected.key, 42)
    }

    fun `own saves are not reloaded and never hide a later change`() {
        val manager = TestProfileManager()
        manager.load()
        val profile = manager.selected
        val storage = profile.storage as FileStorage
        profile.key = 5
        flushProfileIO()
        profile.key = 6
        flushProfileIO()
        ProfileIOManager.reload(storage) // one event for both saves
        flushProfileIOReload()
        assertEquals(profile.key, 6)
        write(testRoot.resolve("Default.json"), """{"version": 2, "key": 42}""")
        ProfileIOManager.reload(storage)
        flushProfileIOReload()
        assertEquals(profile.key, 42)
    }

    fun `a reload during saves never brings back an older value`() {
        val manager = TestProfileManager()
        manager.load()
        val profile = manager.selected
        val storage = profile.storage as FileStorage
        var lost = 0
        val saves = Thread {
            for (key in 1..200) {
                profile.key = key
                storage.invalid = true
                manager.save(profile)
                if (profile.key != key) lost++
            }
        }
        saves.start()
        while (saves.isAlive) {
            ProfileIOManager.reload(storage)
            flushProfileIOReload()
        }
        saves.join()
        assertEquals(lost, 0)
        assertEquals(profile.key, 200)
    }

    fun `a file with a value that is left out is kept`() {
        val default = testRoot.resolve("Default.json")
        val damaged = """{"version": 2, "key": {"a": 1}, "config": {"normal": "abc"}}""".encodeNetwork()
        writeBytes(default, damaged)
        writeSelected(testRoot, "Default")
        val manager = TestProfileManager()
        manager.load()
        assertEquals(manager.selected.config.normal, "abc")
        manager.selected.key = 5
        flushProfileIO()
        assertBytes(damaged, testRoot.resolve("Default.json.corrupt"))
        assertEquals(shown().map { it.detail }, listOf("test/Default.json.corrupt"))
        assertEquals(TestProfileManager().apply { load() }.selected.key, 5)
    }

    fun `a world entry that is left out is kept with the file`() {
        val default = singleplayerRoot.resolve("Default.json")
        val damaged = """{"version": 1, "worlds": [5, {"id": "00000000-0000-3000-8000-000000000001", "name": "Here"}]}""".encodeNetwork()
        writeBytes(default, damaged)
        writeSelected(singleplayerRoot, "Default")
        val manager = SingleplayerProfileManager()
        manager.load()
        assertEquals(manager.selected.worlds.map { it.name }, listOf("Here"))
        flushProfileIO()
        assertBytes(damaged, singleplayerRoot.resolve("Default.json.corrupt"))
        assertEquals(shown().map { it.detail }, listOf("singleplayer/Default.json.corrupt"))
        restart()
        assertEquals(SingleplayerProfileManager().apply { load() }.selected.worlds.map { it.name }, listOf("Here"))
        assertEquals(shown(), emptyList<Any>())
    }

    fun `a file with a left out value that can not be kept is not saved`() {
        val default = testRoot.resolve("Default.json")
        val damaged = """{"version": 2, "key": {"a": 1}}""".encodeNetwork()
        writeBytes(default, damaged)
        writeSelected(testRoot, "Default")
        val previous = Files.getPosixFilePermissions(testRoot)
        Files.setPosixFilePermissions(testRoot, PosixFilePermissions.fromString("r-x------"))
        val manager = TestProfileManager()
        try {
            if (Files.isWritable(testRoot)) throw SkipException("Directory permissions are not enforced")
            manager.load()
            ProfileIOManager.reload(manager.selected.storage as FileStorage)
            flushProfileIOReload()
        } finally {
            Files.setPosixFilePermissions(testRoot, previous)
        }
        manager.selected.key = 5
        flushProfileIO()
        assertBytes(damaged, default)
        assertEquals(shown(), listOf(SettingsNotices.Notice(SettingsNotices.UNREADABLE, "test/Default.json")))
    }

    fun `an edit that can not be read is kept by the next save`() {
        val default = testRoot.resolve("Default.json")
        write(default, """{"version": 2, "key": 11}""")
        writeSelected(testRoot, "Default")
        val manager = TestProfileManager()
        manager.load()
        val edit = """{"version": 2, "key": 12,,}""".encodeNetwork()
        writeBytes(default, edit)
        ProfileIOManager.reload(manager.selected.storage as FileStorage)
        flushProfileIOReload()
        assertFalse(Files.exists(testRoot.resolve("Default.json.corrupt"))) // may be half written
        manager.selected.key = 13
        flushProfileIO()
        assertBytes(edit, testRoot.resolve("Default.json.corrupt"))
        assertEquals(shown().map { it.detail }, listOf("test/Default.json.corrupt"))
        assertEquals(TestProfileManager().apply { load() }.selected.key, 13)
    }

    fun `a read-only profile and a linked one stay what they are`() {
        val default = testRoot.resolve("Default.json")
        val target = temp.resolve("mine.json")
        write(target, """{"version": 2, "key": 11}""")
        Files.createDirectories(testRoot)
        Files.createSymbolicLink(default, target)
        writeSelected(testRoot, "Default")
        val manager = TestProfileManager()
        manager.load()
        manager.selected.key = 12
        flushProfileIO()
        assertTrue(Files.isSymbolicLink(default))
        val before = bytes(target)
        assertTrue(String(before).contains("12"))
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("r--------"))
        if (Files.isWritable(target)) throw SkipException("File permissions are not enforced")
        manager.selected.key = 13
        flushProfileIO()
        assertBytes(before, target)
        assertEquals(shown().map { it.key }, listOf(SettingsNotices.DENIED))
    }

    fun `a value that is left out is reported once`() {
        val default = testRoot.resolve("Default.json")
        write(default, """{"version": 2, "key": {"a": 1}, "config": {"normal": "abc"}}""")
        writeSelected(testRoot, "Default")
        val manager = TestProfileManager().apply { load() }
        flushProfileIO()
        assertEquals(shown().map { it.detail }, listOf("test/Default.json.corrupt"))
        restart()
        assertEquals(TestProfileManager().apply { load() }.selected.config.normal, "abc")
        assertEquals(shown(), emptyList<Any>())

        // and the same for an edit while the client runs
        write(default, """{"version": 2, "key": {"b": 1}, "config": {"normal": "def"}}""")
        ProfileIOManager.reload(manager.selected.storage as FileStorage)
        flushProfileIOReload()
        flushProfileIO()
        assertEquals(manager.selected.config.normal, "def")
        assertEquals(shown().map { it.detail }, listOf("test/Default.json.corrupt.1"))
        restart()
        TestProfileManager().load()
        assertEquals(shown(), emptyList<Any>())
    }

    fun `an edit that was undone is not kept`() {
        val default = testRoot.resolve("Default.json")
        val manager = TestProfileManager().apply { load() }
        val storage = manager.selected.storage as FileStorage
        manager.selected.key = 11
        flushProfileIO()
        val saved = bytes(default)
        for (content in listOf("{,".encodeNetwork(), saved)) {
            writeBytes(default, content)
            ProfileIOManager.reload(storage)
            flushProfileIOReload()
        }
        manager.selected.key = 12
        flushProfileIO()
        assertEquals(shown(), emptyList<Any>())
        assertEquals(FailingDisk.names(testRoot), listOf("Default.json"))
        assertEquals(TestProfileManager().apply { load() }.selected.key, 12)
    }

    fun `a locked file whose edit was undone takes the changes made since`() {
        val default = testRoot.resolve("Default.json")
        val manager = TestProfileManager().apply { load() }
        val storage = manager.selected.storage as FileStorage
        flushProfileIO()
        val saved = bytes(default)
        writeBytes(default, "{,".encodeNetwork())
        ProfileIOManager.reload(storage)
        flushProfileIOReload()
        val previous = Files.getPosixFilePermissions(testRoot)
        Files.setPosixFilePermissions(testRoot, PosixFilePermissions.fromString("r-x------"))
        try {
            if (Files.isWritable(testRoot)) throw SkipException("Directory permissions are not enforced")
            manager.selected.key = 12
            flushProfileIO()
        } finally {
            Files.setPosixFilePermissions(testRoot, previous)
        }
        assertTrue(storage.locked)
        writeBytes(default, saved)
        ProfileIOManager.reload(storage)
        flushProfileIOReload()
        flushProfileIO()
        assertEquals(TestProfileManager().apply { load() }.selected.key, 12)
    }

    fun `the log never quotes a damaged profile`() {
        val default = testRoot.resolve("Default.json")
        writeSelected(testRoot, "Default")
        val warnings = LogCapture.warnings {
            for (content in listOf("""{"version": 2, "key": secret}""", """{"version": 2, "key": "secret"}""", """{"version": "secret"}""")) {
                write(default, content)
                val manager = TestProfileManager().apply { load() }
                write(default, content)
                ProfileIOManager.reload(manager.selected.storage as FileStorage)
                flushProfileIOReload()
            }
        }
        assertTrue(warnings.any { "JsonParseException at line 1, column" in it }, "$warnings")
        assertFalse(warnings.any { "secret" in it }, "$warnings")
    }

    fun `a profile cut off while it was written in place is read from the unfinished file`() {
        val default = testRoot.resolve("Default.json")
        val manager = TestProfileManager().apply { load() }
        flushProfileIO()
        manager.selected.key = 12345
        FailingDisk(temp).use {
            it.mounted = default
            it.killed = default
            flushProfileIO()
        }
        assertTrue(Files.exists(testRoot.resolve("Default.json.unsaved")))
        restart()
        assertEquals(TestProfileManager().apply { load() }.selected.key, 12345)
        assertEquals(shown(), emptyList<Any>())

        Files.move(default, testRoot.resolve("Default.json.unsaved")) // killed between the two steps of a plain move
        assertEquals(TestProfileManager().apply { load() }.selected.key, 12345)
    }

    fun `a read-only folder on a full disk keeps the saved profile`() {
        val default = testRoot.resolve("Default.json")
        val manager = TestProfileManager().apply { load() }
        flushProfileIO()
        val saved = bytes(default)
        val previous = Files.getPosixFilePermissions(testRoot)
        Files.setPosixFilePermissions(testRoot, PosixFilePermissions.fromString("r-x------"))
        try {
            if (Files.isWritable(testRoot)) throw SkipException("Directory permissions are not enforced")
            manager.selected.key = 1234567
            FailingDisk(temp).use { it.left = 2; flushProfileIO() }
            assertBytes(saved, default)
            assertEquals(shown().map { it.key }, listOf(SettingsNotices.NOT_SAVED))
            ProfileIOManager.flush() // there is space again
        } finally {
            Files.setPosixFilePermissions(testRoot, previous)
        }
        assertEquals(TestProfileManager().apply { load() }.selected.key, 1234567)
    }

    private fun permissions(path: Path) = PosixFilePermissions.toString(Files.getPosixFilePermissions(path))

    fun `a profile stays closed to other users`() {
        val default = testRoot.resolve("Default.json")
        val manager = TestProfileManager().apply { load() }
        flushProfileIO()
        Files.setPosixFilePermissions(default, PosixFilePermissions.fromString("rw-------"))
        manager.selected.key = 5
        flushProfileIO()
        assertEquals(permissions(default), "rw-------")

        write(default, "{")
        TestProfileManager().load()
        flushProfileIO()
        assertEquals(permissions(testRoot.resolve("Default.json.corrupt")), "rw-------")
        assertEquals(permissions(default), "rw-------")
    }

    fun `new accounts are closed to other users`() {
        val name = "ClosedToOthers"
        val profile = AccountProfileManager.create(name)
        try {
            flushProfileIO()
            assertEquals(permissions(temp.resolve("libreblock/account/$name.json")), "rw-------")
        } finally {
            AccountProfileManager.profiles.remove(name)
            profile.storage = null
        }
    }

    private fun delete() = ProfileIOManager::class.java.getDeclaredMethod("delete").apply { isAccessible = true }.invoke(ProfileIOManager)

    fun `a deleted profile does not come back from its unfinished file`() {
        val manager = TestProfileManager().apply { load() }
        val other = manager.create("Other")
        flushProfileIO()
        write(testRoot.resolve("Other.json.unsaved"), """{"version": 2, "key": 5}""")
        manager.delete(other)
        delete()
        assertNull(TestProfileManager().apply { load() }["Other"])
        assertEquals(FailingDisk.names(testRoot).filter { it.startsWith("Other") }, emptyList<String>())
    }

    private fun secrets() = object : StorageProfileManager<TestProfile>() {
        override val latestVersion get() = 2
        override val type get() = TestProfile
        override val private get() = true
    }

    fun `a file with secrets that is open to others is closed at the start and at every save`() {
        val default = testRoot.resolve("Default.json")
        val open = PosixFilePermissions.fromString("rw-r--r--")
        write(default, """{"version": 2, "key": 11}""")
        write(testRoot.resolve("Default.json.corrupt"), "{")
        for (file in listOf(default, testRoot.resolve("Default.json.corrupt"))) Files.setPosixFilePermissions(file, open)
        val manager = secrets().apply { load() }
        assertEquals(permissions(default), "rw-------")
        assertEquals(permissions(testRoot.resolve("Default.json.corrupt")), "rw-------")
        Files.setPosixFilePermissions(default, open)
        manager.selected.key = 5
        flushProfileIO()
        assertEquals(permissions(default), "rw-------")
    }

    fun `one damaged copy of a file with secrets is kept, the newest`() {
        val default = testRoot.resolve("Default.json")
        fun copies() = Files.list(testRoot).use { it.toList() }.filter { ".corrupt" in "$it" }
        for (content in listOf("{,", "{,,", """{"version": 2, "key": {"a": 1}}""", """{"version": 2, "key": {"b": 1}}""")) {
            write(default, content)
            Files.setPosixFilePermissions(default, PosixFilePermissions.fromString("rw-r--r--"))
            secrets().load()
            flushProfileIO()
            assertEquals(copies().map { Files.readString(it) }, listOf(content))
            assertEquals(copies().map(::permissions), listOf("rw-------"))
        }
    }

    /** Reloads the file of [manager] while the disk can not read it. */
    private fun unreadable(manager: TestProfileManager) {
        val default = testRoot.resolve("Default.json")
        val previous = Files.getPosixFilePermissions(default)
        Files.setPosixFilePermissions(default, emptySet())
        try {
            if (Files.isReadable(default)) throw SkipException("File permissions are not enforced")
            ProfileIOManager.reload(manager.selected.storage as FileStorage)
            flushProfileIOReload()
        } finally {
            Files.setPosixFilePermissions(default, previous)
        }
    }

    fun `a healthy file that was held during a reload is not kept as damaged`() {
        val default = testRoot.resolve("Default.json")
        write(default, """{"version": 2, "key": 11}""")
        writeSelected(testRoot, "Default")
        val manager = TestProfileManager().apply { load() }
        for (key in 12..13) { // as it was loaded, and as it was saved
            unreadable(manager)
            manager.selected.key = key
            flushProfileIO()
            assertEquals(TestProfileManager().apply { load() }.selected.key, key)
        }

        write(default, """{"version": 2, "key": 42, "config": {"normal": "edited"}}""")
        unreadable(manager)
        manager.selected.key = 14
        flushProfileIO()
        assertEquals(manager.selected.config.normal, "edited")
        assertEquals(TestProfileManager().apply { load() }.selected.key, 42)

        assertEquals(shown(), emptyList<Any>())
        assertEquals(FailingDisk.names(testRoot), listOf("Default.json", "selected"))

        writeBytes(default, "{,".encodeNetwork())
        unreadable(manager)
        manager.selected.key = 15
        flushProfileIO()
        assertBytes("{,".encodeNetwork(), testRoot.resolve("Default.json.corrupt"))
        assertEquals(TestProfileManager().apply { load() }.selected.key, 15)
    }

    fun `a file the disk still can not read is not replaced`() {
        val default = testRoot.resolve("Default.json")
        write(default, """{"version": 2, "key": 11}""")
        writeSelected(testRoot, "Default")
        val healthy = bytes(default)
        val previous = Files.getPosixFilePermissions(default)
        Files.setPosixFilePermissions(default, PosixFilePermissions.fromString("-w-------"))
        val manager = try {
            if (Files.isReadable(default)) throw SkipException("File permissions are not enforced")
            TestProfileManager().apply { load(); selected.key = 5; flushProfileIO() }
        } finally {
            Files.setPosixFilePermissions(default, previous)
        }
        assertBytes(healthy, default)
        manager.selected.key = 6
        flushProfileIO() // the first save that can read it takes what is there
        assertEquals(manager.selected.key, 11)
        manager.selected.key = 7
        flushProfileIO()
        assertEquals(TestProfileManager().apply { load() }.selected.key, 7)
        assertEquals(FailingDisk.names(testRoot), listOf("Default.json", "selected"))
    }

    fun `a selected name that can not be saved does not stop the start`() {
        write(testRoot.resolve("Default.json"), """{"version": 2, "key": 11}""")
        Files.createDirectories(testRoot.resolve("selected").resolve("inner"))
        assertEquals(TestProfileManager().apply { load() }.selected.key, 11)
        assertTrue(Files.isDirectory(testRoot.resolve("selected").resolve("inner")))
    }

    fun `a version above every number is a newer one, one below zero is damaged`() {
        val file = testRoot.resolve("Default.json")
        for ((version, kept) in mapOf("999999999999" to "Default.json.newer", "-999999999999" to "Default.json.corrupt", "-5" to "Default.json.corrupt.1")) {
            val content = """{"version": $version, "key": 11}"""
            write(file, content)
            val manager = TestProfileManager().apply { load() }
            flushProfileIO()
            assertEquals(Files.readString(testRoot.resolve(kept)), content)
            assertEquals(manager.selected.key, TestProfile(null).key)
        }
    }

    private fun assertDefaults(manager: TestProfileManager) {
        assertEquals(manager.profiles.keys.toSet(), setOf("Default"))
        manager.selected.key = 5
        flushProfileIO()
        assertTrue(SettingsNotices.Notice(SettingsNotices.UNREADABLE, "test") in shown())
    }

    fun `the client starts with defaults when the settings folder is a file`() {
        writeBytes(testRoot, byteArrayOf(1))
        assertDefaults(TestProfileManager().apply { start() })
        assertBytes(byteArrayOf(1), testRoot)
    }

    fun `the client starts with defaults when the settings folder can not be listed`() {
        write(testRoot.resolve("Default.json"), """{"version": 2, "key": 11}""")
        val before = bytes(testRoot.resolve("Default.json"))
        unlisted(testRoot) { assertDefaults(TestProfileManager().apply { start() }) }
        assertBytes(before, testRoot.resolve("Default.json"))
    }

    private fun values(node: JsonNode, path: List<Any> = emptyList()): List<List<Any>> = (if (path.isEmpty()) emptyList() else listOf(path)) + when (node) {
        is ObjectNode -> node.fieldNames().asSequence().toList().flatMap { values(node[it], path + it) }
        is ArrayNode -> (0 until node.size()).flatMap { values(node[it], path + it) }
        else -> emptyList()
    }

    private fun ObjectNode.with(path: List<Any>, value: JsonNode): ObjectNode {
        val copy = deepCopy()
        val parent = path.dropLast(1).fold<Any, JsonNode>(copy) { node, key -> if (key is Int) node[key] else node[key as String] }
        when (val key = path.last()) {
            is Int -> (parent as ArrayNode).set(key, value)
            else -> (parent as ObjectNode).replace(key as String, value)
        }
        return copy
    }

    /** The properties below [value] that are null and never may be. */
    private fun missing(value: Any, path: String = ""): List<String> = value::class.memberProperties.filter { it.visibility == KVisibility.PUBLIC }.flatMap { property ->
        val inner = try {
            property.getter.apply { isAccessible = true }.call(value)
        } catch (_: Exception) {
            return@flatMap emptyList()
        }
        when {
            inner == null -> if (property.returnType.isMarkedNullable) emptyList() else listOf("$path.${property.name}")
            inner is Collection<*> -> if (null in inner) listOf("$path.${property.name}[]") else emptyList()
            inner is Map<*, *> -> if (inner.values.any { it == null }) listOf("$path.${property.name}{}") else emptyList()
            property.name == "profile" || !inner::class.java.name.startsWith("org.libreblock.config.profile.profiles.") -> emptyList()
            else -> missing(inner, "$path.${property.name}")
        }
    }

    private fun flipped(node: JsonNode): JsonNode = when (node) {
        is ObjectNode -> node.apply { for (name in fieldNames().asSequence().toList()) replace(name, flipped(node[name])) }
        is BooleanNode -> BooleanNode.valueOf(!node.booleanValue())
        else -> node
    }

    /** Where the values of [a] and [b] differ. */
    private fun differences(a: JsonNode?, b: JsonNode?, path: List<Any> = emptyList()): List<List<Any>> = when {
        a == b -> emptyList()
        a is ObjectNode && b is ObjectNode -> (a.fieldNames().asSequence() + b.fieldNames().asSequence()).toSet().flatMap { differences(a[it], b[it], path + it) }
        else -> listOf(path)
    }

    /** What a damage at [path] may change: an entry of a list or a key binding is read as a whole. */
    private fun scope(path: List<Any>) = when {
        path.first() == "bindings" -> path.take(2)
        path.any { it is Int } -> path.takeWhile { it !is Int }
        else -> path
    }

    fun `a value of another type only loses itself`() {
        val others = listOf("null", "true", "-1", "1e300", "123456789012345678901234567890", "\"\"", "\"x\"", "[]", "[[]]", "{}", "{\"a\": [1]}", "[null]", "{\"a\": null}").map(Jackson.MAPPER::readTree)
        val failed = LinkedHashSet<String>()
        fun <P : Profile> test(manager: StorageProfileManager<P>) {
            fun storage() = FileStorage("Types", manager, testRoot.resolve("Types.json").toFile()).apply { locked = true }
            val healthy = (flipped(Jackson.MAPPER.valueToTree(manager.type.create(null))) as ObjectNode).put("version", manager.latestVersion)
            val loaded = manager.load(storage(), healthy.deepCopy())
            val optional = missing(loaded).toSet()
            val expected = Jackson.MAPPER.valueToTree<JsonNode>(loaded)
            for (path in values(healthy)) for (other in others) {
                if (path == listOf("version")) continue
                try {
                    val profile = manager.load(storage(), healthy.with(path, other))
                    (missing(profile) - optional).forEach { failed += "${manager.identifier} $path = $other: $it is missing" }
                    val lost = differences(expected, Jackson.MAPPER.valueToTree(profile)).filter { it.take(scope(path).size) != scope(path) }
                    if (lost.isNotEmpty()) failed += "${manager.identifier} $path = $other: loses $lost"
                } catch (error: Throwable) {
                    failed += "${manager.identifier} $path = $other: $error"
                }
            }
        }
        for (manager in ProfileManagers) test(manager)
        assertEquals(failed.joinToString("\n"), "")
    }

    fun `damaged profiles and names never stop the start`() {
        for (name in listOf("Default.json", "selected")) for (damage in Damages(26L).all(25)) {
            testRoot.toFile().deleteRecursively()
            restart()
            write(testRoot.resolve("Default.json"), """{"version": 2, "key": 11, "config": {"key2": "a"}}""")
            write(testRoot.resolve("Work.json"), """{"version": 2, "key": 12}""")
            writeSelected(testRoot, "Default")
            val file = testRoot.resolve(name)
            damage.apply(file)
            val before = if (Files.isRegularFile(file)) bytes(file).toList() else null
            val manager = TestProfileManager().apply { start() }
            manager.selected.key = 13
            flushProfileIO()
            assertEquals(manager["Work"]?.key, 12, "$name: ${damage.name}")
            if (before == null || !damage.total || name == "selected") continue
            assertTrue(Files.list(testRoot).use { it.toList() }.any { Files.isRegularFile(it) && bytes(it).toList() == before }, "$name: ${damage.name}")
        }
    }
}
