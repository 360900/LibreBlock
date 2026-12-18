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

import org.libreblock.config.profile.ProfileOptions
import org.libreblock.gui.eros.crash.CrashReportState
import org.testng.Assert.assertFalse
import org.testng.Assert.expectThrows
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path

/** A profile load failure is thrown to the boot task, which reports it as a startup crash, instead of opening the old crash window. */
@Test(groups = ["profiles"])
class ProfileManagersTest {
    private lateinit var previousPath: Path
    private var previousHotReloading = false
    private var previousSaving = false
    private lateinit var temp: Path

    @BeforeMethod
    fun setup() {
        previousPath = ProfileOptions.path
        previousHotReloading = ProfileOptions.hotReloading
        previousSaving = ProfileOptions.saving
        temp = Files.createTempDirectory("libreblock-profile-managers")
        ProfileOptions.path = temp
        ProfileOptions.hotReloading = false
        ProfileOptions.saving = false
    }

    @AfterMethod
    fun teardown() {
        ProfileOptions.path = previousPath
        ProfileOptions.hotReloading = previousHotReloading
        ProfileOptions.saving = previousSaving
        temp.toFile().deleteRecursively()
    }

    fun `a failed manager load is thrown without the crash window`() {
        // A plain file in place of each namespace folder makes every manager fail before it reads or changes anything.
        for (namespace in ProfileManagers.map { it.identifier.namespace }.toSet()) Files.write(temp.resolve(namespace), ByteArray(0))

        expectThrows(FileSystemException::class.java) { ProfileManagers.load(null) }
        assertFalse(CrashReportState.crashed)
    }
}
