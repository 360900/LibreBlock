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

import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.seconds
import de.bixilon.kutil.file.watcher.FileWatcherService
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import com.fasterxml.jackson.core.JsonParseException
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.test.TestProfileManager
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.singleplayer.SingleplayerProfileManager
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

    fun `corrupt json fails without replacing the original profile`() {
        val default = testRoot.resolve("Default.json")
        val selected = testRoot.resolve("selected")
        val corrupt = """{"version": 2, "key": """.encodeNetwork()
        writeBytes(default, corrupt)
        writeSelected(testRoot, "Default")
        val originalSelected = bytes(selected)
        val manager = TestProfileManager()

        expectThrows(IOException::class.java) { manager.load() }
        flushProfileIO()

        assertBytes(corrupt, default)
        assertBytes(originalSelected, selected)
        assertNull(manager["Default"])
        assertTrue(manager.profiles.isEmpty())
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

    fun `failed singleplayer quarantine does not replace the original profile`() {
        val default = singleplayerRoot.resolve("Default.json")
        val selected = singleplayerRoot.resolve("selected")
        val corrupt = """{"version": 1, "worlds": [""".encodeNetwork()
        writeBytes(default, corrupt)
        writeSelected(singleplayerRoot, "Default")
        val originalSelected = bytes(selected)
        val quarantine = singleplayerRoot.resolve("Default.json.corrupt")
        Files.createDirectories(quarantine)
        Files.writeString(quarantine.resolve("keep"), "keep")
        val manager = SingleplayerProfileManager()

        expectThrows(JsonParseException::class.java) { manager.load() }
        flushProfileIO()

        assertBytes(corrupt, default)
        assertBytes(originalSelected, selected)
        assertTrue(Files.isDirectory(quarantine))
        assertEquals(Files.readString(quarantine.resolve("keep")), "keep")
        assertNull(manager["Default"])
        assertTrue(manager.profiles.isEmpty())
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
}
