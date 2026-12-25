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

package org.libreblock.config.profile.manager

import org.libreblock.config.KeptFiles
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.gui.eros.crash.CrashReportState
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.expectThrows
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileAttribute

/** The client starts whatever is in place of the settings folders; any other failure is thrown to the boot task, which reports it as a startup crash, instead of opening the old crash window. */
@Test(groups = ["profiles"])
class ProfileManagersTest {
    private lateinit var previousPath: Path
    private var previousHotReloading = false
    private var previousSaving = false
    private lateinit var temp: Path
    private val before = ArrayList<() -> Unit>()

    /** What [manager] has now, put back by [teardown]: the other tests use it. */
    private fun <P : Profile> remember(manager: StorageProfileManager<P>) {
        val profiles = manager.profiles.toMap()
        val selected: P? = manager.selected
        val unlisted = StorageProfileManager::class.java.getDeclaredField("unlisted").apply { isAccessible = true }
        val root = StorageProfileManager::class.java.getDeclaredField("root").apply { isAccessible = true }
        val (previousRoot, previousUnlisted) = Pair(root.get(manager), unlisted.get(manager))
        before += {
            manager.profiles.clear()
            for ((name, profile) in profiles) manager.profiles[name] = profile
            @Suppress("UNCHECKED_CAST")
            runCatching { manager.selected = selected as P } // observers can not take the null of managers that were never loaded
            root.set(manager, previousRoot)
            unlisted.set(manager, previousUnlisted)
        }
    }

    @BeforeMethod
    fun setup() {
        previousPath = ProfileOptions.path
        previousHotReloading = ProfileOptions.hotReloading
        previousSaving = ProfileOptions.saving
        before.clear()
        for (manager in ProfileManagers) remember(manager)
        val levels = Log::class.java.getDeclaredField("levels").apply { isAccessible = true }
        levels.get(Log).let { before += { levels.set(Log, it) } }
        temp = Files.createTempDirectory("libreblock-profile-managers")
        ProfileOptions.path = temp
        ProfileOptions.hotReloading = false
        ProfileOptions.saving = false
    }

    @AfterMethod
    fun teardown() {
        before.forEach { it() }
        ProfileOptions.path = previousPath
        ProfileOptions.hotReloading = previousHotReloading
        ProfileOptions.saving = previousSaving
        temp.toFile().deleteRecursively()
    }

    fun `files in place of the settings folders do not stop the start`() {
        val files = ProfileManagers.map { temp.resolve(it.identifier.namespace) }.toSet()
        for (file in files) Files.writeString(file, "mine")

        ProfileManagers.load(null) {}

        assertFalse(CrashReportState.crashed)
        for (manager in ProfileManagers) {
            val storage = manager.selected.storage
            assertEquals(storage?.name, StorageProfileManager.DEFAULT_NAME, "${manager.identifier}")
            assertSame(manager[StorageProfileManager.DEFAULT_NAME], manager.selected)
        }
        for (file in files) assertEquals(Files.readString(file), "mine")
        assertEquals(Files.list(temp).use { it.toList() }.toSet(), files)

        // the log follows the settings also when they are defaults
        val levels = OtherProfileManager.selected.log.levels
        levels[LogMessageType.GENERAL] = LogLevels.VERBOSE
        assertSame(Log::class.java.getDeclaredField("levels").apply { isAccessible = true }.get(Log), levels)
    }

    fun `a failure that is not about files is thrown without the crash window`() {
        for (manager in ProfileManagers) {
            val folder = temp.resolve(manager.identifier.namespace).resolve(manager.identifier.path)
            Files.createDirectories(folder.parent)
            if (manager === OtherProfileManager) Files.createDirectory(folder) else Files.writeString(folder, "mine")
        }
        val disk = KeptFiles.disk
        KeptFiles.disk = object : KeptFiles.Disk() {
            override fun create(file: Path, vararg attributes: FileAttribute<*>): FileChannel = throw IllegalStateException("broken")
        }
        try {
            val error = expectThrows(IllegalStateException::class.java) { ProfileManagers.load(null) {} }
            assertEquals(error.message, "broken")
        } finally {
            KeptFiles.disk = disk
        }
        assertFalse(CrashReportState.crashed)
    }
}
